package com.pocketcommander.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
    static final int BG=Color.rgb(16,25,34), CARD=Color.rgb(27,42,54), FG=Color.rgb(235,245,249), MUTED=Color.rgb(151,178,191), GREEN=Color.rgb(79,228,194);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool=Executors.newFixedThreadPool(4);
    private JSONArray devices=new JSONArray();
    private LinearLayout root,list;
    private TextView headline;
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
    private GradientDrawable box(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(16));return d;}
    TextView label(String s,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(GREEN);b.setOnClickListener(v->r.run());return b;}
    LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void build(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root=vertical();root.setPadding(dp(18),dp(18),dp(18),dp(24));root.setBackgroundColor(BG);scroll.addView(root);setContentView(scroll);
        root.addView(label("POCKET  /  COMMANDER",13,GREEN,true));root.addView(label("Мои компьютеры",28,FG,true));headline=label("Личные устройства · защищённое соединение",14,MUTED,false);root.addView(headline);
        LinearLayout buttons=new LinearLayout(this);buttons.addView(button("+ ПК",()->pair()),new LinearLayout.LayoutParams(0,-2,1));buttons.addView(button("Обновить",()->refresh()),new LinearLayout.LayoutParams(0,-2,1));buttons.addView(button("Файлы SMB",()->startActivity(new Intent(this,SmbActivity.class))),new LinearLayout.LayoutParams(0,-2,1));root.addView(buttons);LinearLayout second=new LinearLayout(this);second.addView(button("Найти ПК в сети",()->startActivityForResult(new Intent(this,DiscoveryActivity.class),31)),new LinearLayout.LayoutParams(0,-2,1));second.addView(button("Проверить обновление",()->updater.force()),new LinearLayout.LayoutParams(0,-2,1));root.addView(second);TextView updateLine=label("",13,MUTED,false);updater.bindStatus(updateLine);root.addView(updateLine);root.addView(button("Настройки обновлений",()->updater.menu()));
        list=vertical();root.addView(list);renderInitial();
    }
    private void renderInitial(){list.removeAllViews();if(devices.length()==0){LinearLayout card=vertical();card.setBackground(box(CARD));card.setPadding(dp(18),dp(18),dp(18),dp(18));card.addView(label("Пока нет подключений",20,FG,true));card.addView(label("Запусти Pocket Agent на своём ПК и добавь его код. Здесь будут только реальные данные.",15,MUTED,false));card.addView(button("Подключить компьютер",()->pair()));list.addView(card);}else for(int i=0;i<devices.length();i++)try{list.addView(card(devices.getJSONObject(i),null,"Ожидание проверки",i));}catch(Exception ignored){}}
    private void pair(){pair(null,0);}
    private void pair(String expectedIp,int expectedPort){EditText input=new EditText(this);input.setHint("Код из Pocket Agent");input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);input.setSingleLine(true);AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Добавить ПК").setMessage((expectedIp==null?"":"Найден "+expectedIp+":"+expectedPort+". " )+"Скопируй код, созданный командой pair на собственном ПК. Не отправляй код в чаты.").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Добавить",null).create();dialog.setOnShowListener(v->dialog.getButton(-1).setOnClickListener(w->{try{String txt=input.getText().toString().trim();if(txt.length()>4096)throw new Exception();JSONObject d=new JSONObject(new String(Base64.decode(txt,Base64.URL_SAFE),StandardCharsets.UTF_8));validate(d);if(expectedIp!=null&&(!expectedIp.equals(d.getString("address"))||expectedPort!=d.getInt("port")))throw new Exception("address mismatch");
        JSONArray next=new JSONArray();for(int i=0;i<devices.length();i++){JSONObject old=devices.getJSONObject(i);if(!(old.getString("address").equals(d.getString("address"))&&old.getInt("port")==d.getInt("port")))next.put(old);}if(next.length()>=20)throw new Exception();next.put(d);if(save(next)){dialog.dismiss();generation++;refreshing=false;renderInitial();refresh();}}catch(Exception e){input.setError("Некорректный код подключения");}}));dialog.show();}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==31&&result==RESULT_OK&&data!=null){String ip=data.getStringExtra("pair_address");int port=data.getIntExtra("pair_port",0);if(ip!=null&&privateIp(ip)&&port>=1024&&port<=65535)pair(ip,port);}}
    private void remove(int index){new AlertDialog.Builder(this).setTitle("Удалить подключение?").setMessage("На компьютере ничего не будет удалено.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{JSONArray next=new JSONArray();for(int i=0;i<devices.length();i++)if(i!=index)next.put(devices.optJSONObject(i));if(save(next)){generation++;refreshing=false;renderInitial();refresh();}}).show();}
    private LinearLayout card(JSONObject d,JSONObject m,String error,int index){LinearLayout l=vertical();l.setPadding(dp(16),dp(14),dp(16),dp(12));l.setBackground(box(CARD));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(10),0,0);l.setLayoutParams(lp);
        l.addView(label(d.optString("name"),22,FG,true));l.addView(label(d.optString("address")+":"+d.optInt("port")+"  ·  "+(m==null?error:"● В сети · "+m.optString("os")),14,m==null?MUTED:GREEN,false));
        if(m!=null){l.addView(label("CPU  "+Math.round(m.optDouble("cpu_percent",0))+" %",17,FG,true));bar(l,m.optDouble("cpu_percent"));metric(l,"RAM",m.optLong("ram_used"),m.optLong("ram_total"));metric(l,"Диск",m.optLong("disk_used"),m.optLong("disk_total"));long uptime=m.optLong("uptime_s");l.addView(label("Аптайм "+uptime/86400+" д. "+uptime%86400/3600+" ч. · "+m.optInt("cpu_count")+" лог. CPU",14,MUTED,false));if(!m.isNull("battery_percent"))l.addView(label("Батарея "+Math.round(m.optDouble("battery_percent"))+"%"+(m.optBoolean("battery_plugged")?" · питание":""),14,MUTED,false));JSONArray actions=m.optJSONArray("actions");if(actions!=null){ for(int a=0;a<actions.length();a++){String action=actions.optString(a);if("lock".equals(action))l.addView(button("Заблокировать экран",()->control(d,"lock","Заблокировать экран")));if("poweroff".equals(action))l.addView(button("Выключить ПК",()->control(d,"poweroff","Выключить")));if("restart".equals(action))l.addView(button("Перезагрузить ПК",()->control(d,"restart","Перезагрузить")));}}}
        l.addView(button("Убрать ПК",()->remove(index)));return l;}
    private void metric(LinearLayout l,String name,long used,long total){if(total<=0)return;l.addView(label(String.format(Locale.ROOT,"%s  %.1f / %.1f ГиБ",name,used/1073741824d,total/1073741824d),16,FG,true));bar(l,100d*used/total);}
    private void bar(LinearLayout l,double percentage){ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);p.setMax(100);p.setProgress((int)Math.max(0,Math.min(100,percentage)));l.addView(p,new LinearLayout.LayoutParams(-1,dp(8)));}
    private void refresh(){if(refreshing||devices.length()==0||isFinishing())return;refreshing=true;final long id=++generation;final JSONArray snapshot=devices;final int n=snapshot.length();final JSONObject[] values=new JSONObject[n];final String[] errors=new String[n];final java.util.concurrent.atomic.AtomicInteger left=new java.util.concurrent.atomic.AtomicInteger(n);headline.setText("Проверяю "+n+" устройств…");
        for(int j=0;j<n;j++){final int index=j;pool.execute(()->{try{values[index]=request(snapshot.getJSONObject(index),"/v1/status",false);}catch(Exception e){errors[index]="Нет ответа / проверить доступ";}if(left.decrementAndGet()==0)main.post(()->{if(id!=generation||isFinishing())return;refreshing=false;list.removeAllViews();int online=0;for(int k=0;k<n;k++){if(values[k]!=null)online++;list.addView(card(snapshot.optJSONObject(k),values[k],errors[k],k));}headline.setText("В сети "+online+" из "+n+" · "+java.text.DateFormat.getTimeInstance().format(new Date()));});});}}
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
