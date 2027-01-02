package com.pocketcommander.mobile;

import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Insets;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import java.util.concurrent.*;

/** Native, local SFTP browser. No saved SSH credentials, shell, command or remote/local write actions. */
public final class SftpActivity extends LocalizedActivity {
    private final FolderFilter filter = new FolderFilter();

    private void searchFolder() {
        if (busy) return;
        FolderSearch.open(this, ui, filter, () -> {
            render();
            listScroll.scrollTo(0, 0);
        });
    }

    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PocketUi ui;private LinearLayout root,form,browser,rows,observedPane,passwordPane;
    private ScrollView formScroll,listScroll;private EditText host,port,user,expected,password;
    private TextView observedLabel,status,pathLabel,summary;
    private Button inspectButton,verifyButton,connectButton,cancelButton,upButton,refreshButton,homeButton,disconnectButton;
    private SftpHostPin observed,verified;private String independent;
    private SftpCancellation operation,connectionToken;
    private SftpConnection remote;private SftpEndpoint connectedEndpoint;private SftpConnection.Listing current;
    private String homePath;private boolean busy,closed,updating,resumed;
    private TextReaderPanel textPanel;
    @Override public void onCreate(Bundle saved){
        PocketTheme.apply(this);super.onCreate(saved);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);ui=new PocketUi(this);
        root=ui.column();root.setBackgroundColor(ui.palette.BG);root.setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(12));
        if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((v,insets)->{
            Insets b=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()),ime=insets.getInsets(WindowInsets.Type.ime());
            v.setPadding(b.left+ui.dp(16),b.top+ui.dp(12),b.right+ui.dp(16),Math.max(b.bottom,ime.bottom)+ui.dp(12));return insets;
        });}
        form=ui.column();form.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        form.addView(ui.heading(getString(R.string.sftp_title),28));ui.add(form,ui.text(getString(R.string.sftp_subtitle),14,ui.palette.MUTED,false),6);
        LinearLayout target=ui.card();target.addView(ui.heading(getString(R.string.sftp_endpoint),18));
        host=field(target,R.string.sftp_host,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        String ip=getIntent().getStringExtra("host");if(SmbHistory.validHost(ip))host.setText(ip);
        port=field(target,R.string.sftp_port,InputType.TYPE_CLASS_NUMBER);port.setText("22");
        user=field(target,R.string.sftp_user,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        inspectButton=ui.button(getString(R.string.sftp_inspect),PocketUi.Kind.PRIMARY,()->inspect());ui.add(target,inspectButton,12);ui.add(form,target,12);
        observedPane=ui.card();observedPane.addView(ui.heading(getString(R.string.sftp_host_key),18));
        observedLabel=ui.text("",15,ui.palette.FG,true);observedLabel.setTextIsSelectable(false);ui.add(observedPane,observedLabel,8);
        ui.add(observedPane,ui.text(getString(R.string.sftp_verify_help),14,ui.palette.MUTED,false),8);
        expected=field(observedPane,R.string.sftp_expected_pin,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);expected.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});
        verifyButton=ui.button(getString(R.string.sftp_verify),PocketUi.Kind.SECONDARY,()->verifyPin());ui.add(observedPane,verifyButton,8);ui.add(form,observedPane,10);observedPane.setVisibility(View.GONE);
        passwordPane=ui.card();passwordPane.addView(ui.heading(getString(R.string.sftp_verified),18));
        password=new EditText(this){@Override public boolean onTextContextMenuItem(int id){if(id==android.R.id.copy||id==android.R.id.cut)return true;return super.onTextContextMenuItem(id);}};
        password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setSingleLine(true);password.setHint(getString(R.string.sftp_password));password.setSaveEnabled(false);password.setFreezesText(false);
        password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);password.setImeOptions(password.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        password.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1024)});ui.input(password);ui.add(passwordPane,password,8);
        connectButton=ui.button(getString(R.string.sftp_connect),PocketUi.Kind.PRIMARY,()->connect());ui.add(passwordPane,connectButton,8);ui.add(form,passwordPane,10);passwordPane.setVisibility(View.GONE);
        ui.add(form,ui.button(getString(R.string.close),PocketUi.Kind.QUIET,()->finish()),8);
        formScroll=new ScrollView(this);formScroll.setFillViewport(true);formScroll.addView(form);root.addView(formScroll,new LinearLayout.LayoutParams(-1,0,1));
        browser=ui.column();pathLabel=ui.heading("",20);pathLabel.setMaxLines(4);browser.addView(pathLabel);summary=ui.text("",14,ui.palette.MUTED,false);ui.add(browser,summary,5);
        upButton=ui.button(getString(R.string.smb_up),PocketUi.Kind.SECONDARY,()->{if(current!=null)browse(SftpPath.parent(current.path));});
        refreshButton=ui.button(getString(R.string.refresh),PocketUi.Kind.SECONDARY,()->{if(current!=null)browse(current.path);});
        homeButton=ui.button(getString(R.string.sftp_home),PocketUi.Kind.SECONDARY,()->{if(homePath!=null)browse(homePath);});
        disconnectButton=ui.button(getString(R.string.smb_disconnect),PocketUi.Kind.QUIET,()->disconnect());
        ui.row(browser,10,upButton,refreshButton);ui.row(browser,6,homeButton,disconnectButton,ui.button(getString(R.string.folder_search),PocketUi.Kind.SECONDARY,this::searchFolder));
        listScroll=new ScrollView(this);rows=ui.column();listScroll.addView(rows);browser.addView(listScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));browser.setVisibility(View.GONE);
        status=ui.text(getString(R.string.sftp_ready),14,ui.palette.FG,false);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);ui.add(root,status,8);
        cancelButton=ui.button(getString(R.string.sftp_cancel_connection),PocketUi.Kind.SECONDARY,()->cancelOperation());ui.add(root,cancelButton,6);cancelButton.setVisibility(View.GONE);
        setContentView(root);ui.systemBars();if(Build.VERSION.SDK_INT>=30)root.requestApplyInsets();
        android.text.TextWatcher targetWatcher=new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(!updating)clearVerification();}
            public void afterTextChanged(android.text.Editable s){}
        };
        host.addTextChangedListener(targetWatcher);port.addTextChangedListener(targetWatcher);user.addTextChangedListener(targetWatcher);
        expected.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(!updating){verified=null;independent=null;password.setText("");passwordPane.setVisibility(View.GONE);}}
            public void afterTextChanged(android.text.Editable s){}
        });
    }
    private EditText field(LinearLayout parent,int hint,int inputType){
        EditText e=new EditText(this);e.setHint(getString(hint));e.setInputType(inputType);e.setSingleLine(true);e.setSaveEnabled(false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);ui.input(e);ui.add(parent,e,8);return e;
    }
    private SftpEndpoint endpoint(){
        String number=port.getText().toString().trim();if(!number.matches("[1-9][0-9]{0,4}"))throw new IllegalArgumentException();
        return new SftpEndpoint(host.getText().toString().trim(),Integer.parseInt(number),user.getText().toString().trim());
    }
    private void clearVerification(){
        observed=null;verified=null;independent=null;updating=true;
        try{expected.setText("");password.setText("");observedLabel.setText("");}
        finally{updating=false;}
        observedPane.setVisibility(View.GONE);passwordPane.setVisibility(View.GONE);
    }
    private void lock(boolean locked){
        for(View v:new View[]{host,port,user,expected,password,inspectButton,verifyButton,connectButton,upButton,refreshButton,homeButton,disconnectButton})v.setEnabled(!locked);
        cancelButton.setVisibility(locked?View.VISIBLE:View.GONE);
    }
    private void begin(SftpCancellation token,int message){operation=token;busy=true;lock(true);status.setText(getString(message));}
    private boolean finishOperation(SftpCancellation token){
        if(operation!=token)return false;
        operation=null;busy=false;lock(false);return !closed&&!isFinishing();
    }
    private void inspect(){
        if(busy||remote!=null)return;SftpEndpoint endpoint;
        try{endpoint=endpoint();}catch(Exception e){status.setText(getString(R.string.sftp_invalid_endpoint));return;}
        clearVerification();
        SftpCancellation token=new SftpCancellation(endpoint);begin(token,R.string.sftp_inspecting);
        worker.execute(()->{
            SftpHostPin result=null;int error=R.string.sftp_connection_failed;
            try{result=SftpConnection.inspect(endpoint,token);}catch(SftpConnection.Failure failure){error=error(failure);}
            final SftpHostPin found=result;final int message=error;
            runOnUiThread(()->{
                if(!finishOperation(token))return;
                // Inspection closes its own socket without conflating completion and user cancellation.
                if(found==null||!resumed||token.cancelled()){status.setText(getString(!resumed||token.cancelled()?R.string.sftp_cancelled:message));return;}
                try{if(!endpoint.equals(endpoint()))return;}catch(Exception e){return;}
                observed=found;observedLabel.setText(getString(R.string.sftp_observed,endpoint.title(),found.keyType,found.fingerprint));
                observedPane.setVisibility(View.VISIBLE);status.setText(getString(R.string.sftp_compare));expected.requestFocus();
            });
        });
    }
    private void verifyPin(){
        if(busy||observed==null)return;SftpEndpoint target;
        try{target=endpoint();}catch(Exception e){status.setText(getString(R.string.sftp_invalid_endpoint));return;}
        String value=expected.getText().toString().trim();verified=null;independent=null;password.setText("");passwordPane.setVisibility(View.GONE);
        if(!observed.endpoint.equals(target)||!observed.agrees(value)){status.setText(getString(R.string.sftp_mismatch));return;}
        verified=observed;independent=value;passwordPane.setVisibility(View.VISIBLE);status.setText(getString(R.string.sftp_verified));password.requestFocus();passwordPane.post(()->formScroll.smoothScrollTo(0,passwordPane.getTop()));
    }
    private void connect(){
        if(busy||remote!=null)return;
        SftpEndpoint target;try{target=endpoint();}catch(Exception e){status.setText(getString(R.string.sftp_invalid_endpoint));return;}
        if(verified==null||!verified.endpoint.equals(target)||!verified.agrees(independent)){status.setText(getString(R.string.sftp_mismatch));return;}
        if(password.length()==0){status.setText(getString(R.string.sftp_password_required));return;}
        char[] secret=new char[password.length()];password.getText().getChars(0,password.length(),secret,0);password.setText("");
        final SftpHostPin pin=verified;final String confirmation=independent;SftpCancellation token=new SftpCancellation(target);begin(token,R.string.sftp_connecting);
        worker.execute(()->{
            SftpConnection connection=null;SftpConnection.Listing listing=null;String home=null;int message=R.string.sftp_connection_failed;
            try{connection=SftpConnection.connect(target,pin,confirmation,secret,token);home=connection.home();listing=connection.list(home);}
            catch(Exception e){message=error(e);if(connection!=null){connection.close();connection=null;}}
            finally{Arrays.fill(secret,'\0');}
            if(token.cancelled()&&connection!=null){connection.close();connection=null;listing=null;}
            final SftpConnection found=connection;final SftpConnection.Listing files=listing;final String ownHome=home;final int failure=message;
            runOnUiThread(()->{
                boolean allowed=finishOperation(token);
                if(!allowed||!resumed||token.cancelled()){dispose(found);if(allowed)status.setText(getString(R.string.sftp_cancelled));return;}
                if(found==null||files==null){if(failure==R.string.sftp_mismatch)clearVerification();status.setText(getString(failure));return;}
                remote=found;connectionToken=token;connectedEndpoint=target;homePath=ownHome;current=files;
                formScroll.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);render();status.setText(getString(R.string.sftp_connected,target.title()));
            });
        });
    }
    private void browse(String path){
        if(busy||remote==null)return;SftpConnection connection=remote;SftpCancellation token=connectionToken;
        begin(token,R.string.sftp_listing);
        worker.execute(()->{
            SftpConnection.Listing files=null;int failure=R.string.sftp_read_failed;
            try{files=connection.list(path);}catch(Exception e){failure=error(e);}
            final SftpConnection.Listing result=files;final int message=failure;
            runOnUiThread(()->{
                if(!finishOperation(token))return;
                if(token.cancelled()||!resumed||!connection.alive()){boolean cancelled=token.cancelled()||!resumed;disconnect();status.setText(getString(cancelled?R.string.sftp_cancelled:R.string.sftp_connection_failed));return;}
                if(result==null){status.setText(getString(message));return;}if(current==null||!result.path.equals(current.path))filter.set("");current=result;render();status.setText(getString(R.string.sftp_connected,connectedEndpoint.title()));
            });
        });
    }
    private void render(){
        if(current==null)return;rows.removeAllViews();pathLabel.setText(current.path);upButton.setEnabled(!"/".equals(current.path));
        String info=getString(R.string.sftp_items,current.entries.size());
        if(current.truncated)info+="\n"+getString(R.string.sftp_truncated,SftpConnection.MAX_ENTRIES);
        if(current.skipped>0)info+="\n"+getString(R.string.sftp_skipped,current.skipped);
        if(filter.active()){
            int matches=0;
            for(SftpConnection.Entry item:current.entries) if(filter.matches(item.name)) matches++;
            info+="\n"+getString(R.string.folder_matches,matches,filter.query());
        }
        summary.setText(info);
        if(current.entries.isEmpty()){ui.add(rows,ui.text(getString(R.string.smb_empty_folder),16,ui.palette.MUTED,false),12);return;}
        for(SftpConnection.Entry entry:current.entries){
            if(!filter.matches(entry.name)) continue;
            String type=entry.type==SftpConnection.Type.DIRECTORY?getString(R.string.smb_folder):entry.type==SftpConnection.Type.LINK?getString(R.string.sftp_symlink):entry.type==SftpConnection.Type.FILE?size(entry.size):getString(R.string.sftp_other);
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10));row.setBackground(ui.shape(ui.palette.CARD,12,ui.palette.BORDER));row.setMinimumHeight(ui.dp(56));
            ImageView icon=ui.fileIcon(entry.type==SftpConnection.Type.DIRECTORY);LinearLayout.LayoutParams iconParams=new LinearLayout.LayoutParams(ui.dp(28),ui.dp(28));iconParams.rightMargin=ui.dp(12);row.addView(icon,iconParams);
            LinearLayout content=ui.column();TextView name=ui.text(entry.name,16,ui.palette.FG,true);name.setMaxLines(2);content.addView(name);ui.add(content,ui.text(type,13,ui.palette.MUTED,false),4);row.addView(content,new LinearLayout.LayoutParams(0,-2,1));
            if(entry.type==SftpConnection.Type.DIRECTORY||entry.type==SftpConnection.Type.FILE)row.addView(ui.text("›",24,ui.palette.ACCENT,false));
            row.setOnClickListener(v->entry(entry));ui.add(rows,row,6);
        }
        listScroll.scrollTo(0,0);
    }
    private String size(long bytes){if(bytes<0)return getString(R.string.sftp_unknown_size);if(bytes<1024)return getString(R.string.smb_size_bytes,bytes);if(bytes<1048576)return getString(R.string.smb_size_kb,bytes/1024d);if(bytes<1073741824L)return getString(R.string.smb_size_mb,bytes/1048576d);return getString(R.string.smb_size_gb,bytes/1073741824d);}
    private void entry(SftpConnection.Entry value){
        if(busy||current==null||remote==null)return;
        if(value.type==SftpConnection.Type.DIRECTORY){try{browse(SftpPath.join(current.path,value.name));}catch(Exception e){status.setText(getString(R.string.sftp_read_failed));}return;}
        if(value.type!=SftpConnection.Type.FILE||!TextDocument.supported(value.name)){status.setText(getString(R.string.sftp_unsupported));return;}
        if(value.size>TextDocument.MAX_BYTES){status.setText(getString(R.string.sftp_text_limit));return;}
        SftpConnection connection=remote;SftpCancellation token=connectionToken;String parent=current.path;begin(token,R.string.text_loading);
        worker.execute(()->{
            TextDocument.Candidate doc=null;int failure=R.string.sftp_read_failed;
            try{doc=connection.readText(parent,value.name);}catch(Exception e){failure=error(e);}
            final TextDocument.Candidate result=doc;final int message=failure;
            runOnUiThread(()->{
                if(!finishOperation(token))return;
                if(token.cancelled()||!resumed||!connection.alive()){boolean cancelled=token.cancelled()||!resumed;disconnect();status.setText(getString(cancelled?R.string.sftp_cancelled:R.string.sftp_connection_failed));return;}
                if(result==null){status.setText(getString(message));return;}
                browser.setVisibility(View.GONE);status.setVisibility(View.GONE);
                textPanel=new TextReaderPanel(this,ui,value.name,result,()->closeText());root.addView(textPanel,root.indexOfChild(status),new LinearLayout.LayoutParams(-1,0,1));
            });
        });
    }
    private int error(Exception e){
        if(e instanceof TextDocument.Failure)switch(((TextDocument.Failure)e).kind){
            case TOO_LARGE:return R.string.sftp_text_limit;case BINARY:return R.string.sftp_binary;case ENCODING:return R.string.text_encoding_invalid;case CANCELLED:return R.string.sftp_cancelled;case CHANGED:return R.string.text_changed;
        }
        if(e instanceof SftpConnection.Failure)switch(((SftpConnection.Failure)e).kind){
            case CANCELLED:return R.string.sftp_cancelled;case KEY_MISMATCH:return R.string.sftp_mismatch;case AUTHENTICATION:return R.string.sftp_auth_failed;case CONNECTION:return R.string.sftp_connection_failed;default:return R.string.sftp_read_failed;
        }
        return R.string.sftp_read_failed;
    }
    private void closeText(){
        if(textPanel==null)return;textPanel.clear();root.removeView(textPanel);textPanel=null;status.setVisibility(View.VISIBLE);
        if(remote!=null)browser.setVisibility(View.VISIBLE);
    }
    private void dispose(SftpConnection connection){
        if(connection==null)return;try{worker.execute(connection::close);}catch(RejectedExecutionException ignored){connection.close();}
    }
    private void cancelOperation(){
        if(operation!=null){operation.cancel();status.setText(getString(R.string.sftp_cancelling));}
    }
    private void disconnect(){
        if(busy){cancelOperation();return;}
        closeText();SftpConnection old=remote;remote=null;filter.set("");current=null;homePath=null;connectedEndpoint=null;
        if(connectionToken!=null){connectionToken.cancel();connectionToken=null;}dispose(old);
        browser.setVisibility(View.GONE);formScroll.setVisibility(View.VISIBLE);status.setVisibility(View.VISIBLE);password.setText("");status.setText(getString(R.string.sftp_ready));
    }
    @Override protected void onResume(){super.onResume();resumed=true;}
    @Override protected void onPause(){resumed=false;password.setText("");closeText();if(busy)cancelOperation();else disconnect();super.onPause();}
    @Override public void onBackPressed(){if(textPanel!=null){closeText();return;}if(busy){cancelOperation();return;}if(remote!=null){if(current!=null&&!current.path.equals("/"))browse(SftpPath.parent(current.path));else disconnect();return;}super.onBackPressed();}
    @Override protected void onDestroy(){closed=true;cancelOperation();if(connectionToken!=null)connectionToken.cancel();dispose(remote);remote=null;closeText();password.setText("");worker.shutdown();super.onDestroy();}
}
