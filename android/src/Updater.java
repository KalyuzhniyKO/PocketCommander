package com.pocketcommander.mobile;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.widget.TextView;
import android.provider.Settings;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.MessageDigest;
import javax.net.ssl.HttpsURLConnection;

final class Updater {
    private final Activity owner;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final SharedPreferences prefs;
    private boolean busy,closed,active;
    private final UpdateTiming timing=new UpdateTiming();
    private TextView indicator;
    private String offeredVersion="";
    Updater(Activity a){owner=a;prefs=a.getSharedPreferences("release-check",0);}
    void bindStatus(TextView view){indicator=view;status(owner.getString(R.string.update_installed, installedVersion()));}
    void resume(){active=true;if(timing.due(SystemClock.elapsedRealtime(),true,false,busy))check(false);}
    void pause(){active=false;}
    void close(){closed=true;worker.shutdownNow();}
    void auto(){if(active&&timing.due(SystemClock.elapsedRealtime(),false,false,busy))check(false);}
    void menu(){
        if(busy){say(owner.getString(R.string.update_busy));return;}
        new AlertDialog.Builder(owner).setTitle(owner.getString(R.string.update_menu_title, installedVersion()))
            .setItems(new String[]{owner.getString(R.string.update_force),owner.getString(R.string.update_install_verified)},(d,i)->{if(i==0)check(true);else restoreInstall();})
            .setNegativeButton(owner.getString(R.string.close),null).show();
    }
    void force(){check(true);}
    private void status(String message){if(indicator!=null&&!closed)indicator.setText(message);}
    String installedVersion(){try{return owner.getPackageManager().getPackageInfo(owner.getPackageName(),0).versionName;}catch(Exception e){return "0.0.0";}}
    private HttpsURLConnection open(String url,String accept)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(15000);c.setRequestProperty("User-Agent","PocketCommander/"+installedVersion());c.setRequestProperty("Accept",accept);return c;
    }
    private JSONObject metadata()throws Exception{
        HttpsURLConnection c=open("https://api.github.com/repos/"+ReleasePolicy.REPO+"/releases/latest","application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
        try {int code=c.getResponseCode();if(code!=200)throw new IOException("GitHub HTTP "+code);try(InputStream in=c.getInputStream()){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(b.size()+n>1048576)throw new IOException("metadata too large");b.write(buf,0,n);}return new JSONObject(b.toString("UTF-8"));}}
        finally{c.disconnect();}
    }
    void check(boolean manual){
        long now=SystemClock.elapsedRealtime();if(closed||!timing.due(now,true,manual,busy)){if(manual&&busy)say(owner.getString(R.string.update_busy));return;}
        busy=true;timing.mark(now);status(owner.getString(R.string.update_checking, installedVersion()));if(manual)say(owner.getString(R.string.update_checking_toast));
        worker.execute(()->{
            try{ReleasePolicy.Release release=ReleasePolicy.choose(metadata(),installedVersion());
                owner.runOnUiThread(()->{
                    busy=false;if(closed||!active)return;
                    if(release==null){status(owner.getString(R.string.update_current, installedVersion()));if(manual)say(owner.getString(R.string.update_none));return;}
                    status(owner.getString(R.string.update_available, release.version));
                    // Automatic check/download on every cold start and on demand;
                    // never loop or force the OS installer past user consent.
                    if(!manual&&release.version.equals(offeredVersion))return;
                    offeredVersion=release.version;
                    File staged=new File(owner.getFilesDir(),"update.apk");
                    if(staged.exists()&&release.version.equals(prefs.getString("staged_version",""))&&release.sha256.equals(prefs.getString("staged_sha",""))){offerInstall(release.version);return;}
                    download(release);
                });
            }catch(Exception e){final String detail=e instanceof IOException&&e.getMessage()!=null&&e.getMessage().matches("GitHub HTTP [0-9]{3}")?e.getMessage():owner.getString(R.string.update_network_error);owner.runOnUiThread(()->{busy=false;if(closed)return;status(owner.getString(R.string.update_error, detail));if(manual)say(detail);});}
        });
    }
    private void offerInstall(String version){if(closed||!active)return;status(owner.getString(R.string.update_ready, version));new AlertDialog.Builder(owner).setTitle(owner.getString(R.string.update_offer, version)).setMessage(owner.getString(R.string.update_offer_message)).setNegativeButton(owner.getString(R.string.update_later),null).setPositiveButton(owner.getString(R.string.update_install),(d,w)->restoreInstall()).show();}
    private void download(ReleasePolicy.Release release){
        if(busy||closed)return;busy=true;status(owner.getString(R.string.update_downloading, release.version));say(owner.getString(R.string.update_checking_download));
        worker.execute(()->{File tmp=new File(owner.getFilesDir(),"update.part.apk"),dest=new File(owner.getFilesDir(),"update.apk");
            try{
                String url=release.download();HttpsURLConnection c=null;
                try{
                    for(int i=0;i<4;i++){
                        c=open(url,"application/octet-stream");int code=c.getResponseCode();
                        if(code==200)break;
                        if(code!=301&&code!=302&&code!=303&&code!=307&&code!=308)throw new IOException("download failed");
                        String next=c.getHeaderField("Location");c.disconnect();c=null;
                        if(!ReleasePolicy.allowedRedirect(next))throw new IOException("unexpected redirect");url=next;
                    }
                    if(c==null||c.getResponseCode()!=200)throw new IOException("no response");
                    MessageDigest digest=MessageDigest.getInstance("SHA-256");long count=0;
                    try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(tmp,false)){
                        byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();count+=n;if(count>release.size||count>ReleasePolicy.MAX_APK)throw new IOException("too large");digest.update(buf,0,n);out.write(buf,0,n);}
                        out.getFD().sync();
                    }
                    if(count!=release.size||!hex(digest.digest()).equals(release.sha256))throw new IOException("SHA mismatch");
                    verifyApk(tmp,release.version);
                    if(!tmp.renameTo(dest))throw new IOException("cannot stage");
                    prefs.edit().putString("staged_version",release.version).putString("staged_sha",release.sha256).apply();
                }finally{if(c!=null)c.disconnect();}
                owner.runOnUiThread(()->{busy=false;if(!closed&&active)offerInstall(release.version);});
            }catch(Exception e){tmp.delete();owner.runOnUiThread(()->{busy=false;offeredVersion="";if(!closed){status(owner.getString(R.string.update_verify_failed));say(owner.getString(R.string.update_rejected));}});}
        });
    }
    private static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private static long versionCode(PackageInfo info){return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;}
    private static Signature[] signatures(PackageInfo info){
        if(Build.VERSION.SDK_INT>=28)return info.signingInfo==null?null:info.signingInfo.getApkContentsSigners();return info.signatures;
    }
    private void verifyApk(File apk,String expectedVersion)throws Exception{
        PackageManager pm=owner.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags),current=pm.getPackageInfo(owner.getPackageName(),flags);
        if(candidate==null||!owner.getPackageName().equals(candidate.packageName)||!expectedVersion.equals(candidate.versionName)||
           versionCode(candidate)<=versionCode(current)||ReleasePolicy.compare(candidate.versionName,current.versionName)<=0)throw new SecurityException("package or version");
        Signature[] a=signatures(candidate),b=signatures(current);
        if(a==null||b==null||a.length!=1||b.length!=1||!MessageDigest.isEqual(a[0].toByteArray(),b[0].toByteArray()))throw new SecurityException("signer mismatch");
    }
    private void restoreInstall(){
        if(busy||closed)return;File apk=new File(owner.getFilesDir(),"update.apk");String version=prefs.getString("staged_version",""),sha=prefs.getString("staged_sha","");
        if(!apk.exists()||sha.length()!=64){say(owner.getString(R.string.update_download_first));return;}
        busy=true;worker.execute(()->{try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(apk)){byte[] b=new byte[65536];int n;long count=0;while((n=in.read(b))!=-1){count+=n;if(count>ReleasePolicy.MAX_APK)throw new IOException();d.update(b,0,n);}}
            if(!hex(d.digest()).equals(sha))throw new SecurityException();verifyApk(apk,version);
            owner.runOnUiThread(()->{busy=false;if(closed||!active)return;install();});
        }catch(Exception e){owner.runOnUiThread(()->{busy=false;if(!closed)say(owner.getString(R.string.update_file_invalid));});}});
    }
    private void install(){
        if(!owner.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(owner).setTitle(owner.getString(R.string.update_permission)).setMessage(owner.getString(R.string.update_permission_help)).setNegativeButton(owner.getString(R.string.cancel),null)
                .setPositiveButton(owner.getString(R.string.settings),(d,w)->{try{owner.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+owner.getPackageName())));}catch(Exception e){say(owner.getString(R.string.update_permission_manual));}}).show();return;
        }
        Uri uri=Uri.parse("content://"+UpdateProvider.AUTH+"/update.apk");
        Intent intent=new Intent(Intent.ACTION_VIEW);intent.setDataAndType(uri,"application/vnd.android.package-archive");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.setClipData(ClipData.newRawUri(owner.getString(R.string.update_clip),uri));
        try{owner.startActivity(intent);}catch(Exception e){say(owner.getString(R.string.update_installer_unavailable));}
    }
    private void say(String text){if(!closed)Toast.makeText(owner,text,Toast.LENGTH_LONG).show();}
}
