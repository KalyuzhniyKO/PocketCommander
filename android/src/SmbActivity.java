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
import java.nio.charset.StandardCharsets;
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
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PocketUi ui;
    private LinearLayout root, form, browser, rows; private TextView state,breadcrumb,details;private ScrollView listScroll;
    private EditText host,domain,user,password;private CheckBox showPassword;
    private String preferredShare,preferredHost;private boolean choosing;private boolean enumerationFailed;private List<Srvsvc.ShareEntry> availableShares=new ArrayList<>();
    private LinearLayout sharePane, shareRows; private TextView shareSubtitle;
    private ScrollView formScroll; private Button favorite;
    static final String EXTRA_VAULT="manage_smb_credentials";
    private SmbVault vault; private SmbVaultCodec.Profile selectedProfile,editingProfile;
    private TextView selectedCredential; private boolean offerSave,openPreferred;
    private SmbHistory history; private static final String HISTORY_PREFS="smb_targets_v1", HISTORY_KEY="targets";
    private String address,shareName,login,realm,path="";
    private char[] secret; private boolean busy,connected,ascending=true,closed;
    private List<FileIdBothDirectoryInformation> currentFiles=new ArrayList<>();private boolean currentTruncated;
    int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String s,int size,int c,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(c);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    Button button(String s,Runnable task){return ui.button(s,PocketUi.Kind.SECONDARY,task);}
    EditText field(String hint,boolean pass){EditText e=pass?new EditText(this){@Override public boolean onTextContextMenuItem(int id){if(id==android.R.id.copy||id==android.R.id.cut)return true;return super.onTextContextMenuItem(id);}}:new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setMinHeight(dp(48));e.setTextColor(ui.palette.FG);e.setHintTextColor(ui.palette.MUTED);e.setInputType(InputType.TYPE_CLASS_TEXT|(pass?InputType.TYPE_TEXT_VARIATION_PASSWORD:0));ui.input(e);ui.add(form,e,8);return e;}
    @Override public void onCreate(Bundle b){
        PocketTheme.apply(this);super.onCreate(b);ui=new PocketUi(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        root=column();root.setBackgroundColor(ui.palette.BG);root.setPadding(dp(16),dp(12),dp(16),dp(12));if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bnd=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());v.setPadding(bnd.left+dp(16),bnd.top+dp(12),bnd.right+dp(16),Math.max(bnd.bottom,ime.bottom)+dp(12));return insets;});}setContentView(root);ui.systemBars();if(Build.VERSION.SDK_INT>=30)root.requestApplyInsets();
        vault=new SmbVault(this);history=SmbHistory.decode(getSharedPreferences(HISTORY_PREFS,MODE_PRIVATE).getString(HISTORY_KEY,""));
        form=column();form.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);form.addView(ui.heading(getString(R.string.smb_title),28));form.addView(text(getString(R.string.smb_subtitle),14,ui.palette.MUTED,false));form.addView(button(getString(R.string.smb_history_button),()->showHistory()));host=field(getString(R.string.smb_host),false);String ip=getIntent().getStringExtra("host");if(ip!=null&&MainActivity.privateIp(ip))host.setText(ip);domain=field(getString(R.string.smb_domain),false);user=field(getString(R.string.smb_user),false);password=field(getString(R.string.smb_password),true);password.setSaveEnabled(false);password.setFreezesText(false);
        password.setImeOptions(password.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        showPassword=new CheckBox(this);showPassword.setText(getString(R.string.show_password));showPassword.setTextSize(14);showPassword.setTextColor(ui.palette.FG);
        showPassword.setMinHeight(dp(48));showPassword.setMinimumHeight(dp(48));showPassword.setSaveEnabled(false);
        showPassword.setButtonTintList(new android.content.res.ColorStateList(
            new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{ui.palette.ACCENT,ui.palette.MUTED}));
        showPassword.setChecked(false);showPassword.setOnCheckedChangeListener((box,checked)->setPasswordVisible(checked));
        setPasswordVisible(false);ui.add(form,showPassword,4);
        selectedCredential=text("",14,ui.palette.MUTED,false);ui.add(form,selectedCredential,4);
        ui.add(form,button(getString(R.string.vault_choose),()->chooseProfile()),6);
        ui.add(form,button(getString(R.string.vault_manage),()->showVault()),6);
        android.text.TextWatcher watcher=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence x,int a,int c,int f){}
            public void onTextChanged(CharSequence x,int a,int b,int c){
                if(selectedProfile!=null&&(!selectedProfile.host.equals(host.getText().toString().trim())||!selectedProfile.domain.equals(domain.getText().toString().trim())||!selectedProfile.login.equals(user.getText().toString().trim())||password.length()>0))clearSelection();
            }
            public void afterTextChanged(android.text.Editable e){}
        };
        host.addTextChangedListener(watcher);domain.addTextChangedListener(watcher);user.addTextChangedListener(watcher);password.addTextChangedListener(watcher);
        ui.add(form,ui.button(getString(R.string.smb_list),PocketUi.Kind.PRIMARY,()->connect()),16);ui.add(form,ui.button(getString(R.string.smb_home),PocketUi.Kind.QUIET,()->finish()),8);formScroll=new ScrollView(this);formScroll.setFillViewport(true);formScroll.addView(form);root.addView(formScroll,new LinearLayout.LayoutParams(-1,0,1));
        sharePane=column();LinearLayout shareBar=new LinearLayout(this);shareBar.addView(button(getString(R.string.refresh),()->enumerate()),new LinearLayout.LayoutParams(0,-2,1));shareBar.addView(button(getString(R.string.smb_more),()->shareOptions()),new LinearLayout.LayoutParams(0,-2,1));shareBar.addView(button(getString(R.string.smb_disconnect),()->disconnect()),new LinearLayout.LayoutParams(0,-2,1));sharePane.addView(shareBar);sharePane.addView(button(getString(R.string.smb_history_button),()->switchHistory()));sharePane.addView(text(getString(R.string.smb_share_title),24,ui.palette.FG,true));shareSubtitle=text("",14,ui.palette.MUTED,false);sharePane.addView(shareSubtitle);ScrollView shareScroll=new ScrollView(this);shareRows=column();shareScroll.addView(shareRows);sharePane.addView(shareScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(sharePane,new LinearLayout.LayoutParams(-1,0,1));sharePane.setVisibility(View.GONE);
        browser=column();LinearLayout toolbar=new LinearLayout(this);toolbar.addView(button(getString(R.string.smb_up),()->up()),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button(getString(R.string.refresh),()->browse(path)),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button(getString(R.string.smb_sort),()->{ascending=!ascending;render();}),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button(getString(R.string.smb_disconnect),()->disconnect()),new LinearLayout.LayoutParams(0,-2,1));browser.addView(toolbar);
        breadcrumb=text("",20,ui.palette.FG,true);breadcrumb.setPadding(dp(4),dp(6),dp(4),dp(2));breadcrumb.setMaxLines(2);browser.addView(breadcrumb);details=text("",13,ui.palette.MUTED,false);details.setPadding(dp(4),0,0,dp(8));browser.addView(details);favorite=button(getString(R.string.smb_favorite),()->toggleCurrentFavorite());browser.addView(favorite);browser.addView(button(getString(R.string.smb_history_button),()->switchHistory()));
        listScroll=new ScrollView(this);rows=column();listScroll.addView(rows);browser.addView(listScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));browser.setVisibility(View.GONE);
        state=text(getString(R.string.smb_disconnected),14,ui.palette.ACCENT,false);state.setPadding(dp(3),dp(8),dp(3),0);root.addView(state);
        if(getIntent().getBooleanExtra(EXTRA_VAULT,false))root.post(()->showVault());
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
    @Override protected void onPause(){hidePassword();super.onPause();}
    static boolean simple(String s){return SmbHistory.validShare(s);}
    private void saveHistory(){getSharedPreferences(HISTORY_PREFS,MODE_PRIVATE).edit().putString(HISTORY_KEY,history.encode()).apply();}
    private void showHistory(){
        if(busy){state.setText(getString(R.string.smb_wait));return;}if(connected||choosing)return;
        LinearLayout content=column();content.setPadding(dp(16),dp(8),dp(16),dp(8));
        content.addView(text(getString(R.string.smb_history_help),14,ui.palette.MUTED,false));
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
        Button open=button(t.title()+"  ›",()->{selectTarget(t);dialog.dismiss();});open.setAllCaps(false);open.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);open.setMinHeight(dp(48));card.addView(open);
        LinearLayout actions=new LinearLayout(this);
        actions.addView(button(isFavorite?getString(R.string.smb_remove_favorite):getString(R.string.smb_add_favorite),()->{if(!history.setFavorite(t,!isFavorite)){Toast.makeText(this,getString(R.string.smb_favorites_limit),Toast.LENGTH_SHORT).show();return;}saveHistory();renderHistory(content,dialog);}),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button(getString(R.string.smb_delete_record),()->{new AlertDialog.Builder(this).setTitle(getString(R.string.smb_delete_record_title)).setMessage(getString(R.string.smb_delete_record_help)).setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete),(d,w)->{history.remove(t);saveHistory();renderHistory(content,dialog);}).show();}),new LinearLayout.LayoutParams(0,-2,1));card.addView(actions);
    }
    private void selectTarget(SmbHistory.Target t){
        clearSecret();clearSelection();editingProfile=null;host.setText(t.host);preferredShare=t.share;preferredHost=t.host;openPreferred=true;domain.setText("");user.setText("");hidePassword();password.setText("");
        state.setText(getString(R.string.vault_favorite_selected,t.title()));user.requestFocus();
    }
    private SmbHistory.Target currentTarget(){return new SmbHistory.Target(address,shareName);}
    private void updateFavoriteLabel(){favorite.setText(history.isFavorite(currentTarget())?getString(R.string.smb_favorited):getString(R.string.smb_not_favorited));}
    private void toggleCurrentFavorite(){if(busy){state.setText(getString(R.string.smb_wait));return;}if(!connected)return;SmbHistory.Target t=currentTarget();if(!history.setFavorite(t,!history.isFavorite(t))){state.setText(getString(R.string.smb_favorites_limit));return;}saveHistory();updateFavoriteLabel();}

    private void clearSelection(){selectedProfile=null;if(selectedCredential!=null)selectedCredential.setText("");if(showPassword!=null)showPassword.setEnabled(true);}
    private void switchHistory(){
        if(busy){state.setText(getString(R.string.smb_wait));return;}
        if(!connected&&!choosing){showHistory();return;}
        new AlertDialog.Builder(this).setTitle(getString(R.string.smb_connections)).setMessage(getString(R.string.vault_switch_help))
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.open),(d,w)->{disconnect();showHistory();}).show();
    }
    private AlertDialog secure(AlertDialog dialog){dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();return dialog;}
    private void chooseProfile(){
        if(busy){state.setText(getString(R.string.smb_wait));return;}if(connected||choosing)return;
        String target=host.getText().toString().trim();
        if(!SmbVaultCodec.validHost(target)){state.setText(getString(R.string.vault_enter_host));return;}
        List<SmbVaultCodec.Profile> profiles=vault.matching(target);
        if(profiles.isEmpty()){state.setText(getString(R.string.vault_none_host));return;}
        String[] names=new String[profiles.size()];for(int i=0;i<names.length;i++)names[i]=profiles.get(i).title();
        secure(new AlertDialog.Builder(this).setTitle(getString(R.string.vault_choose)).setItems(names,(d,i)->{
            SmbVaultCodec.Profile p=profiles.get(i);
            secure(new AlertDialog.Builder(this).setTitle(getString(R.string.vault_use))
                .setMessage(getString(R.string.vault_use_help,p.title()))
                .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.vault_use),(x,w)->{
                    if(!p.host.equals(host.getText().toString().trim()))return;
                    clearSelection();editingProfile=null;hidePassword();password.setText("");domain.setText(p.domain);user.setText(p.login);
                    selectedProfile=p;showPassword.setEnabled(false);selectedCredential.setText(getString(R.string.vault_selected,p.title()));
                }).create());
        }).setNegativeButton(getString(R.string.cancel),null).create());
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
            host.setText("");domain.setText("");user.setText("");hidePassword();password.setText("");
            state.setText(getString(R.string.vault_add_help));host.requestFocus();
        }),10);
        for(SmbVaultCodec.Profile p:listing.profiles){
            LinearLayout card=column();card.setPadding(dp(10),dp(6),dp(10),dp(6));card.setBackground(ui.shape(ui.palette.CARD,12,ui.palette.BORDER));ui.add(content,card,10);
            card.addView(text(p.title(),16,ui.palette.FG,true));
            ui.row(card,8,button(getString(R.string.vault_edit),()->secure(new AlertDialog.Builder(this)
                .setTitle(getString(R.string.vault_edit)).setMessage(getString(R.string.vault_edit_help,p.title()))
                .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.vault_edit),(d,w)->{
                    dialog.dismiss();clearSelection();editingProfile=p;openPreferred=false;preferredShare=null;preferredHost=null;
                    host.setText(p.host);domain.setText(p.domain);user.setText(p.login);hidePassword();password.setText("");password.requestFocus();state.setText(getString(R.string.vault_add_help));
                }).create())),button(getString(R.string.delete),()->deleteProfile(dialog,p.id,p.title())));
        }
        for(String id:listing.damaged)ui.add(content,button(getString(R.string.vault_damaged)+" "+id.substring(0,8)+" · "+getString(R.string.delete),()->deleteProfile(dialog,id,getString(R.string.vault_damaged)+" "+id.substring(0,8))),10);
        secure(dialog);
    }
    private void deleteProfile(AlertDialog parent,String id,String name){
        secure(new AlertDialog.Builder(this).setTitle(getString(R.string.delete)).setMessage(getString(R.string.vault_delete_help,name))
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete),(d,w)->{
                if(vault.remove(id)){if(selectedProfile!=null&&selectedProfile.id.equals(id))clearSelection();if(editingProfile!=null&&editingProfile.id.equals(id))editingProfile=null;parent.dismiss();showVault();}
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
            catch(Exception e){clearSelection();state.setText(getString(R.string.vault_error));return;}
        }else{
            secret=new char[password.length()];password.getText().getChars(0,password.length(),secret,0);
        }
        address=ip;login=u;realm=d;clearSelection();hidePassword();password.setText("");enumerate();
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
    private void enumerate(){
        if(busy||secret==null)return;busy=true;state.setText(getString(R.string.smb_list_loading));
        final char[] pwd=secret.clone();worker.execute(()->{boolean authenticated=false,account=false;List<Srvsvc.ShareEntry> found=null;try(SMBClient client=new SMBClient(config());Connection conn=client.connect(address);Session session=conn.authenticate(new AuthenticationContext(login,pwd,realm))){
            authenticated=true;account=!session.getSessionContext().isGuest()&&!session.getSessionContext().isAnonymous();found=SmbShareCatalog.list(session);
        }catch(Exception e){found=null;}finally{Arrays.fill(pwd,'\0');}
        final boolean loggedIn=authenticated,verifiedAccount=account;final List<Srvsvc.ShareEntry> result=found;
        runOnUiThread(()->{if(closed||isFinishing())return;busy=false;if(!verifiedAccount)offerSave=false;if(result!=null){availableShares=new ArrayList<>(result);enumerationFailed=false;showShares();state.setText(getString(R.string.smb_list_success));afterLogin();}else if(loggedIn){availableShares.clear();enumerationFailed=true;showShares();state.setText(getString(R.string.smb_list_failed));afterLogin();}else{authenticationFailed();}});
        });
    }
    private void authenticationFailed(){
        String previousShare=preferredShare,previousHost=preferredHost;boolean previousOpen=openPreferred;SmbVaultCodec.Profile pendingEdit=editingProfile;
        disconnect();preferredShare=previousShare;preferredHost=previousHost;openPreferred=previousOpen;editingProfile=pendingEdit;
        state.setText(getString(R.string.smb_auth_failed));password.requestFocus();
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
    private <T>T session(Operation<T> operation)throws Exception{char[] pwd=secret.clone();try(SMBClient client=new SMBClient(config());Connection conn=client.connect(address);Session session=conn.authenticate(new AuthenticationContext(login,pwd,realm));DiskShare disk=(DiskShare)session.connectShare(shareName)){return operation.execute(disk);}finally{Arrays.fill(pwd,'\0');}}
    private String join(String base,String name){return base.isEmpty()?name:base+"\\"+name;}
    private void up(){if(busy||!connected)return;if(path.isEmpty()){showShares();state.setText(getString(R.string.smb_choose_share));return;}int i=path.lastIndexOf('\\');browse(i<0?"":path.substring(0,i));}
    private void clearSecret(){if(secret!=null){Arrays.fill(secret,'\0');secret=null;}}
    private void disconnect(){if(busy){state.setText(getString(R.string.smb_wait));return;}connected=false;choosing=false;offerSave=false;openPreferred=false;editingProfile=null;preferredHost=null;preferredShare=null;clearSelection();clearSecret();hidePassword();password.setText("");availableShares.clear();shareRows.removeAllViews();currentFiles.clear();rows.removeAllViews();formScroll.setVisibility(View.VISIBLE);sharePane.setVisibility(View.GONE);browser.setVisibility(View.GONE);state.setText(getString(R.string.smb_logged_out));}
    private static boolean dir(FileIdBothDirectoryInformation f){return (f.getFileAttributes()&0x10)!=0;}
    private void browse(String target){if(busy||secret==null)return;busy=true;state.setText(getString(R.string.smb_opening));worker.execute(()->{try{
        SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> result=session(s->SmbDirectoryReader.list(s,target));
        runOnUiThread(()->{if(closed||isFinishing())return;busy=false;boolean initial=!connected;path=target;connected=true;choosing=false;currentFiles=result.items;currentTruncated=result.truncated;if(initial){history.recordSuccess(currentTarget());saveHistory();}updateFavoriteLabel();formScroll.setVisibility(View.GONE);sharePane.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);render();state.setText(getString(R.string.smb_connected, address));listScroll.scrollTo(0,0);});
    }catch(Exception e){runOnUiThread(()->{if(closed)return;busy=false;if(!connected&&!choosing)clearSecret();state.setText(getString(R.string.smb_folder_denied));});}});}
    private String size(long n){if(n<0)return "";if(n<1024)return getString(R.string.smb_size_bytes, n);if(n<1048576)return getString(R.string.smb_size_kb, n/1024d);if(n<1073741824L)return getString(R.string.smb_size_mb, n/1048576d);return getString(R.string.smb_size_gb, n/1073741824d);}
    private void render(){if(!connected||busy)return;rows.removeAllViews();breadcrumb.setText(shareName+(path.isEmpty()?"":" / "+path.replace('\\','/')));details.setText(getString(R.string.smb_items, address,currentFiles.size(),ascending?getString(R.string.smb_sort_asc):getString(R.string.smb_sort_desc)));
        List<FileIdBothDirectoryInformation> files=new ArrayList<>(currentFiles);files.sort((a,b)->{if(dir(a)!=dir(b))return dir(a)?-1:1;int c=a.getFileName().compareToIgnoreCase(b.getFileName());return ascending?c:-c;});
        int count=0;for(FileIdBothDirectoryInformation f:files){if(++count>500){rows.addView(text(getString(R.string.smb_limit_files),14,ui.palette.MUTED,false));break;}String n=f.getFileName();boolean folder=dir(f);LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(9),dp(10),dp(9));row.setBackground(ui.shape(ui.palette.CARD,12,ui.palette.BORDER));LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.bottomMargin=dp(4);rows.addView(row,l);
            ImageView icon=ui.fileIcon(folder);LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(dp(28),dp(28));iconParams.rightMargin=dp(12);row.addView(icon,iconParams);LinearLayout c=column();TextView name=text(n,16,ui.palette.FG,true);name.setMaxLines(2);c.addView(name);c.addView(text(folder?getString(R.string.smb_folder):size(f.getEndOfFile()),13,ui.palette.MUTED,false));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));row.addView(text(folder?"›":"↓",24,ui.palette.ACCENT,false));row.setMinimumHeight(dp(56));row.setOnClickListener(v->{if(folder)browse(join(path,n));else fileMenu(join(path,n),n,f.getEndOfFile());});
        }if(currentTruncated)rows.addView(text(getString(R.string.smb_limit_files),14,ui.palette.MUTED,false));else if(count==0)rows.addView(text(getString(R.string.smb_empty_folder),17,ui.palette.MUTED,false));}
    private void fileMenu(String remote,String name,long len){if(busy)return;String lower=name.toLowerCase(Locale.ROOT);boolean image=lower.matches(".*\\.(png|jpe?g|webp|gif)$");boolean txt=lower.matches(".*\\.(txt|log|csv|json|xml|md|ini|yaml|yml)$");boolean preview=(image&&len<=10*1024*1024)||(txt&&len<=1024*1024);
        boolean downloadable=DownloadPolicy.safeName(name)&&len>=0&&len<=DownloadPolicy.MAX_BYTES;
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(name).setMessage(getString(R.string.smb_size,size(len))+(downloadable?"":"\n"+getString(R.string.smb_download_limits)));
        if(downloadable)dialog.setPositiveButton(getString(R.string.smb_download),(d,w)->download(remote,name,len));dialog.setNeutralButton(preview?getString(R.string.smb_preview):getString(R.string.close),(d,w)->{if(preview)preview(remote,name,image);}).setNegativeButton(getString(R.string.cancel),null).show();}
    private <T>T readRemote(String remote,Reader<T> reader)throws Exception{return session(s->{try(com.hierynomus.smbj.share.File file=s.openFile(remote,EnumSet.of(AccessMask.GENERIC_READ),EnumSet.noneOf(FileAttributes.class),SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE));InputStream in=file.getInputStream()){return reader.apply(in);}});}
    private interface Reader<T>{T apply(InputStream in)throws Exception;}
    private void preview(String remote,String name,boolean image){busy=true;state.setText(getString(R.string.smb_reading));worker.execute(()->{try{
        int limit=image?10*1024*1024:65536;byte[] data=readRemote(remote,in->{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int k;while((k=in.read(b))!=-1){if(out.size()+k>limit){if(image)throw new IOException();out.write(b,0,Math.max(0,limit-out.size()));break;}out.write(b,0,k);}return out.toByteArray();});
        Bitmap bitmap=null;if(image){BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,bounds);if(bounds.outWidth<=0||bounds.outHeight<=0)throw new IOException();BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;while(bounds.outWidth/opts.inSampleSize>1600||bounds.outHeight/opts.inSampleSize>1600)opts.inSampleSize=Math.max(1,opts.inSampleSize)*2;bitmap=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(bitmap==null)throw new IOException();}
        final Bitmap pic=bitmap;runOnUiThread(()->{busy=false;if(closed)return;state.setText(getString(R.string.smb_preview));ScrollView sc=new ScrollView(this);if(pic!=null){ImageView v=new ImageView(this);v.setAdjustViewBounds(true);v.setImageBitmap(pic);sc.addView(v);}else{TextView v=text(new String(data,StandardCharsets.UTF_8),14,ui.palette.FG,false);v.setTextIsSelectable(true);v.setPadding(dp(12),dp(8),dp(12),dp(8));sc.addView(v);}new AlertDialog.Builder(this).setTitle(name).setView(sc).setPositiveButton(getString(R.string.close),null).show();});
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
    @Override public void onBackPressed(){if(connected&&!busy){up();return;}if(choosing&&!busy){disconnect();return;}if(busy){state.setText(getString(R.string.smb_wait));return;}super.onBackPressed();}
    @Override protected void onDestroy(){closed=true;worker.shutdownNow();clearSecret();super.onDestroy();}
}
