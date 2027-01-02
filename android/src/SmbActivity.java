package com.pocketcommander.mobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.InputType;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.widget.*;
import android.view.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import com.hierynomus.smbj.*;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.mssmb2.*;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;

public class SmbActivity extends LocalizedActivity {
    private final FolderFilter filter = new FolderFilter();

    private void searchFolder() {
        if (busy) return;
        FolderSearch.open(this, ui, filter, () -> {
            render();
            listScroll.scrollTo(0, 0);
        });
    }

    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PocketUi ui;
    private LinearLayout root, form, browser, rows; private TextView state,breadcrumb,details;private ScrollView listScroll;
    private EditText host,domain,user,password;private CheckBox showPassword;
    private String preferredShare,preferredHost;private boolean choosing;private boolean enumerationFailed,catalogKnown,storedLogin,favoriteFallback;private List<Srvsvc.ShareEntry> availableShares=new ArrayList<>();
    private LinearLayout sharePane, shareRows; private TextView shareSubtitle;
    private ScrollView formScroll; private Button favorite;
    static final String EXTRA_VAULT="manage_smb_credentials";
    private SmbVault vault; private SmbVaultCodec.Profile selectedProfile,editingProfile;
    private boolean offerSave,openPreferred;
    private LinearLayout quickPane,manualPane;private TextView targetLabel;private Button addressEdit,advancedButton;
    private boolean manualRequested,addressExpanded,advancedVisible,updatingForm;
    private String incomingHost,incomingName,lastHost="";
    private SmbHistory history; private static final String HISTORY_PREFS="smb_targets_v1", HISTORY_KEY="targets";
    private String address,shareName,login,realm,path="";
    private char[] secret; private boolean busy,connected,ascending=true,closed;
    private TextReaderPanel textPanel;private java.util.concurrent.atomic.AtomicBoolean textLoad;private AlertDialog textProgress;
    private List<FileIdBothDirectoryInformation> currentFiles=new ArrayList<>();private boolean currentTruncated;
    int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String s,int size,int c,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(c);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    Button button(String s,Runnable task){return ui.button(s,PocketUi.Kind.SECONDARY,task);}
    EditText field(LinearLayout parent,String hint,boolean pass){EditText e=pass?new EditText(this){@Override public boolean onTextContextMenuItem(int id){if(id==android.R.id.copy||id==android.R.id.cut)return true;return super.onTextContextMenuItem(id);}}:new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setMinHeight(dp(48));e.setTextColor(ui.palette.FG);e.setHintTextColor(ui.palette.MUTED);e.setInputType(InputType.TYPE_CLASS_TEXT|(pass?InputType.TYPE_TEXT_VARIATION_PASSWORD:0));ui.input(e);ui.add(parent,e,8);return e;}
    @Override public void onCreate(Bundle b){
        PocketTheme.apply(this);super.onCreate(b);ui=new PocketUi(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        root=column();root.setBackgroundColor(ui.palette.BG);root.setPadding(dp(16),dp(12),dp(16),dp(12));if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bnd=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());v.setPadding(bnd.left+dp(16),bnd.top+dp(12),bnd.right+dp(16),Math.max(bnd.bottom,ime.bottom)+dp(12));return insets;});}setContentView(root);ui.systemBars();if(Build.VERSION.SDK_INT>=30)root.requestApplyInsets();
        vault=new SmbVault(this);history=SmbHistory.decode(getSharedPreferences(HISTORY_PREFS,MODE_PRIVATE).getString(HISTORY_KEY,""));
        form=column();form.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        form.addView(ui.heading(getString(R.string.smb_title),28));ui.add(form,text(getString(R.string.smb_subtitle),14,ui.palette.MUTED,false),4);
        ui.add(form,button(getString(R.string.smb_history_button),()->showHistory()),10);
        LinearLayout target=ui.card();targetLabel=ui.heading("",18);target.addView(targetLabel);
        incomingHost=getIntent().getStringExtra("host");if(!SmbHistory.validHost(incomingHost))incomingHost=null;
        incomingName=getIntent().getStringExtra("pc_name");
        if(incomingName!=null){incomingName=incomingName.replaceAll("[\\p{Cc}\\p{Cf}]"," ").trim();if(incomingName.length()>80)incomingName=incomingName.substring(0,80);}
        host=field(target,getString(R.string.smb_host),false);host.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);host.setSaveEnabled(false);
        if(incomingHost!=null)host.setText(incomingHost);lastHost=host.getText().toString().trim();addressExpanded=incomingHost==null;
        addressEdit=ui.button(getString(R.string.smb_quick_edit_address),PocketUi.Kind.QUIET,()->{
            if(busy)return;addressExpanded=true;host.setVisibility(View.VISIBLE);addressEdit.setVisibility(View.GONE);host.requestFocus();
        });ui.add(target,addressEdit,4);ui.add(form,target,12);
        quickPane=column();ui.add(form,quickPane,10);
        manualPane=ui.card();manualPane.addView(ui.heading(getString(R.string.smb_quick_manual),18));
        user=field(manualPane,getString(R.string.smb_user),false);user.setSaveEnabled(false);password=field(manualPane,getString(R.string.smb_password),true);password.setSaveEnabled(false);password.setFreezesText(false);
        password.setImeOptions(password.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        showPassword=new CheckBox(this);showPassword.setText(getString(R.string.show_password));showPassword.setTextSize(14);showPassword.setTextColor(ui.palette.FG);
        showPassword.setMinHeight(dp(48));showPassword.setMinimumHeight(dp(48));showPassword.setSaveEnabled(false);
        showPassword.setButtonTintList(new android.content.res.ColorStateList(
            new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{ui.palette.ACCENT,ui.palette.MUTED}));
        showPassword.setChecked(false);showPassword.setOnCheckedChangeListener((box,checked)->setPasswordVisible(checked));
        setPasswordVisible(false);ui.add(manualPane,showPassword,4);
        advancedButton=ui.button(getString(R.string.smb_quick_advanced),PocketUi.Kind.QUIET,()->{advancedVisible=!advancedVisible;updateAdvanced();});
        ui.add(manualPane,advancedButton,4);domain=field(manualPane,getString(R.string.smb_domain),false);domain.setSaveEnabled(false);
        ui.add(manualPane,ui.button(getString(R.string.smb_quick_connect),PocketUi.Kind.PRIMARY,()->connect()),12);ui.add(form,manualPane,10);
        ui.add(form,button(getString(R.string.vault_manage),()->showVault()),10);ui.add(form,ui.button(getString(R.string.smb_home),PocketUi.Kind.QUIET,()->finish()),6);
        android.text.TextWatcher watcher=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence x,int a,int c,int f){}
            public void onTextChanged(CharSequence x,int a,int b,int c){
                if(updatingForm)return;
                if(selectedProfile!=null&&(!selectedProfile.host.equals(host.getText().toString().trim())||!selectedProfile.domain.equals(domain.getText().toString().trim())||!selectedProfile.login.equals(user.getText().toString().trim())||password.length()>0))clearSelection();
                String current=host.getText().toString().trim();
                if(!current.equals(lastHost)){
                    lastHost=current;if(!current.equals(preferredHost)){preferredHost=null;preferredShare=null;openPreferred=false;}
                    clearSelection();hidePassword();password.setText("");user.setText("");domain.setText("");advancedVisible=false;manualRequested=editingProfile!=null;renderQuick();
                }else updateAdvanced();
            }
            public void afterTextChanged(android.text.Editable e){}
        };
        host.addTextChangedListener(watcher);domain.addTextChangedListener(watcher);user.addTextChangedListener(watcher);password.addTextChangedListener(watcher);
        formScroll=new ScrollView(this);formScroll.setFillViewport(true);formScroll.addView(form);root.addView(formScroll,new LinearLayout.LayoutParams(-1,0,1));
        sharePane=column();LinearLayout shareBar=new LinearLayout(this);shareBar.addView(button(getString(R.string.refresh),()->enumerate()),new LinearLayout.LayoutParams(0,-2,1));shareBar.addView(button(getString(R.string.smb_more),()->shareOptions()),new LinearLayout.LayoutParams(0,-2,1));shareBar.addView(button(getString(R.string.smb_disconnect),()->disconnect()),new LinearLayout.LayoutParams(0,-2,1));sharePane.addView(shareBar);sharePane.addView(button(getString(R.string.smb_history_button),()->switchHistory()));sharePane.addView(text(getString(R.string.smb_share_title),24,ui.palette.FG,true));shareSubtitle=text("",14,ui.palette.MUTED,false);sharePane.addView(shareSubtitle);ScrollView shareScroll=new ScrollView(this);shareRows=column();shareScroll.addView(shareRows);sharePane.addView(shareScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(sharePane,new LinearLayout.LayoutParams(-1,0,1));sharePane.setVisibility(View.GONE);
        browser=column();LinearLayout toolbar=new LinearLayout(this);toolbar.addView(button(getString(R.string.smb_up),()->up()),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button(getString(R.string.refresh),()->browse(path)),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button(getString(R.string.smb_sort),()->{ascending=!ascending;render();}),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button(getString(R.string.smb_disconnect),()->disconnect()),new LinearLayout.LayoutParams(0,-2,1));browser.addView(toolbar);
        breadcrumb=text("",20,ui.palette.FG,true);breadcrumb.setPadding(dp(4),dp(6),dp(4),dp(2));breadcrumb.setMaxLines(2);browser.addView(breadcrumb);details=text("",13,ui.palette.MUTED,false);details.setPadding(dp(4),0,0,dp(8));browser.addView(details);favorite=button(getString(R.string.smb_favorite),()->toggleCurrentFavorite());ui.row(browser,0,favorite,ui.button(getString(R.string.folder_search),PocketUi.Kind.SECONDARY,this::searchFolder));browser.addView(button(getString(R.string.smb_history_button),()->switchHistory()));
        listScroll=new ScrollView(this);rows=column();listScroll.addView(rows);browser.addView(listScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));browser.setVisibility(View.GONE);
        state=text(getString(R.string.smb_disconnected),14,ui.palette.ACCENT,false);state.setPadding(dp(3),dp(8),dp(3),0);root.addView(state);
        renderQuick();if(getIntent().getBooleanExtra(EXTRA_VAULT,false))root.post(()->showVault());
    }
    private void setPasswordVisible(boolean visible){
        if(password==null)return;
        int start=password.getSelectionStart(),end=password.getSelectionEnd();
        password.setTransformationMethod(visible?android.text.method.HideReturnsTransformationMethod.getInstance():android.text.method.PasswordTransformationMethod.getInstance());
        if(start>=0&&end>=0){int length=password.length();password.setSelection(Math.min(start,length),Math.min(end,length));}
    }
    private void hidePassword(){
        if(showPassword!=null&&showPassword.isChecked())showPassword.setChecked(false);
        else setPasswordVisible(false);
    }
    @Override protected void onPause(){hidePassword();super.onPause();cancelTextLoad();closeTextPanel();}
    static boolean simple(String s){return SmbHistory.validShare(s);}
    private void saveHistory(){getSharedPreferences(HISTORY_PREFS,MODE_PRIVATE).edit().putString(HISTORY_KEY,history.encode()).apply();}
    private void showHistory(){
        if(busy){state.setText(getString(R.string.smb_wait));return;}if(connected||choosing)return;
        LinearLayout content=column();content.setPadding(dp(16),dp(8),dp(16),dp(8));
        content.addView(text(getString(R.string.smb_quick_history_help),14,ui.palette.MUTED,false));
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(getString(R.string.smb_connections)).setView(scroll).setPositiveButton(getString(R.string.close),null).create();
        renderHistory(content,dialog);dialog.show();
    }
    private void renderHistory(LinearLayout content,AlertDialog dialog){
        while(content.getChildCount()>1)content.removeViewAt(1);
        content.addView(text(getString(R.string.smb_favorites),18,ui.palette.FG,true));
        if(history.favorites().isEmpty())content.addView(text(getString(R.string.smb_no_favorite),14,ui.palette.MUTED,false));
        for(SmbHistory.Target t:history.favorites())historyRow(content,dialog,t,true);
        content.addView(text(getString(R.string.smb_recent),18,ui.palette.FG,true));
        int shown=0;for(SmbHistory.Target t:history.recent())if(!history.isFavorite(t)){historyRow(content,dialog,t,false);shown++;}
        if(shown==0)content.addView(text(getString(R.string.smb_no_recent),14,ui.palette.MUTED,false));
    }
    private void historyRow(LinearLayout content,AlertDialog dialog,SmbHistory.Target t,boolean isFavorite){
        LinearLayout card=column();card.setBackground(ui.shape(ui.palette.CARD,12,ui.palette.BORDER));card.setPadding(dp(8),dp(4),dp(8),dp(4));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);content.addView(card,lp);
        SmbQuickTarget target;try{target=new SmbQuickTarget(t.host,t.share);}catch(IllegalArgumentException invalid){target=null;}
        final SmbQuickTarget actionTarget=target;List<SmbVaultCodec.Profile> profiles=target==null?Collections.emptyList():target.matching(vault.matching(t.host));
        SmbVaultCodec.Profile one=profiles.size()==1?profiles.get(0):null;
        Button open=ui.button(one==null?t.title()+"  ›":getString(R.string.smb_quick_favorite_open,t.title(),SmbQuickTarget.account(one)),
            one==null?PocketUi.Kind.SECONDARY:PocketUi.Kind.PRIMARY,()->{
            selectTarget(t);dialog.dismiss();
            if(one!=null&&actionTarget!=null)useQuickProfile(actionTarget,one);
        });
        open.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);card.addView(open);
        if(one!=null)ui.add(card,ui.button(getString(R.string.smb_quick_other_account),PocketUi.Kind.QUIET,()->{
            selectTarget(t);dialog.dismiss();manualRequested=true;renderQuick();user.requestFocus();
        }),4);
        LinearLayout actions=new LinearLayout(this);
        actions.addView(button(isFavorite?getString(R.string.smb_remove_favorite):getString(R.string.smb_add_favorite),()->{if(!history.setFavorite(t,!isFavorite)){Toast.makeText(this,getString(R.string.smb_favorites_limit),Toast.LENGTH_SHORT).show();return;}saveHistory();renderHistory(content,dialog);}),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button(getString(R.string.smb_delete_record),()->{new AlertDialog.Builder(this).setTitle(getString(R.string.smb_delete_record_title)).setMessage(getString(R.string.smb_delete_record_help)).setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete),(d,w)->{history.remove(t);saveHistory();renderHistory(content,dialog);}).show();}),new LinearLayout.LayoutParams(0,-2,1));card.addView(actions);
    }
    private void selectTarget(SmbHistory.Target t){
        clearSecret();clearSelection();editingProfile=null;updatingForm=true;
        try{host.setText(t.host);lastHost=t.host;preferredShare=t.share;preferredHost=t.host;openPreferred=true;domain.setText("");user.setText("");hidePassword();password.setText("");}
        finally{updatingForm=false;}
        addressExpanded=false;advancedVisible=false;manualRequested=false;renderQuick();
        state.setText(getString(R.string.vault_favorite_selected,t.title()));formScroll.smoothScrollTo(0,0);
    }
    private SmbHistory.Target currentTarget(){return new SmbHistory.Target(address,shareName);}
    private void updateFavoriteLabel(){favorite.setText(history.isFavorite(currentTarget())?getString(R.string.smb_favorited):getString(R.string.smb_not_favorited));}
    private void toggleCurrentFavorite(){if(busy){state.setText(getString(R.string.smb_wait));return;}if(!connected)return;SmbHistory.Target t=currentTarget();if(!history.setFavorite(t,!history.isFavorite(t))){state.setText(getString(R.string.smb_favorites_limit));return;}saveHistory();updateFavoriteLabel();}

    private void clearSelection(){selectedProfile=null;if(showPassword!=null)showPassword.setEnabled(true);}
    private void switchHistory(){
        if(busy){state.setText(getString(R.string.smb_wait));return;}
        if(!connected&&!choosing){showHistory();return;}
        new AlertDialog.Builder(this).setTitle(getString(R.string.smb_connections)).setMessage(getString(R.string.vault_switch_help))
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.open),(d,w)->{disconnect();showHistory();}).show();
    }
    private AlertDialog secure(AlertDialog dialog){dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();return dialog;}
    private SmbQuickTarget formTarget(){
        String ip=host.getText().toString().trim();if(!SmbHistory.validHost(ip))return null;
        try{return new SmbQuickTarget(ip,openPreferred&&ip.equals(preferredHost)?preferredShare:null);}catch(IllegalArgumentException invalid){return null;}
    }
    private void updateAdvanced(){
        if(domain==null||advancedButton==null)return;
        domain.setVisibility(advancedVisible?View.VISIBLE:View.GONE);
        String configured=domain.getText().toString().trim();
        advancedButton.setText(getString(advancedVisible?R.string.smb_quick_hide_advanced:R.string.smb_quick_advanced)+(configured.isEmpty()?"":" · "+configured));
    }
    private void renderQuick(){
        if(quickPane==null||manualPane==null)return;
        SmbQuickTarget target=formTarget();quickPane.removeAllViews();
        String label=target==null?getString(R.string.smb_quick_target):target.title();
        if(target!=null&&target.host.equals(incomingHost)&&incomingName!=null&&!incomingName.isEmpty())label=incomingName+"\n"+label;
        targetLabel.setText(label);
        host.setVisibility(addressExpanded||target==null?View.VISIBLE:View.GONE);
        addressEdit.setVisibility(addressExpanded||target==null?View.GONE:View.VISIBLE);
        List<SmbVaultCodec.Profile> profiles=target==null?Collections.emptyList():target.matching(vault.matching(target.host));
        if(!profiles.isEmpty()){
            LinearLayout card=ui.card();card.addView(ui.heading(getString(profiles.size()==1?R.string.smb_quick_saved:R.string.smb_quick_choose),18));
            ui.add(card,text(getString(R.string.smb_quick_verify,target.title()),13,ui.palette.MUTED,false),6);
            for(SmbVaultCodec.Profile profile:profiles){
                Button action=ui.button(getString(R.string.smb_quick_as,target.title(),SmbQuickTarget.account(profile)),profiles.size()==1?PocketUi.Kind.PRIMARY:PocketUi.Kind.SECONDARY,()->useQuickProfile(target,profile));
                action.setContentDescription(getString(R.string.smb_quick_favorite_open,target.title(),SmbQuickTarget.account(profile)));
                ui.add(card,action,8);
            }
            ui.add(card,ui.button(getString(manualRequested?R.string.smb_quick_hide_manual:R.string.smb_quick_other_account),PocketUi.Kind.QUIET,()->{
                if(busy){state.setText(getString(R.string.smb_wait));return;}manualRequested=!manualRequested;if(!manualRequested){hidePassword();password.setText("");}
                renderQuick();if(manualRequested){user.requestFocus();manualPane.post(()->formScroll.smoothScrollTo(0,manualPane.getTop()));}
            }),8);
            quickPane.addView(card);
        }
        boolean genericSaved=false;
        if(target==null&&host.getText().toString().trim().isEmpty()){
            List<SmbVaultCodec.Profile> saved=vault.list().profiles;
            if(!saved.isEmpty()){
                genericSaved=true;LinearLayout card=ui.card();card.addView(ui.heading(getString(R.string.smb_quick_saved_pcs),18));
                ui.add(card,text(getString(R.string.smb_quick_saved_pcs_help),13,ui.palette.MUTED,false),6);
                for(SmbVaultCodec.Profile profile:saved){
                    SmbQuickTarget destination=new SmbQuickTarget(profile.host,null);
                    ui.add(card,ui.button(getString(R.string.smb_quick_as,destination.title(),SmbQuickTarget.account(profile)),PocketUi.Kind.SECONDARY,
                        ()->selectSavedComputer(destination,profile)),8);
                }
                quickPane.addView(card);
            }
        }
        quickPane.setVisibility(profiles.isEmpty()&&!genericSaved?View.GONE:View.VISIBLE);
        manualPane.setVisibility(profiles.isEmpty()||manualRequested?View.VISIBLE:View.GONE);
        updateAdvanced();
    }
    /** Generic SMB screen: a button explicitly names the saved PC and account. */
    private void selectSavedComputer(SmbQuickTarget target,SmbVaultCodec.Profile profile){
        if(busy){state.setText(getString(R.string.smb_wait));return;}if(connected||choosing||!host.getText().toString().trim().isEmpty()||!target.accepts(profile)||target.share!=null)return;
        clearSelection();editingProfile=null;updatingForm=true;
        try{host.setText(target.host);lastHost=target.host;preferredHost=null;preferredShare=null;openPreferred=false;user.setText("");domain.setText("");hidePassword();password.setText("");}
        finally{updatingForm=false;}
        addressExpanded=false;manualRequested=false;advancedVisible=false;renderQuick();useQuickProfile(target,profile);
    }
    /** Only invoked by explicitly labelled saved-account buttons; no render path loads the secret. */
    private void useQuickProfile(SmbQuickTarget target,SmbVaultCodec.Profile profile){
        if(busy){state.setText(getString(R.string.smb_wait));return;}if(connected||choosing)return;
        SmbQuickTarget now=formTarget();
        if(now==null||!target.accepts(profile)||!target.matches(now.host,now.share)){state.setText(getString(R.string.smb_quick_changed));return;}
        clearSelection();editingProfile=null;updatingForm=true;
        try{hidePassword();password.setText("");domain.setText(profile.domain);user.setText(profile.login);}
        finally{updatingForm=false;}
        selectedProfile=profile;
        connect();
    }
    private void showVault(){
        if(busy){state.setText(getString(R.string.smb_wait));return;}if(connected||choosing)return;
        SmbVault.Listing listing=vault.list();LinearLayout content=column();content.setPadding(dp(16),dp(8),dp(16),dp(8));
        content.addView(text(getString(R.string.vault_help),14,ui.palette.MUTED,false));
        if(listing.profiles.isEmpty()&&listing.damaged.isEmpty())ui.add(content,text(getString(R.string.vault_empty),16,ui.palette.MUTED,false),10);
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(getString(R.string.vault_manage)).setView(scroll).setNegativeButton(getString(R.string.close),null).create();
        ui.add(content,ui.button(getString(R.string.vault_add),PocketUi.Kind.PRIMARY,()->{
            dialog.dismiss();clearSelection();editingProfile=null;openPreferred=false;preferredHost=null;preferredShare=null;
            updatingForm=true;try{host.setText("");lastHost="";domain.setText("");user.setText("");hidePassword();password.setText("");}finally{updatingForm=false;}
            addressExpanded=true;advancedVisible=false;manualRequested=true;renderQuick();
            state.setText(getString(R.string.vault_add_help));host.requestFocus();
        }),10);
        for(SmbVaultCodec.Profile p:listing.profiles){
            LinearLayout card=column();card.setPadding(dp(10),dp(6),dp(10),dp(6));card.setBackground(ui.shape(ui.palette.CARD,12,ui.palette.BORDER));ui.add(content,card,10);
            card.addView(text(p.title(),16,ui.palette.FG,true));
            ui.row(card,8,button(getString(R.string.vault_edit),()->secure(new AlertDialog.Builder(this)
                .setTitle(getString(R.string.vault_edit)).setMessage(getString(R.string.vault_edit_help,p.title()))
                .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.vault_edit),(d,w)->{
                    dialog.dismiss();clearSelection();editingProfile=p;openPreferred=false;preferredShare=null;preferredHost=null;
                    updatingForm=true;try{host.setText(p.host);lastHost=p.host;domain.setText(p.domain);user.setText(p.login);hidePassword();password.setText("");}finally{updatingForm=false;}
                    addressExpanded=false;advancedVisible=!p.domain.isEmpty();manualRequested=true;renderQuick();password.requestFocus();state.setText(getString(R.string.vault_add_help));
                }).create())),button(getString(R.string.delete),()->deleteProfile(dialog,p.id,p.title())));
        }
        for(String id:listing.damaged)ui.add(content,button(getString(R.string.vault_damaged)+" "+id.substring(0,8)+" · "+getString(R.string.delete),()->deleteProfile(dialog,id,getString(R.string.vault_damaged)+" "+id.substring(0,8))),10);
        secure(dialog);
    }
    private void deleteProfile(AlertDialog parent,String id,String name){
        secure(new AlertDialog.Builder(this).setTitle(getString(R.string.delete)).setMessage(getString(R.string.vault_delete_help,name))
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete),(d,w)->{
                if(vault.remove(id)){if(selectedProfile!=null&&selectedProfile.id.equals(id))clearSelection();if(editingProfile!=null&&editingProfile.id.equals(id))editingProfile=null;parent.dismiss();renderQuick();showVault();}
                else state.setText(getString(R.string.vault_error));
            }).create());
    }
    private void connect(){
        if(busy){state.setText(getString(R.string.smb_wait));return;}
        String ip=host.getText().toString().trim(),u=user.getText().toString().trim(),d=domain.getText().toString().trim();
        if(!SmbHistory.validHost(ip)||u.isEmpty()||(selectedProfile==null&&password.length()==0)){state.setText(getString(R.string.smb_bad_credentials_input));return;}
        if(!ip.equals(preferredHost)){preferredShare=null;openPreferred=false;}
        clearSecret();
        SmbVaultCodec.Profile selected=selectedProfile;
        offerSave=selected==null;
        if(selected!=null){
            try{if(!selected.host.equals(ip)||!selected.login.equals(u)||!selected.domain.equals(d))throw new SecurityException("Profile changed");secret=vault.load(selected,ip);}
            catch(Exception e){clearSelection();manualRequested=true;renderQuick();state.setText(getString(R.string.vault_error));password.requestFocus();return;}
        }else{
            secret=new char[password.length()];password.getText().getChars(0,password.length(),secret,0);
        }
        address=ip;login=u;realm=d;storedLogin=selected!=null;catalogKnown=false;favoriteFallback=false;
        clearSelection();hidePassword();password.setText("");setLoginBusy(true);
        if(storedLogin&&openPreferred&&ip.equals(preferredHost)&&simple(preferredShare)&&!"IPC$".equalsIgnoreCase(preferredShare))directFavorite(new SmbQuickTarget(ip,preferredShare));
        else enumerate();
    }
    private void setLoginBusy(boolean locked){
        host.setEnabled(!locked);user.setEnabled(!locked);password.setEnabled(!locked);domain.setEnabled(!locked);
        showPassword.setEnabled(!locked);addressEdit.setEnabled(!locked);advancedButton.setEnabled(!locked);
    }
    private void afterLogin(){
        if(!offerSave){openPreferredIfRequested();return;}offerSave=false;
        if(!SmbVaultCodec.validHost(address)||!SmbVaultCodec.validText(login,false)||!SmbVaultCodec.validText(realm,true)||secret==null||secret.length>SmbVaultCodec.MAX_PASSWORD){openPreferredIfRequested();return;}
        SmbVaultCodec.Profile duplicate=vault.duplicate(address,realm,login),replace=editingProfile!=null?editingProfile:duplicate;
        editingProfile=null;
        if(duplicate!=null&&replace!=null&&!duplicate.id.equals(replace.id)){state.setText(getString(R.string.vault_duplicate));openPreferredIfRequested();return;}
        final SmbVaultCodec.Profile profile=replace==null?SmbVaultCodec.create(address,realm,login):new SmbVaultCodec.Profile(replace.id,address,realm,login);
        AlertDialog prompt=new AlertDialog.Builder(this).setTitle(getString(replace!=null?R.string.vault_replace:R.string.vault_save))
            .setMessage(getString(replace!=null?R.string.vault_replace_help:R.string.vault_save_help,profile.title()))
            .setNegativeButton(getString(R.string.vault_not_now),null).setPositiveButton(getString(R.string.vault_save),(d,w)->{
                if(secret==null||closed||!choosing||!profile.host.equals(address)||!profile.login.equals(login)||!profile.domain.equals(realm))return;
                try{vault.save(profile,replace,secret);Toast.makeText(this,getString(R.string.vault_saved),Toast.LENGTH_SHORT).show();}
                catch(Exception e){Toast.makeText(this,getString(R.string.vault_error),Toast.LENGTH_LONG).show();}
            }).create();
        prompt.setOnDismissListener(d->{if(!closed&&!isFinishing())openPreferredIfRequested();});secure(prompt);
    }
    private void openPreferredIfRequested(){
        if(!openPreferred||!choosing||secret==null||busy)return;openPreferred=false;
        if(address.equals(preferredHost)&&simple(preferredShare))openShare(preferredShare);
    }
    private void directFavorite(SmbQuickTarget target){
        if(busy||secret==null||!target.host.equals(address)||target.share==null)return;
        openPreferred=false;busy=true;state.setText(getString(R.string.smb_opening));final char[] pwd=secret.clone();
        worker.execute(()->{
            SmbFavoriteReader.Result direct;
            try{direct=SmbFavoriteReader.open(config(),target,445,login,pwd,realm);}
            catch(Exception ignored){direct=new SmbFavoriteReader.Result(false,null);}
            finally{Arrays.fill(pwd,'\0');}
            final boolean loggedIn=direct.authenticated;final SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> result=direct.directory;
            runOnUiThread(()->{
                if(closed||isFinishing())return;busy=false;
                if(result!=null){shareName=target.share;catalogKnown=false;availableShares.clear();showDirectory("",result);}
                else if(loggedIn){favoriteFallback=true;enumerate();}
                else{openPreferred=true;authenticationFailed();}
            });
        });
    }
    private void enumerate(){
        if(busy||secret==null)return;busy=true;state.setText(getString(R.string.smb_list_loading));
        final char[] pwd=secret.clone();worker.execute(()->{boolean authenticated=false,account=false;List<Srvsvc.ShareEntry> found=null;try(SMBClient client=new SMBClient(config());Connection conn=client.connect(address);Session session=conn.authenticate(new AuthenticationContext(login,pwd,realm))){
            account=!session.getSessionContext().isGuest()&&!session.getSessionContext().isAnonymous();authenticated=!storedLogin||account;if(authenticated)found=SmbShareCatalog.list(session);
        }catch(Exception e){found=null;}finally{Arrays.fill(pwd,'\0');}
        final boolean loggedIn=authenticated,verifiedAccount=account;final List<Srvsvc.ShareEntry> result=found;
        runOnUiThread(()->{if(closed||isFinishing())return;busy=false;if(!verifiedAccount)offerSave=false;if(result!=null){catalogKnown=true;availableShares=new ArrayList<>(result);enumerationFailed=false;showShares();state.setText(getString(favoriteFallback?R.string.smb_quick_fallback:R.string.smb_list_success));favoriteFallback=false;afterLogin();}else if(loggedIn){catalogKnown=true;availableShares.clear();enumerationFailed=true;showShares();state.setText(getString(favoriteFallback?R.string.smb_quick_fallback_denied:R.string.smb_list_failed));favoriteFallback=false;afterLogin();}else{authenticationFailed();}});
        });
    }
    private void authenticationFailed(){
        String previousShare=preferredShare,previousHost=preferredHost;boolean previousOpen=openPreferred;SmbVaultCodec.Profile pendingEdit=editingProfile;
        disconnect();preferredShare=previousShare;preferredHost=previousHost;openPreferred=previousOpen;editingProfile=pendingEdit;
        manualRequested=true;renderQuick();state.setText(getString(R.string.smb_auth_failed));password.requestFocus();
    }
    private void showShares(){
        connected=false;choosing=true;shareName=null;currentFiles.clear();formScroll.setVisibility(View.GONE);browser.setVisibility(View.GONE);sharePane.setVisibility(View.VISIBLE);
        shareSubtitle.setText(getString(R.string.smb_share_summary, address,availableShares.size()));shareRows.removeAllViews();
        if(availableShares.isEmpty()){shareRows.addView(text(enumerationFailed?getString(R.string.smb_list_unavailable):getString(R.string.smb_no_shares),16,ui.palette.MUTED,false));return;}
        List<Srvsvc.ShareEntry> list=Srvsvc.sorted(availableShares,preferredShare);
        boolean hidden=false;for(Srvsvc.ShareEntry entry:list){if(entry.hidden()&&!hidden){hidden=true;shareRows.addView(text(getString(R.string.smb_hidden),17,ui.palette.MUTED,true));}String title=(entry.name.equalsIgnoreCase(preferredShare)?"★ ":"")+entry.name+"  ›";Button row=button(title,()->openShare(entry.name));row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setMinHeight(dp(52));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(6);shareRows.addView(row,lp);}
    }
    private void shareOptions(){if(busy||!choosing)return;new AlertDialog.Builder(this).setTitle(getString(R.string.smb_shares)).setItems(new String[]{getString(R.string.smb_open_known)},(d,i)->manualShare()).setNegativeButton(getString(R.string.close),null).show();}
    private void manualShare(){if(busy||!choosing)return;EditText input=new EditText(this);input.setSingleLine(true);input.setHint(getString(R.string.smb_share_hint));input.setSaveEnabled(false);ui.input(input);if(preferredShare!=null)input.setText(preferredShare);new AlertDialog.Builder(this).setTitle(getString(R.string.smb_open_name)).setMessage(getString(R.string.smb_open_name_help)).setView(input).setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.open),(d,w)->{String name=input.getText().toString().trim();if(simple(name)&&!"IPC$".equalsIgnoreCase(name))openShare(name);else state.setText(getString(R.string.smb_invalid_name));}).show();}
    private void openShare(String name){if(busy||!choosing||secret==null||!simple(name)||"IPC$".equalsIgnoreCase(name))return;shareName=name;browse("");}
    private SmbConfig config(){return SmbConfig.builder().withTimeout(8,TimeUnit.SECONDS).withSoTimeout(8,TimeUnit.SECONDS).withSigningRequired(true).withEncryptData(true).withDfsEnabled(false).build();}
    private interface Operation<T>{T execute(DiskShare s)throws Exception;}
    private <T>T session(Operation<T> operation)throws Exception{char[] pwd=secret.clone();try(SMBClient client=new SMBClient(config());Connection conn=client.connect(address);Session session=conn.authenticate(new AuthenticationContext(login,pwd,realm))){
        if(storedLogin&&(session.getSessionContext().isGuest()||session.getSessionContext().isAnonymous()))throw new SecurityException("Stored account not authenticated");
        try(DiskShare disk=(DiskShare)session.connectShare(shareName)){return operation.execute(disk);}
    }finally{Arrays.fill(pwd,'\0');}}
    private String join(String base,String name){return base.isEmpty()?name:base+"\\"+name;}
    private void up(){if(busy||!connected)return;if(path.isEmpty()){if(!catalogKnown){enumerate();return;}showShares();state.setText(getString(R.string.smb_choose_share));return;}int i=path.lastIndexOf('\\');browse(i<0?"":path.substring(0,i));}
    private void clearSecret(){if(secret!=null){Arrays.fill(secret,'\0');secret=null;}}
    private void disconnect(){if(busy){state.setText(getString(R.string.smb_wait));return;}filter.set("");connected=false;choosing=false;offerSave=false;openPreferred=false;storedLogin=false;catalogKnown=false;favoriteFallback=false;editingProfile=null;preferredHost=null;preferredShare=null;clearSelection();clearSecret();hidePassword();password.setText("");availableShares.clear();shareRows.removeAllViews();currentFiles.clear();rows.removeAllViews();formScroll.setVisibility(View.VISIBLE);sharePane.setVisibility(View.GONE);browser.setVisibility(View.GONE);state.setText(getString(R.string.smb_logged_out));setLoginBusy(false);manualRequested=false;renderQuick();}
    private static boolean dir(FileIdBothDirectoryInformation f){return (f.getFileAttributes()&0x10)!=0;}
    private void browse(String target){if(busy||secret==null)return;busy=true;state.setText(getString(R.string.smb_opening));worker.execute(()->{try{
        SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> result=session(s->SmbDirectoryReader.list(s,target));
        runOnUiThread(()->{if(closed||isFinishing())return;busy=false;showDirectory(target,result);});
    }catch(Exception e){runOnUiThread(()->{if(closed)return;busy=false;if(!connected&&!choosing)clearSecret();state.setText(getString(R.string.smb_folder_denied));});}});}
    private void showDirectory(String target,SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> result){
        boolean initial=!connected;if(initial||!target.equals(path))filter.set("");path=target;connected=true;choosing=false;currentFiles=result.items;currentTruncated=result.truncated;
        if(initial){history.recordSuccess(currentTarget());saveHistory();}updateFavoriteLabel();formScroll.setVisibility(View.GONE);sharePane.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);render();state.setText(getString(R.string.smb_connected,address));listScroll.scrollTo(0,0);
    }
    private String size(long n){if(n<0)return "";if(n<1024)return getString(R.string.smb_size_bytes, n);if(n<1048576)return getString(R.string.smb_size_kb, n/1024d);if(n<1073741824L)return getString(R.string.smb_size_mb, n/1048576d);return getString(R.string.smb_size_gb, n/1073741824d);}
    private void render(){if(!connected||busy)return;rows.removeAllViews();breadcrumb.setText(shareName+(path.isEmpty()?"":" / "+path.replace('\\','/')));details.setText(getString(R.string.smb_items, address,currentFiles.size(),ascending?getString(R.string.smb_sort_asc):getString(R.string.smb_sort_desc)));
        List<FileIdBothDirectoryInformation> files=new ArrayList<>(currentFiles);files.removeIf(file -> !filter.matches(file.getFileName()));
        if(filter.active()) details.append("\n"+getString(R.string.folder_matches,files.size(),filter.query()));
        files.sort((a,b)->{if(dir(a)!=dir(b))return dir(a)?-1:1;int c=a.getFileName().compareToIgnoreCase(b.getFileName());return ascending?c:-c;});
        int count=0;for(FileIdBothDirectoryInformation f:files){if(++count>500){rows.addView(text(getString(R.string.smb_limit_files),14,ui.palette.MUTED,false));break;}String n=f.getFileName();boolean folder=dir(f);LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(9),dp(10),dp(9));row.setBackground(ui.shape(ui.palette.CARD,12,ui.palette.BORDER));LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.bottomMargin=dp(4);rows.addView(row,l);
            ImageView icon=ui.fileIcon(folder);LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(dp(28),dp(28));iconParams.rightMargin=dp(12);row.addView(icon,iconParams);LinearLayout c=column();TextView name=text(n,16,ui.palette.FG,true);name.setMaxLines(2);c.addView(name);c.addView(text(folder?getString(R.string.smb_folder):size(f.getEndOfFile()),13,ui.palette.MUTED,false));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));row.addView(text(folder?"›":"↓",24,ui.palette.ACCENT,false));row.setMinimumHeight(dp(56));row.setOnClickListener(v->{if(folder)browse(join(path,n));else fileMenu(join(path,n),n,f.getEndOfFile());});
        }if(currentTruncated)rows.addView(text(getString(R.string.smb_limit_files),14,ui.palette.MUTED,false));else if(count==0&&!filter.active())rows.addView(text(getString(R.string.smb_empty_folder),17,ui.palette.MUTED,false));}
    private void fileMenu(String remote,String name,long len){
        if(busy){state.setText(getString(R.string.smb_wait));return;}
        String lower=name.toLowerCase(Locale.ROOT);boolean image=lower.matches(".*\\.(png|jpe?g|webp|gif)$");
        boolean txt=TextDocument.supported(name),textOpen=txt&&len<=TextDocument.MAX_BYTES;
        boolean imagePreview=image&&len>=0&&len<=10*1024*1024;
        boolean downloadable=DownloadPolicy.safeName(name)&&len>=0&&len<=DownloadPolicy.MAX_BYTES;
        String message=getString(R.string.smb_size,size(len))+(downloadable?"":"\n"+getString(R.string.smb_download_limits));
        if(txt&&!textOpen)message+="\n"+getString(R.string.text_too_large);
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(name).setMessage(message).setNegativeButton(getString(R.string.cancel),null);
        if(textOpen){
            dialog.setPositiveButton(getString(R.string.text_open),(d,w)->openText(remote,name));
            if(downloadable)dialog.setNeutralButton(getString(R.string.smb_download),(d,w)->download(remote,name,len));
        }else{
            if(downloadable)dialog.setPositiveButton(getString(R.string.smb_download),(d,w)->download(remote,name,len));
            if(imagePreview)dialog.setNeutralButton(getString(R.string.smb_preview),(d,w)->previewImage(remote,name));
            else if(!downloadable)dialog.setNeutralButton(getString(R.string.close),null);
        }
        dialog.show();
    }
    private void openText(String remote,String name){
        if(busy||!connected||secret==null||!TextDocument.supported(name))return;
        java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        textLoad=cancelled;busy=true;state.setText(getString(R.string.smb_reading));
        textProgress=new AlertDialog.Builder(this).setTitle(getString(R.string.text_open)).setMessage(getString(R.string.text_loading))
            .setNegativeButton(getString(R.string.cancel),(d,w)->cancelTextLoad()).create();
        textProgress.setOnCancelListener(d->cancelTextLoad());textProgress.setCanceledOnTouchOutside(false);
        if(textProgress.getWindow()!=null)textProgress.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        textProgress.show();
        try{worker.execute(()->{
            TextDocument.Candidate value=null;int error=R.string.text_read_failed;
            try{value=session(s->SmbTextReader.read(s,remote,cancelled::get));}
            catch(TextDocument.Failure failure){
                switch(failure.kind){
                    case TOO_LARGE:error=R.string.text_too_large;break;
                    case BINARY:error=R.string.text_binary;break;
                    case ENCODING:error=R.string.text_encoding_invalid;break;
                    case CANCELLED:error=R.string.text_cancelled;break;
                    case CHANGED:error=R.string.text_changed;break;
                }
            }catch(Exception ignored){}
            TextDocument.Candidate result=value;int failureMessage=error;
            runOnUiThread(()->finishTextLoad(cancelled,name,result,failureMessage));
        });}catch(RejectedExecutionException ignored){finishTextLoad(cancelled,name,null,R.string.text_read_failed);}
    }
    private void cancelTextLoad(){
        if(textLoad==null)return;
        textLoad.set(true);state.setText(getString(R.string.text_cancelling));
        if(textProgress!=null){textProgress.dismiss();textProgress=null;}
        // Keep busy until the outstanding read/session has actually closed.
    }
    private void finishTextLoad(java.util.concurrent.atomic.AtomicBoolean token,String name,TextDocument.Candidate result,int error){
        if(textLoad!=token)return;
        textLoad=null;busy=false;if(textProgress!=null){textProgress.dismiss();textProgress=null;}
        if(closed||isFinishing())return;
        if(token.get()){state.setText(getString(R.string.text_cancelled));return;}
        if(result==null){
            state.setText(getString(error));
            AlertDialog alert=new AlertDialog.Builder(this).setTitle(name).setMessage(getString(error)).setPositiveButton(getString(R.string.close),null).create();
            if(alert.getWindow()!=null)alert.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);alert.show();return;
        }
        browser.setVisibility(View.GONE);state.setVisibility(View.GONE);
        textPanel=new TextReaderPanel(this,ui,name,result,()->closeTextPanel());
        root.addView(textPanel,root.indexOfChild(state),new LinearLayout.LayoutParams(-1,0,1));
    }
    private void closeTextPanel(){
        if(textPanel==null)return;
        textPanel.clear();root.removeView(textPanel);textPanel=null;
        if(connected){browser.setVisibility(View.VISIBLE);state.setVisibility(View.VISIBLE);state.setText(getString(R.string.smb_connected,address));}
    }
    private <T>T readRemote(String remote,Reader<T> reader)throws Exception{return session(s->{try(com.hierynomus.smbj.share.File file=s.openFile(remote,EnumSet.of(AccessMask.GENERIC_READ),EnumSet.noneOf(FileAttributes.class),SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE));InputStream in=file.getInputStream()){return reader.apply(in);}});}
    private interface Reader<T>{T apply(InputStream in)throws Exception;}
    private void previewImage(String remote,String name){busy=true;state.setText(getString(R.string.smb_reading));worker.execute(()->{try{
        int limit=10*1024*1024;byte[] data=readRemote(remote,in->{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int k;while((k=in.read(b))!=-1){if(out.size()+k>limit)throw new IOException();out.write(b,0,k);}return out.toByteArray();});
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,bounds);if(bounds.outWidth<=0||bounds.outHeight<=0)throw new IOException();
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;while(bounds.outWidth/opts.inSampleSize>1600||bounds.outHeight/opts.inSampleSize>1600)opts.inSampleSize=Math.max(1,opts.inSampleSize)*2;
        final Bitmap pic=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(pic==null)throw new IOException();
        runOnUiThread(()->{busy=false;if(closed||isFinishing())return;state.setText(getString(R.string.smb_preview));ScrollView sc=new ScrollView(this);ImageView v=new ImageView(this);v.setAdjustViewBounds(true);v.setImageBitmap(pic);sc.addView(v);new AlertDialog.Builder(this).setTitle(name).setView(sc).setPositiveButton(getString(R.string.close),null).show();});
        }catch(Exception e){runOnUiThread(()->{busy=false;if(!closed)state.setText(getString(R.string.smb_preview_unavailable));});}});}
    private void download(String remote,String name,long expected){if(busy)return;
        try{File volume=Build.VERSION.SDK_INT>=29?Environment.getExternalStorageDirectory():getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);if(volume==null||!DownloadPolicy.safeName(name)||!DownloadPolicy.allowed(expected,new StatFs(volume.getAbsolutePath()).getAvailableBytes())){state.setText(getString(R.string.smb_download_limits));return;}}catch(Exception e){state.setText(getString(R.string.smb_download_limits));return;}
        busy=true;state.setText(getString(R.string.smb_downloading, name));worker.execute(()->{Uri uri=null;File target=null;boolean ownTarget=false;try{
        OutputStream output;if(Build.VERSION.SDK_INT>=29){
            ContentValues v=new ContentValues();v.put(MediaStore.Downloads.DISPLAY_NAME,name);v.put(MediaStore.Downloads.MIME_TYPE,"application/octet-stream");v.put(MediaStore.Downloads.RELATIVE_PATH,"Download/PocketCommander/");v.put(MediaStore.Downloads.IS_PENDING,1);uri=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);if(uri==null)throw new IOException();output=getContentResolver().openOutputStream(uri,"w");
        }else{File folder=getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);if(folder==null)throw new IOException();target=DownloadPolicy.localTarget(folder,name);int i=1;while(target.exists()&&i<1000)target=DownloadPolicy.localTarget(folder,i+++"-"+name);if(!target.createNewFile())throw new IOException();ownTarget=true;output=new FileOutputStream(target);}
        if(output==null)throw new IOException();long total;try(OutputStream out=output){total=readRemote(remote,in->DownloadPolicy.copy(in,out,expected));}
        if(uri!=null){ContentValues complete=new ContentValues();complete.put(MediaStore.Downloads.IS_PENDING,0);getContentResolver().update(uri,complete,null,null);}
        final String location=Build.VERSION.SDK_INT>=29?getString(R.string.smb_download_location):getString(R.string.smb_download_private_location);runOnUiThread(()->{busy=false;if(!closed)state.setText(getString(R.string.smb_saved, size(total),location));});
    }catch(Exception e){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}if(ownTarget&&target!=null)target.delete();runOnUiThread(()->{busy=false;if(!closed)state.setText(getString(R.string.smb_download_failed));});}});}
    @Override public void onBackPressed(){if(textPanel!=null){closeTextPanel();return;}if(textLoad!=null){cancelTextLoad();return;}if(connected&&!busy){up();return;}if(choosing&&!busy){disconnect();return;}if(busy){state.setText(getString(R.string.smb_wait));return;}super.onBackPressed();}
    @Override protected void onDestroy(){closed=true;cancelTextLoad();closeTextPanel();worker.shutdownNow();clearSecret();super.onDestroy();}
}
