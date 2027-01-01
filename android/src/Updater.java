package com.pocketcommander.mobile;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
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
    Updater(Activity a){owner=a;prefs=a.getSharedPreferences("release-check",0);}
    void resume(){active=true;auto();}
    void pause(){active=false;}
    void close(){closed=true;worker.shutdownNow();}
    void auto(){if(active&&prefs.getBoolean("enabled",true)&&System.currentTimeMillis()-prefs.getLong("last_check",0)>6*60*60*1000L)check(false);}
    void menu(){
        if(busy){say("Проверка или скачивание уже выполняется");return;}
        String enabled=prefs.getBoolean("enabled",true)?"Автопроверка: включена":"Автопроверка: выключена";
        new AlertDialog.Builder(owner).setTitle("Обновления Pocket Commander").setMessage("Текущая версия: "+installedVersion()+"\nGitHub: "+ReleasePolicy.REPO+"\nПроверка при запуске и каждые 6 часов, пока приложение открыто.")
            .setItems(new String[]{"Проверить сейчас",enabled,"Установить проверенный APK"},(d,i)->{if(i==0)check(true);if(i==1){prefs.edit().putBoolean("enabled",!prefs.getBoolean("enabled",true)).apply();say(prefs.getBoolean("enabled",true)?"Автопроверка включена":"Автопроверка выключена");}if(i==2)restoreInstall();})
            .setNegativeButton("Закрыть",null).show();
    }
    String installedVersion(){try{return owner.getPackageManager().getPackageInfo(owner.getPackageName(),0).versionName;}catch(Exception e){return "0.0.0";}}
    private HttpsURLConnection open(String url,String accept)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(15000);c.setRequestProperty("User-Agent","PocketCommander/"+installedVersion());c.setRequestProperty("Accept",accept);return c;
    }
    private JSONObject metadata()throws Exception{
        HttpsURLConnection c=open("https://api.github.com/repos/"+ReleasePolicy.REPO+"/releases/latest","application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
        try {if(c.getResponseCode()!=200)throw new IOException("release feed unavailable");try(InputStream in=c.getInputStream()){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(b.size()+n>1048576)throw new IOException("metadata too large");b.write(buf,0,n);}return new JSONObject(b.toString("UTF-8"));}}
        finally{c.disconnect();}
    }
    void check(boolean manual){
        if(busy||closed)return;busy=true;
        // Limit automatic requests even if GitHub is temporarily unavailable. Manual check always allowed.
        prefs.edit().putLong("last_check",System.currentTimeMillis()).apply();
        if(manual)say("Проверяю GitHub…");
        worker.execute(()->{try{ReleasePolicy.Release release=ReleasePolicy.choose(metadata(),installedVersion());owner.runOnUiThread(()->{busy=false;if(closed||!active)return;if(release==null){if(manual)say("Установлена актуальная версия");return;}new AlertDialog.Builder(owner).setTitle("Доступна версия "+release.version).setMessage("Скачать "+String.format(Locale.ROOT,"%.1f МБ",release.size/1048576d)+"? Подпись пакета и SHA-256 будут проверены. Установка потребует подтверждения Android.").setNegativeButton("Позже",null).setPositiveButton("Скачать",(d,w)->download(release)).show();});}
        catch(Exception e){owner.runOnUiThread(()->{busy=false;if(manual&&!closed)say("Не удалось проверить релиз GitHub. Проверь интернет и наличие релиза.");});}});
    }
    private void download(ReleasePolicy.Release release){
        if(busy||closed)return;busy=true;say("Скачиваю и проверяю обновление");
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
                owner.runOnUiThread(()->{busy=false;if(!closed&&active)new AlertDialog.Builder(owner).setTitle("Обновление проверено").setMessage("Версия "+release.version+" готова. Установить через системный установщик Android?").setNegativeButton("Позже",null).setPositiveButton("Установить",(d,w)->restoreInstall()).show();});
            }catch(Exception e){tmp.delete();owner.runOnUiThread(()->{busy=false;if(!closed)say("Обновление отклонено: ошибка скачивания, хэша или подписи.");});}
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
        if(!apk.exists()||sha.length()!=64){say("Сначала скачай новую версию");return;}
        busy=true;worker.execute(()->{try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(apk)){byte[] b=new byte[65536];int n;long count=0;while((n=in.read(b))!=-1){count+=n;if(count>ReleasePolicy.MAX_APK)throw new IOException();d.update(b,0,n);}}
            if(!hex(d.digest()).equals(sha))throw new SecurityException();verifyApk(apk,version);
            owner.runOnUiThread(()->{busy=false;if(closed||!active)return;install();});
        }catch(Exception e){owner.runOnUiThread(()->{busy=false;if(!closed)say("Файл обновления отсутствует, повреждён или уже не новее.");});}});
    }
    private void install(){
        if(!owner.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(owner).setTitle("Разрешение Android").setMessage("Открой настройки и разреши Pocket Commander устанавливать обновления. Затем в меню обновлений выбери «Установить проверенный APK».").setNegativeButton("Отмена",null)
                .setPositiveButton("Настройки",(d,w)->{try{owner.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+owner.getPackageName())));}catch(Exception e){say("Открой настройки установки приложений вручную.");}}).show();return;
        }
        Uri uri=Uri.parse("content://"+UpdateProvider.AUTH+"/update.apk");
        Intent intent=new Intent(Intent.ACTION_VIEW);intent.setDataAndType(uri,"application/vnd.android.package-archive");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.setClipData(ClipData.newRawUri("Pocket Commander update",uri));
        try{owner.startActivity(intent);}catch(Exception e){say("Системный установщик недоступен.");}
    }
    private void say(String text){if(!closed)Toast.makeText(owner,text,Toast.LENGTH_LONG).show();}
}
