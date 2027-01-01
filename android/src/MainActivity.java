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

public class MainActivity extends Activity {
    static final int BG=PocketUi.BG, CARD=PocketUi.CARD, FG=PocketUi.FG, MUTED=PocketUi.MUTED, GREEN=PocketUi.ACCENT;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool=Executors.newFixedThreadPool(4);
    private JSONArray devices=new JSONArray();
    private LinearLayout root,list;
    private TextView headline;
    private PocketUi ui;
    private boolean active,refreshing; private Updater updater;
    private long generation;
    private final Runnable ticker=new Runnable(){public void run(){if(active){refresh();updater.auto();main.postDelayed(this,15000);}}};
    @Override public void onCreate(Bundle saved){super.onCreate(saved);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);load();updater=new Updater(this);build();}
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
    private static SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias("pocket-v1")){KeyGenerator k=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");k.init(new KeyGenParameterSpec.Builder("pocket-v1",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());k.generateKey();}
        return (SecretKey)ks.getKey("pocket-v1",null);
    }
    private void load(){try{String v=getPreferences(0).getString("devices",null);if(v==null)return;byte[] b=Base64.decode(v,Base64.NO_WRAP);if(b.length<29)throw new Exception();Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Arrays.copyOfRange(b,0,12)));devices=new JSONArray(new String(c.doFinal(Arrays.copyOfRange(b,12,b.length)),StandardCharsets.UTF_8));for(int i=0;i<devices.length();i++)validate(devices.getJSONObject(i));}catch(Exception e){devices=new JSONArray();Toast.makeText(this,"Список подключений недоступен. Подключите ПК заново.",Toast.LENGTH_LONG).show();}}
    private boolean save(JSONArray value){try{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());byte[] cipher=c.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));ByteArrayOutputStream b=new ByteArrayOutputStream();b.write(c.getIV());b.write(cipher);if(!getPreferences(0).edit().putString("devices",Base64.encodeToString(b.toByteArray(),Base64.NO_WRAP)).commit())throw new Exception();devices=value;return true;}catch(Exception ex){Toast.makeText(this,"Не удалось безопасно сохранить подключение",Toast.LENGTH_LONG).show();return false;}}
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private void build(){
        ui=new PocketUi(this);root=ui.page();
        ui.add(root,ui.text("POCKET COMMANDER",12,GREEN,true),0);
        ui.add(root,ui.heading("Мои компьютеры",28),8);
        ui.add(root,ui.text("Локальная сеть · защищённое управление",14,MUTED,false),5);

        LinearLayout summary=ui.card();
        ui.add(summary,ui.text("СОСТОЯНИЕ УСТРОЙСТВ",12,MUTED,true),0);
        headline=ui.text("",19,FG,true);ui.add(summary,headline,8);
        ui.row(summary,12,ui.button("+ Добавить ПК",PocketUi.Kind.PRIMARY,this::pair),
            ui.button("Найти в сети",PocketUi.Kind.SECONDARY,()->startActivityForResult(new Intent(this,DiscoveryActivity.class),31)));
        ui.add(root,summary,20);

        ui.row(root,14,ui.button("Обновить статусы",PocketUi.Kind.QUIET,this::refresh),
            ui.button("Файлы SMB",PocketUi.Kind.SECONDARY,()->startActivity(new Intent(this,SmbActivity.class))));
        ui.add(root,ui.heading("Подключённые ПК",18),22);
        list=ui.column();ui.add(root,list,10);renderInitial();

        LinearLayout update=ui.card();
        ui.add(update,ui.heading("Обновления",16),0);
        TextView updateLine=ui.text("",13,MUTED,false);updater.bindStatus(updateLine);
        updateLine.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);ui.add(update,updateLine,8);
        ui.row(update,10,ui.button("Проверить обновление",PocketUi.Kind.SECONDARY,()->updater.force()),
            ui.button("Настройки",PocketUi.Kind.QUIET,()->updater.menu()));
        ui.add(root,update,20);
    }
    private void renderInitial(){
        list.removeAllViews();
        headline.setText(devices.length()==0?"Нет подключённых ПК":"Подключено: "+devices.length()+" · проверка статусов");
        if(devices.length()==0){
            LinearLayout card=ui.card();
            ui.addBadge(card,"ПЕРВОЕ ПОДКЛЮЧЕНИЕ",GREEN,0);
            ui.add(card,ui.text("Добавь свой первый компьютер",20,FG,true),12);
            ui.add(card,ui.text("Запусти Pocket Agent на компьютере. Создай код подключения и добавь ПК вручную или найди его в сети.",14,MUTED,false),8);
            ui.add(card,ui.text("Файлы SMB доступны отдельно, без Pocket Agent.",13,MUTED,false),12);
            ui.add(list,card,0);
        }else for(int i=0;i<devices.length();i++)try{ui.add(list,card(devices.getJSONObject(i),null,"Ожидает проверки",i),i==0?0:10);}catch(Exception ignored){}
    }
    private void pair(){pair(null,0);}
    private void pair(String expectedIp,int expectedPort){EditText input=new EditText(this);input.setHint("Код из Pocket Agent");input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);input.setSingleLine(true);AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Добавить ПК").setMessage((expectedIp==null?"":"Найден "+expectedIp+":"+expectedPort+". " )+"Скопируй код, созданный командой pair на собственном ПК. Не отправляй код в чаты.").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Добавить",null).create();dialog.setOnShowListener(v->dialog.getButton(-1).setOnClickListener(w->{try{String txt=input.getText().toString().trim();if(txt.length()>4096)throw new Exception();JSONObject d=new JSONObject(new String(Base64.decode(txt,Base64.URL_SAFE),StandardCharsets.UTF_8));validate(d);if(expectedIp!=null&&(!expectedIp.equals(d.getString("address"))||expectedPort!=d.getInt("port")))throw new Exception("address mismatch");
        JSONArray next=new JSONArray();for(int i=0;i<devices.length();i++){JSONObject old=devices.getJSONObject(i);if(!(old.getString("address").equals(d.getString("address"))&&old.getInt("port")==d.getInt("port")))next.put(old);}if(next.length()>=20)throw new Exception();next.put(d);if(save(next)){dialog.dismiss();generation++;refreshing=false;renderInitial();refresh();}}catch(Exception e){input.setError("Некорректный код подключения");}}));dialog.show();}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==31&&result==RESULT_OK&&data!=null){String ip=data.getStringExtra("pair_address");int port=data.getIntExtra("pair_port",0);if(ip!=null&&privateIp(ip)&&port>=1024&&port<=65535)pair(ip,port);}}
    private void remove(int index){new AlertDialog.Builder(this).setTitle("Удалить подключение?").setMessage("На компьютере ничего не будет удалено.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{JSONArray next=new JSONArray();for(int i=0;i<devices.length();i++)if(i!=index)next.put(devices.optJSONObject(i));if(save(next)){generation++;refreshing=false;renderInitial();refresh();}}).show();}
    private LinearLayout card(JSONObject d,JSONObject m,String error,int index){
        LinearLayout l=ui.card();
        TextView name=ui.text(d.optString("name"),21,FG,true);ui.add(l,name,0);
        ui.add(l,ui.text(d.optString("address")+":"+d.optInt("port"),13,MUTED,false),5);
        String status=m==null?(error==null?"Ожидает проверки":error):"В сети";
        ui.addBadge(l,status,m==null?PocketUi.WARNING:GREEN,10);
        if(m!=null){
            String os=m.optString("os","");if(!os.isEmpty())ui.add(l,ui.text(os,13,MUTED,false),8);
            double cpu=m.optDouble("cpu_percent",Double.NaN);
            if(Double.isFinite(cpu)&&cpu>=0&&cpu<=100)metric(l,"Процессор",Math.round(cpu)+" %",cpu);
            longMetric(l,"Память",m.optLong("ram_used",-1),m.optLong("ram_total",-1));
            longMetric(l,"Диск",m.optLong("disk_used",-1),m.optLong("disk_total",-1));
            long uptime=m.optLong("uptime_s",-1);int count=m.optInt("cpu_count",0);
            if(uptime>=0||count>0){
                String info=(uptime>=0?"Работает "+uptime/86400+" д. "+uptime%86400/3600+" ч.":"");
                if(count>0)info+=(info.isEmpty()?"":" · ")+count+" лог. CPU";
                ui.add(l,ui.text(info,13,MUTED,false),12);
            }
            double battery=m.optDouble("battery_percent",Double.NaN);
            if(Double.isFinite(battery)&&battery>=0&&battery<=100)ui.add(l,ui.text("Батарея "+Math.round(battery)+" %"+(m.optBoolean("battery_plugged")?" · питание":""),13,MUTED,false),6);
        }else if(!"Ожидает проверки".equals(status)){
            ui.add(l,ui.text("Устройство может быть выключено, вне сети или недоступно по сохранённому адресу.",13,MUTED,false),8);
        }
        Button files=ui.button("Открыть файлы",PocketUi.Kind.SECONDARY,()->startActivity(new Intent(this,SmbActivity.class).putExtra("host",d.optString("address"))));
        files.setContentDescription("Открыть файлы: "+d.optString("name"));
        Button menu=ui.button("Действия",PocketUi.Kind.QUIET,()->deviceMenu(d,m,index));
        menu.setContentDescription("Действия: "+d.optString("name"));ui.row(l,14,files,menu);
        return l;
    }
    private void deviceMenu(JSONObject d,JSONObject m,int index){
        ArrayList<String> labels=new ArrayList<>(), commands=new ArrayList<>();
        JSONArray actions=m==null?null:m.optJSONArray("actions");
        if(actions!=null)for(int i=0;i<actions.length();i++){
            String action=actions.optString(i);
            String title="lock".equals(action)?"Заблокировать экран":"restart".equals(action)?"Перезагрузить ПК":"poweroff".equals(action)?"Выключить ПК":null;
            if(title!=null&&!commands.contains(action)){commands.add(action);labels.add(title);}
        }
        labels.add("Убрать подключение");commands.add("remove");
        new AlertDialog.Builder(this).setTitle(d.optString("name")).setItems(labels.toArray(new String[0]),(dialog,which)->{
            String command=commands.get(which);
            if("remove".equals(command))remove(index);
            else control(d,command,labels.get(which));
        }).setNegativeButton("Закрыть",null).show();
    }
    private void longMetric(LinearLayout l,String name,long used,long total){
        if(total<=0||used<0||used>total)return;
        metric(l,name,String.format(Locale.ROOT,"%.1f / %.1f ГиБ",used/1073741824d,total/1073741824d),100d*used/total);
    }
    private void metric(LinearLayout l,String name,String value,double percentage){
        TextView text=ui.text(name+"  ·  "+value,14,FG,true);ui.add(l,text,12);
        ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        p.setMax(100);p.setProgress((int)Math.max(0,Math.min(100,percentage)));
        p.setProgressTintList(android.content.res.ColorStateList.valueOf(GREEN));
        p.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(PocketUi.BORDER));
        p.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(8));lp.topMargin=dp(6);l.addView(p,lp);
    }
    private void refresh(){
        if(refreshing||isFinishing())return;
        if(devices.length()==0){headline.setText("Нет подключённых ПК");return;}
        refreshing=true;final long id=++generation;final JSONArray snapshot=devices;final int n=snapshot.length();
        final JSONObject[] values=new JSONObject[n];final String[] errors=new String[n];
        final java.util.concurrent.atomic.AtomicInteger left=new java.util.concurrent.atomic.AtomicInteger(n);
        headline.setText("Проверяю "+n+" устройств…");
        for(int j=0;j<n;j++){final int index=j;pool.execute(()->{
            try{values[index]=request(snapshot.getJSONObject(index),"/v1/status",false);}
            catch(Exception e){errors[index]="Нет ответа";}
            if(left.decrementAndGet()==0)main.post(()->{
                if(id!=generation||isFinishing())return;
                refreshing=false;list.removeAllViews();int online=0;
                for(int k=0;k<n;k++){if(values[k]!=null)online++;ui.add(list,card(snapshot.optJSONObject(k),values[k],errors[k],k),k==0?0:10);}
                headline.setText("В сети "+online+" из "+n+" · "+java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new Date()));
            });
        });}
    }
    private void control(JSONObject d,String action,String title){
        boolean power=!"lock".equals(action);
        new AlertDialog.Builder(this).setTitle(title+" — "+d.optString("name")+"?")
        .setMessage(power?"Несохранённая работа может быть потеряна. Проверь, что этот ПК сейчас свободен.":"Приложения продолжат работу; потребуется местная разблокировка.")
        .setNegativeButton("Отмена",null).setPositiveButton(title,(x,w)->{
          if(power)new AlertDialog.Builder(this).setTitle("Подтверди ещё раз").setMessage(title+" именно "+d.optString("name")+" ("+d.optString("address")+")?").setNegativeButton("Отмена",null).setPositiveButton("Подтверждаю",(q,z)->executeAction(d,action)).show();
          else executeAction(d,action);
        }).show();
    }
    private void executeAction(JSONObject d,String action){pool.execute(()->{String msg;try{msg=request(d,"/v1/"+action,true).optBoolean("accepted")?"Команда принята ПК. Фактическое состояние проверяется отдельно.":"Команда не принята";}catch(Exception e){msg="Команда не подтверждена. Не повторяй автоматически; проверь состояние ПК.";}final String result=msg;main.post(()->Toast.makeText(this,result,Toast.LENGTH_LONG).show());});}
    private static JSONObject request(JSONObject d,String path,boolean post)throws Exception{
        validate(d);byte[] expected=new byte[32];String pin=d.getString("pin");for(int i=0;i<32;i++)expected[i]=(byte)Integer.parseInt(pin.substring(i*2,i*2+2),16);
        X509TrustManager tm=new X509TrustManager(){public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{throw new CertificateException();}public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}public void checkServerTrusted(X509Certificate[] chain,String auth)throws CertificateException{try{if(chain==null||chain.length!=1)throw new CertificateException();chain[0].checkValidity();if(!MessageDigest.isEqual(expected,MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded())))throw new CertificateException("Certificate changed");}catch(GeneralSecurityException e){throw new CertificateException(e);}}};
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(null,new TrustManager[]{tm},new SecureRandom());
        HttpsURLConnection c=(HttpsURLConnection)new URL("https",d.getString("address"),d.getInt("port"),path).openConnection();c.setSSLSocketFactory(tls.getSocketFactory());c.setConnectTimeout(4000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);c.setRequestProperty("Authorization","Bearer "+d.getString("token"));c.setRequestProperty("Accept","application/json");c.setRequestMethod(post?"POST":"GET");try{if(c.getResponseCode()!=200)throw new IOException();ByteArrayOutputStream b=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(b.size()+n>65536)throw new IOException();b.write(buf,0,n);}}JSONObject res=new JSONObject(b.toString("UTF-8"));if(!post&&(!res.has("cpu_percent")||!res.has("ram_total")||!res.has("disk_total")||!res.has("utc")))throw new IOException();return res;}finally{c.disconnect();}
    }
}
