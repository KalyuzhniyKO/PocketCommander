package com.pocketcommander.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.view.View;
import android.widget.*;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends LocalizedActivity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool=Executors.newFixedThreadPool(4);
    private JSONArray devices=new JSONArray();
    private final DeviceStorageGate storageGate=new DeviceStorageGate();
    private LinearLayout root,list;
    private TextView headline;
    private PocketUi ui;
    private boolean active,refreshing; private Updater updater;
    private long generation;
    private final Runnable ticker=new Runnable(){public void run(){if(active){refresh();updater.auto();main.postDelayed(this,15000);}}};
    @Override public void onCreate(Bundle saved){PocketTheme.apply(this);super.onCreate(saved);load();updater=new Updater(this);build();}
    @Override protected void onResume(){super.onResume();active=true;updater.resume();main.removeCallbacks(ticker);ticker.run();}
    @Override protected void onPause(){active=false;updater.pause();main.removeCallbacks(ticker);super.onPause();}
    @Override protected void onDestroy(){updater.close();pool.shutdownNow();super.onDestroy();}
    static boolean privateIp(String raw){
        if(!raw.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return false;
        String[] s=raw.split("\\.");int[] a=new int[4];for(int i=0;i<4;i++){a[i]=Integer.parseInt(s[i]);if(a[i]>255 || !Integer.toString(a[i]).equals(s[i]))return false;}
        return a[0]==127||a[0]==10||a[0]==192&&a[1]==168||a[0]==172&&a[1]>=16&&a[1]<=31||a[0]==100&&a[1]>=64&&a[1]<=127;
    }
    static void validate(JSONObject d)throws Exception{
        String n=d.getString("name"),ip=d.getString("address"),pin=d.getString("pin"),token=d.getString("token");int port=d.getInt("port");
        if(n.trim().isEmpty()||n.length()>80||!privateIp(ip)||port<1024||port>65535||!pin.matches("[a-fA-F0-9]{64}")||!token.matches("[a-zA-Z0-9_-]{40,128}"))throw new Exception("invalid pairing");
    }
    private static SecretKey key(boolean allowCreate) throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias("pocket-v1")){if(!allowCreate)throw new GeneralSecurityException("stored key unavailable");KeyGenerator k=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");k.init(new KeyGenParameterSpec.Builder("pocket-v1",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());k.generateKey();}
        return (SecretKey)ks.getKey("pocket-v1",null);
    }
    private void storageBlocked(){
        storageGate.block();
        Toast.makeText(this,getString(R.string.main_storage_readonly),Toast.LENGTH_LONG).show();
    }
    private void load(){
        storageGate.block();
        try{
            String v=getPreferences(0).getString("devices",null);
            if(v==null){storageGate.loaded(null);return;}
            byte[] b=Base64.decode(v,Base64.NO_WRAP);if(b.length<29)throw new GeneralSecurityException();
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Arrays.copyOfRange(b,0,12)));
            JSONArray candidate=new JSONArray(new String(c.doFinal(Arrays.copyOfRange(b,12,b.length)),StandardCharsets.UTF_8));
            if(candidate.length()>20)throw new GeneralSecurityException();
            for(int i=0;i<candidate.length();i++)validate(candidate.getJSONObject(i));
            devices=candidate;storageGate.loaded(v);
        }catch(Exception e){devices=new JSONArray();storageBlocked();}
    }
    private boolean save(JSONArray value){
        // Failed/missing-key decryption is not equivalent to an empty device list.
        // Keep unreadable bytes; also refuse stale concurrent Activity writes.
        try{
            if(!storageGate.mayWrite(getPreferences(0).getString("devices",null))){
                storageBlocked();return false;
            }
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,key(storageGate.mayCreateKey()));
            byte[] cipher=c.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream b=new ByteArrayOutputStream();b.write(c.getIV());b.write(cipher);
            String encrypted=Base64.encodeToString(b.toByteArray(),Base64.NO_WRAP);
            if(!getPreferences(0).edit().putString("devices",encrypted).commit())throw new GeneralSecurityException();
            storageGate.saved(encrypted);devices=value;return true;
        }catch(Exception ex){storageBlocked();return false;}
    }
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private void build(){
        ui=new PocketUi(this);root=ui.page();
        ui.add(root,ui.text("POCKET COMMANDER",12,ui.palette.ACCENT,true),0);
        ui.add(root,ui.heading(getString(R.string.main_title),28),8);
        ui.add(root,ui.text(getString(R.string.main_subtitle),14,ui.palette.MUTED,false),5);
        ui.add(root,ui.button(getString(R.string.settings),PocketUi.Kind.QUIET,this::appSettings),6);
        if(!storageGate.readable())ui.add(root,ui.text(getString(R.string.main_storage_readonly),14,ui.palette.WARNING,false),6);

        LinearLayout summary=ui.card();
        ui.add(summary,ui.text(getString(R.string.main_status_heading),12,ui.palette.MUTED,true),0);
        headline=ui.text("",19,ui.palette.FG,true);ui.add(summary,headline,8);
        ui.row(summary,12,ui.button(getString(R.string.main_add_pc_plus),PocketUi.Kind.PRIMARY,this::pair),
            ui.button(getString(R.string.main_discover),PocketUi.Kind.SECONDARY,()->startActivityForResult(new Intent(this,DiscoveryActivity.class),31)));
        ui.add(summary,ui.button(getString(R.string.map_title),PocketUi.Kind.QUIET,()->startActivityForResult(new Intent(this,DiscoveryActivity.class).putExtra(DiscoveryActivity.EXTRA_MAP,true),31)),8);
        ui.add(root,summary,20);

        ui.row(root,14,ui.button(getString(R.string.main_refresh_status),PocketUi.Kind.QUIET,this::refresh),
            ui.button(getString(R.string.main_smb),PocketUi.Kind.SECONDARY,()->startActivity(new Intent(this,SmbActivity.class))));
        ui.add(root,ui.button(getString(R.string.sftp_title),PocketUi.Kind.SECONDARY,()->startActivity(new Intent(this,SftpActivity.class))),10);
        ui.add(root,ui.heading(getString(R.string.main_paired_pc),18),22);
        list=ui.column();ui.add(root,list,10);renderInitial();

        LinearLayout update=ui.card();
        ui.add(update,ui.heading(getString(R.string.main_updates),16),0);
        TextView updateLine=ui.text("",13,ui.palette.MUTED,false);updater.bindStatus(updateLine);
        updateLine.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);ui.add(update,updateLine,8);
        ui.row(update,10,ui.button(getString(R.string.main_check_update),PocketUi.Kind.SECONDARY,()->updater.force()),
            ui.button(getString(R.string.update_settings),PocketUi.Kind.QUIET,()->updater.menu()));
        ui.add(root,update,20);
    }
    private void appSettings(){
        new AlertDialog.Builder(this).setTitle(getString(R.string.app_settings))
            .setItems(new String[]{getString(R.string.appearance),getString(R.string.language),getString(R.string.vault_manage)},(dialog,which)->{if(which==0)themeSettings();else if(which==1)AppLanguage.show(this);else startActivity(new Intent(this,SmbActivity.class).putExtra(SmbActivity.EXTRA_VAULT,true));})
            .setNegativeButton(getString(R.string.close),null).show();
    }
    private void themeSettings(){
        String current=PocketTheme.mode(this);
        new AlertDialog.Builder(this).setTitle(getString(R.string.appearance))
            .setSingleChoiceItems(new String[]{getString(R.string.system_choice),getString(R.string.light_theme),getString(R.string.dark_theme)},ThemeMode.index(current),(dialog,which)->{
                String next=ThemeMode.modeAt(which);dialog.dismiss();
                if(next.equals(current))return;
                if(PocketTheme.save(this,next))recreate();
                else Toast.makeText(this,getString(R.string.settings_save_failed),Toast.LENGTH_LONG).show();
            }).setNegativeButton(getString(R.string.close),null).show();
    }
    private void renderInitial(){
        list.removeAllViews();
        headline.setText(devices.length()==0?getString(R.string.main_no_pcs):getString(R.string.main_pcs_checking, devices.length()));
        if(devices.length()==0){
            LinearLayout card=ui.card();
            ui.addBadge(card,getString(R.string.main_first_pair),ui.palette.ACCENT,0);
            ui.add(card,ui.text(getString(R.string.main_add_first),20,ui.palette.FG,true),12);
            ui.add(card,ui.text(getString(R.string.main_pair_help),14,ui.palette.MUTED,false),8);
            ui.add(card,ui.text(getString(R.string.main_smb_help),13,ui.palette.MUTED,false),12);
            ui.add(list,card,0);
        }else for(int i=0;i<devices.length();i++)try{ui.add(list,card(devices.getJSONObject(i),null,getString(R.string.main_pending),i),i==0?0:10);}catch(Exception ignored){}
    }
    private void pair(){
        if(!storageGate.readable()){storageBlocked();return;}pair(null,0);}
    private void pair(String expectedIp,int expectedPort){
        if(!storageGate.readable()){storageBlocked();return;}
        new AlertDialog.Builder(this).setTitle(getString(R.string.main_add_pc))
            .setMessage(expectedIp==null?getString(R.string.qr_pair_help):getString(R.string.qr_pair_expected,expectedIp,expectedPort))
            .setPositiveButton(getString(R.string.qr_scan),(d,w)->{
                Intent intent=new Intent(this,QrScanActivity.class);if(expectedIp!=null)intent.putExtra(QrScanActivity.EXTRA_IP,expectedIp).putExtra(QrScanActivity.EXTRA_PORT,expectedPort);
                startActivityForResult(intent,32);
            }).setNeutralButton(getString(R.string.qr_manual),(d,w)->manualPair(expectedIp,expectedPort))
            .setNegativeButton(getString(R.string.cancel),null).show();
    }
    private void securePairDialog(AlertDialog dialog){if(dialog.getWindow()!=null)dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);dialog.show();if(dialog.getWindow()!=null)dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);}
    private void manualPair(String expectedIp,int expectedPort){
        EditText input=new EditText(this){@Override public boolean onTextContextMenuItem(int id){if(id==android.R.id.copy||id==android.R.id.cut)return true;return super.onTextContextMenuItem(id);}};
        input.setHint(getString(R.string.main_code_hint));input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(PairingCode.MAX)});input.setSaveEnabled(false);input.setFreezesText(false);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);input.setImeOptions(input.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);ui.input(input);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(getString(R.string.qr_manual)).setMessage(expectedIp==null?getString(R.string.main_pair_instructions):getString(R.string.main_pair_found,expectedIp,expectedPort,getString(R.string.main_pair_instructions)))
            .setView(input).setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.add),null).create();
        dialog.setOnDismissListener(v->input.setText(""));
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
            try{JSONObject parsed=PairingCode.parse(input.getText().toString(),expectedIp,expectedPort);validate(parsed);dialog.dismiss();confirmPair(parsed);}
            catch(Exception e){input.setError(getString(R.string.main_invalid_pair));}
        }));securePairDialog(dialog);
    }
    private void confirmPair(JSONObject parsed)throws Exception{
        validate(parsed);String address=parsed.getString("address");int port=parsed.getInt("port");String fingerprint=parsed.getString("pin");
        boolean replace=false;String oldPin="";
        for(int i=0;i<devices.length();i++){JSONObject old=devices.getJSONObject(i);if(old.getString("address").equals(address)&&old.getInt("port")==port){replace=true;oldPin=old.getString("pin");break;}}
        String message=getString(R.string.qr_confirm_help,parsed.getString("name"),address,port,formatPin(fingerprint));
        if(replace)message+="\n\n"+getString(oldPin.equalsIgnoreCase(fingerprint)?R.string.qr_replace_same:R.string.qr_replace_changed,formatPin(oldPin));
        AlertDialog confirm=new AlertDialog.Builder(this).setTitle(getString(R.string.qr_confirm)).setMessage(message)
            .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.qr_connect),(d,w)->commitPair(parsed)).create();
        securePairDialog(confirm);
    }
    private static String formatPin(String pin){return pin.toUpperCase(Locale.ROOT).replaceAll("(.{8})(?!$)","$1 ");}
    private void commitPair(JSONObject d){
        try{
            validate(d);JSONArray next=new JSONArray();
            for(int i=0;i<devices.length();i++){JSONObject old=devices.getJSONObject(i);if(!(old.getString("address").equals(d.getString("address"))&&old.getInt("port")==d.getInt("port")))next.put(old);}
            if(next.length()>=20)throw new Exception();next.put(d);
            if(save(next)){generation++;refreshing=false;renderInitial();refresh();}
        }catch(Exception e){Toast.makeText(this,getString(R.string.main_invalid_pair),Toast.LENGTH_LONG).show();}
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req==31&&result==RESULT_OK&&data!=null){String ip=data.getStringExtra("pair_address");int port=data.getIntExtra("pair_port",0);if(ip!=null&&privateIp(ip)&&port>=1024&&port<=65535)pair(ip,port);}
        else if(req==32&&data!=null){
            String ip=data.getStringExtra(QrScanActivity.EXTRA_IP);int port=data.getIntExtra(QrScanActivity.EXTRA_PORT,0);
            if(ip!=null&&(!privateIp(ip)||port<1024||port>65535))return;
            if(result==RESULT_FIRST_USER){manualPair(ip,port);return;}
            if(result==RESULT_OK){String code=data.getStringExtra(QrScanActivity.EXTRA_CODE);data.removeExtra(QrScanActivity.EXTRA_CODE);
                try{confirmPair(PairingCode.parse(code,ip,port));}catch(Exception e){Toast.makeText(this,getString(R.string.main_invalid_pair),Toast.LENGTH_LONG).show();}
            }
        }
    }
    private void remove(int index){new AlertDialog.Builder(this).setTitle(getString(R.string.main_remove_title)).setMessage(getString(R.string.main_remove_message)).setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.delete),(d,w)->{JSONArray next=new JSONArray();for(int i=0;i<devices.length();i++)if(i!=index)next.put(devices.optJSONObject(i));if(save(next)){generation++;refreshing=false;renderInitial();refresh();}}).show();}
    private LinearLayout card(JSONObject d,JSONObject m,String error,int index){
        LinearLayout l=ui.card();
        TextView name=ui.text(d.optString("name"),21,ui.palette.FG,true);ui.add(l,name,0);
        ui.add(l,ui.text(d.optString("address")+":"+d.optInt("port"),13,ui.palette.MUTED,false),5);
        String status=m==null?(error==null?getString(R.string.main_pending):error):getString(R.string.main_online);
        ui.addBadge(l,status,m==null?ui.palette.WARNING:ui.palette.ACCENT,10);
        if(m!=null){
            String os=m.optString("os","");if(!os.isEmpty())ui.add(l,ui.text(os,13,ui.palette.MUTED,false),8);
            double cpu=m.optDouble("cpu_percent",Double.NaN);
            if(Double.isFinite(cpu)&&cpu>=0&&cpu<=100)metric(l,getString(R.string.main_cpu),getString(R.string.main_percent, Math.round(cpu)),cpu);
            longMetric(l,getString(R.string.main_ram),m.optLong("ram_used",-1),m.optLong("ram_total",-1));
            diskMetrics(l,m);
            long uptime=m.optLong("uptime_s",-1);int count=m.optInt("cpu_count",0);
            if(uptime>=0||count>0){
                String info=(uptime>=0?getString(R.string.main_uptime, uptime/86400,uptime%86400/3600):"");
                if(count>0)info+=(info.isEmpty()?"":" · ")+getString(R.string.main_logical_cpu, count);
                ui.add(l,ui.text(info,13,ui.palette.MUTED,false),12);
            }
            double battery=m.optDouble("battery_percent",Double.NaN);
            if(Double.isFinite(battery)&&battery>=0&&battery<=100)ui.add(l,ui.text((m.optBoolean("battery_plugged")?getString(R.string.main_battery_powered, Math.round(battery)):getString(R.string.main_battery, Math.round(battery))),13,ui.palette.MUTED,false),6);
        }else if(!getString(R.string.main_pending).equals(status)){
            ui.add(l,ui.text(getString(getString(R.string.main_pairing_revoked).equals(status)?R.string.main_pairing_revoked_help:R.string.main_unreachable_help),13,ui.palette.MUTED,false),8);
        }
        Button files=ui.button(getString(R.string.main_open_files),PocketUi.Kind.SECONDARY,()->startActivity(new Intent(this,SmbActivity.class).putExtra("host",d.optString("address")).putExtra("pc_name",d.optString("name"))));
        files.setContentDescription(getString(R.string.main_open_files_named, d.optString("name")));
        Button menu=ui.button(getString(R.string.main_actions),PocketUi.Kind.QUIET,()->deviceMenu(d,m,index));
        menu.setContentDescription(getString(R.string.main_actions_named, d.optString("name")));ui.row(l,14,files,menu);
        return l;
    }
    private void deviceMenu(JSONObject d,JSONObject m,int index){
        ArrayList<String> labels=new ArrayList<>(), commands=new ArrayList<>();
        JSONArray actions=m==null?null:m.optJSONArray("actions");
        if(actions!=null)for(int i=0;i<actions.length();i++){
            String action=actions.optString(i);
            String title="lock".equals(action)?getString(R.string.main_lock):"restart".equals(action)?getString(R.string.main_restart):"poweroff".equals(action)?getString(R.string.main_poweroff):null;
            if(title!=null&&!commands.contains(action)){commands.add(action);labels.add(title);}
        }
        labels.add(getString(R.string.main_remove_pc));commands.add("remove");
        new AlertDialog.Builder(this).setTitle(d.optString("name")).setItems(labels.toArray(new String[0]),(dialog,which)->{
            String command=commands.get(which);
            if("remove".equals(command))remove(index);
            else control(d,command,labels.get(which));
        }).setNegativeButton(getString(R.string.close),null).show();
    }
    private void diskMetrics(LinearLayout l,JSONObject data){
        Integer physical=DiskMetrics.windowsDiskCount(data);
        if(physical!=null)ui.add(l,ui.text(getString(R.string.disk_windows_count,physical),14,ui.palette.MUTED,true),12);
        DiskMetrics disks=DiskMetrics.parse(data);
        if(disks.legacy||disks.volumes.isEmpty()){
            longMetric(l,getString(R.string.disk_system_only),data.optLong("disk_used",-1),data.optLong("disk_total",-1));
            ui.add(l,ui.text(getString(disks.legacy?R.string.disk_update_agent:R.string.disk_unavailable),12,ui.palette.MUTED,false),5);
            return;
        }
        ui.add(l,ui.text(getString(R.string.disk_mounted),14,ui.palette.MUTED,true),12);
        for(DiskMetrics.Volume v:disks.volumes)longMetric(l,v.mount,v.used,v.total);
        ui.add(l,ui.text(getString(disks.partial?R.string.disk_partial:R.string.disk_scope),12,ui.palette.MUTED,false),5);
    }
    private void longMetric(LinearLayout l,String name,long used,long total){
        if(total<=0||used<0||used>total)return;
        metric(l,name,getString(R.string.main_gib, used/1073741824d,total/1073741824d),100d*used/total);
    }
    private void metric(LinearLayout l,String name,String value,double percentage){
        TextView text=ui.text(name+"  ·  "+value,14,ui.palette.FG,true);ui.add(l,text,12);
        ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        p.setMax(100);p.setProgress((int)Math.max(0,Math.min(100,percentage)));
        p.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.palette.ACCENT));
        p.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(ui.palette.BORDER));
        p.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(8));lp.topMargin=dp(6);l.addView(p,lp);
    }
    private void refresh(){
        if(refreshing||isFinishing())return;
        if(devices.length()==0){headline.setText(getString(R.string.main_no_pcs));return;}
        refreshing=true;final long id=++generation;final JSONArray snapshot=devices;final int n=snapshot.length();
        final JSONObject[] values=new JSONObject[n];final String[] errors=new String[n];
        final java.util.concurrent.atomic.AtomicInteger left=new java.util.concurrent.atomic.AtomicInteger(n);
        headline.setText(getString(R.string.main_checking_devices, n));
        for(int j=0;j<n;j++){final int index=j;pool.execute(()->{
            try{values[index]=request(snapshot.getJSONObject(index),"/v1/status",false);}
            catch(InvalidPairing e){errors[index]=getString(R.string.main_pairing_revoked);}
            catch(Exception e){errors[index]=getString(R.string.main_no_response);}
            if(left.decrementAndGet()==0)main.post(()->{
                if(id!=generation||isFinishing())return;
                refreshing=false;list.removeAllViews();int online=0;
                for(int k=0;k<n;k++){if(values[k]!=null)online++;ui.add(list,card(snapshot.optJSONObject(k),values[k],errors[k],k),k==0?0:10);}
                headline.setText(getString(R.string.main_online_summary, online,n,java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT,getResources().getConfiguration().getLocales().get(0)).format(new Date())));
            });
        });}
    }
    private void control(JSONObject d,String action,String title){
        boolean power=!"lock".equals(action);
        new AlertDialog.Builder(this).setTitle(getString(R.string.main_action_title, title,d.optString("name")))
        .setMessage(power?getString(R.string.main_power_warning):getString(R.string.main_lock_warning))
        .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(title,(x,w)->{
          if(power)new AlertDialog.Builder(this).setTitle(getString(R.string.main_confirm_again)).setMessage(getString(R.string.main_confirm_action, title,d.optString("name"),d.optString("address"))).setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.main_confirm),(q,z)->executeAction(d,action)).show();
          else executeAction(d,action);
        }).show();
    }
    private void executeAction(JSONObject d,String action){pool.execute(()->{String msg;try{msg=request(d,"/v1/"+action,true).optBoolean("accepted")?getString(R.string.main_command_accepted):getString(R.string.main_command_rejected);}catch(InvalidPairing e){msg=getString(R.string.main_pairing_revoked_help);}catch(Exception e){msg=getString(R.string.main_command_unknown);}final String result=msg;main.post(()->Toast.makeText(this,result,Toast.LENGTH_LONG).show());});}
    private static final class InvalidPairing extends IOException {}
    private static JSONObject request(JSONObject d,String path,boolean post)throws Exception{
        validate(d);byte[] expected=new byte[32];String pin=d.getString("pin");for(int i=0;i<32;i++)expected[i]=(byte)Integer.parseInt(pin.substring(i*2,i*2+2),16);
        X509TrustManager tm=new X509TrustManager(){public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{throw new CertificateException();}public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}public void checkServerTrusted(X509Certificate[] chain,String auth)throws CertificateException{try{if(chain==null||chain.length!=1)throw new CertificateException();chain[0].checkValidity();if(!MessageDigest.isEqual(expected,MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded())))throw new CertificateException("Certificate changed");}catch(GeneralSecurityException e){throw new CertificateException(e);}}};
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(null,new TrustManager[]{tm},new SecureRandom());
        HttpsURLConnection c=(HttpsURLConnection)new URL("https",d.getString("address"),d.getInt("port"),path).openConnection();c.setSSLSocketFactory(tls.getSocketFactory());c.setConnectTimeout(4000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);c.setRequestProperty("Authorization","Bearer "+d.getString("token"));c.setRequestProperty("Accept","application/json");c.setRequestMethod(post?"POST":"GET");try{int status=c.getResponseCode();if(status==401)throw new InvalidPairing();if(status!=200)throw new IOException();ByteArrayOutputStream b=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(b.size()+n>65536)throw new IOException();b.write(buf,0,n);}}JSONObject res=new JSONObject(b.toString("UTF-8"));if(!post&&(!res.has("cpu_percent")||!res.has("ram_total")||!res.has("disk_total")||!res.has("utc")))throw new IOException();return res;}finally{c.disconnect();}
    }
}
