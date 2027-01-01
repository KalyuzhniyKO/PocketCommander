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

public class SmbActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PocketUi ui;
    private LinearLayout root, form, browser, rows; private TextView state,breadcrumb,details;private ScrollView listScroll;
    private EditText host,domain,user,password;
    private String preferredShare,preferredHost;private boolean choosing;private boolean enumerationFailed;private List<Srvsvc.ShareEntry> availableShares=new ArrayList<>();
    private LinearLayout sharePane, shareRows; private TextView shareSubtitle;
    private ScrollView formScroll; private Button favorite;
    private SmbHistory history; private static final String HISTORY_PREFS="smb_targets_v1", HISTORY_KEY="targets";
    private String address,shareName,login,realm,path="";
    private char[] secret; private boolean busy,connected,ascending=true,closed;
    private List<FileIdBothDirectoryInformation> currentFiles=new ArrayList<>();
    int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String s,int size,int c,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(c);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    Button button(String s,Runnable task){return ui.button(s,PocketUi.Kind.SECONDARY,task);}
    EditText field(String hint,boolean pass){EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setMinHeight(dp(48));e.setTextColor(MainActivity.FG);e.setHintTextColor(MainActivity.MUTED);e.setInputType(InputType.TYPE_CLASS_TEXT|(pass?InputType.TYPE_TEXT_VARIATION_PASSWORD:0));ui.add(form,e,8);return e;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);ui=new PocketUi(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        root=column();root.setBackgroundColor(MainActivity.BG);root.setPadding(dp(16),dp(12),dp(16),dp(12));getWindow().setStatusBarColor(MainActivity.BG);getWindow().setNavigationBarColor(MainActivity.BG);getWindow().getDecorView().setSystemUiVisibility(0);if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bnd=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());v.setPadding(bnd.left+dp(16),bnd.top+dp(12),bnd.right+dp(16),Math.max(bnd.bottom,ime.bottom)+dp(12));return insets;});}setContentView(root);if(Build.VERSION.SDK_INT>=30)root.requestApplyInsets();
        history=SmbHistory.decode(getSharedPreferences(HISTORY_PREFS,MODE_PRIVATE).getString(HISTORY_KEY,""));
        form=column();form.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);form.addView(ui.heading("Сетевые файлы",28));form.addView(text("Подключение к компьютеру по SMB2/3",14,MainActivity.MUTED,false));form.addView(button("★ Избранное и недавние",()->showHistory()));host=field("IP компьютера",false);String ip=getIntent().getStringExtra("host");if(ip!=null&&MainActivity.privateIp(ip))host.setText(ip);domain=field("Домен или имя ПК (необязательно)",false);user=field("Пользователь",false);password=field("Пароль",true);password.setSaveEnabled(false);
        ui.add(form,ui.button("Показать общие папки",PocketUi.Kind.PRIMARY,()->connect()),16);ui.add(form,ui.button("‹ На главный экран",PocketUi.Kind.QUIET,()->finish()),8);formScroll=new ScrollView(this);formScroll.setFillViewport(true);formScroll.addView(form);root.addView(formScroll,new LinearLayout.LayoutParams(-1,0,1));
        sharePane=column();LinearLayout shareBar=new LinearLayout(this);shareBar.addView(button("Обновить",()->enumerate()),new LinearLayout.LayoutParams(0,-2,1));shareBar.addView(button("⋮ Другое",()->shareOptions()),new LinearLayout.LayoutParams(0,-2,1));shareBar.addView(button("Выход",()->disconnect()),new LinearLayout.LayoutParams(0,-2,1));sharePane.addView(shareBar);sharePane.addView(text("Общие папки и диски",24,MainActivity.FG,true));shareSubtitle=text("",14,MainActivity.MUTED,false);sharePane.addView(shareSubtitle);ScrollView shareScroll=new ScrollView(this);shareRows=column();shareScroll.addView(shareRows);sharePane.addView(shareScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(sharePane,new LinearLayout.LayoutParams(-1,0,1));sharePane.setVisibility(View.GONE);
        browser=column();LinearLayout toolbar=new LinearLayout(this);toolbar.addView(button("‹ Вверх",()->up()),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button("Обновить",()->browse(path)),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button("A ↕ Я",()->{ascending=!ascending;render();}),new LinearLayout.LayoutParams(0,-2,1));toolbar.addView(button("Выход",()->disconnect()),new LinearLayout.LayoutParams(0,-2,1));browser.addView(toolbar);
        breadcrumb=text("",20,MainActivity.FG,true);breadcrumb.setPadding(dp(4),dp(6),dp(4),dp(2));breadcrumb.setMaxLines(2);browser.addView(breadcrumb);details=text("",13,MainActivity.MUTED,false);details.setPadding(dp(4),0,0,dp(8));browser.addView(details);favorite=button("★ В избранное",()->toggleCurrentFavorite());browser.addView(favorite);
        listScroll=new ScrollView(this);rows=column();listScroll.addView(rows);browser.addView(listScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));browser.setVisibility(View.GONE);
        state=text("Не подключено",14,MainActivity.GREEN,false);state.setPadding(dp(3),dp(8),dp(3),0);root.addView(state);
    }
    static boolean simple(String s){return SmbHistory.validShare(s);}
    private void saveHistory(){getSharedPreferences(HISTORY_PREFS,MODE_PRIVATE).edit().putString(HISTORY_KEY,history.encode()).apply();}
    private void showHistory(){
        if(busy||connected||choosing)return;
        LinearLayout content=column();content.setPadding(dp(16),dp(8),dp(16),dp(8));
        content.addView(text("Хранятся только IP и имя общей папки. Логин и пароль вводятся заново.",14,MainActivity.MUTED,false));
        ScrollView scroll=new ScrollView(this);scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Подключения SMB").setView(scroll).setPositiveButton("Закрыть",null).create();
        renderHistory(content,dialog);dialog.show();
    }
    private void renderHistory(LinearLayout content,AlertDialog dialog){
        while(content.getChildCount()>1)content.removeViewAt(1);
        content.addView(text("Избранное",18,MainActivity.FG,true));
        if(history.favorites().isEmpty())content.addView(text("Нет избранных подключений",14,MainActivity.MUTED,false));
        for(SmbHistory.Target t:history.favorites())historyRow(content,dialog,t,true);
        content.addView(text("Недавние",18,MainActivity.FG,true));
        int shown=0;for(SmbHistory.Target t:history.recent())if(!history.isFavorite(t)){historyRow(content,dialog,t,false);shown++;}
        if(shown==0)content.addView(text("Новых подключений пока нет",14,MainActivity.MUTED,false));
    }
    private void historyRow(LinearLayout content,AlertDialog dialog,SmbHistory.Target t,boolean isFavorite){
        LinearLayout card=column();card.setBackground(bg(MainActivity.CARD,9));card.setPadding(dp(8),dp(4),dp(8),dp(4));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);content.addView(card,lp);
        Button open=button(t.title()+"  ›",()->{selectTarget(t);dialog.dismiss();});open.setAllCaps(false);open.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);open.setMinHeight(dp(48));card.addView(open);
        LinearLayout actions=new LinearLayout(this);
        actions.addView(button(isFavorite?"Убрать ★":"Добавить ★",()->{if(!history.setFavorite(t,!isFavorite)){Toast.makeText(this,"В избранном не больше 12 подключений",Toast.LENGTH_SHORT).show();return;}saveHistory();renderHistory(content,dialog);}),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button("Удалить запись",()->{new AlertDialog.Builder(this).setTitle("Удалить сохранённую запись?").setMessage("Только из списка подключений. Файлы на компьютере не изменятся.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{history.remove(t);saveHistory();renderHistory(content,dialog);}).show();}),new LinearLayout.LayoutParams(0,-2,1));card.addView(actions);
    }
    private void selectTarget(SmbHistory.Target t){
        clearSecret();host.setText(t.host);preferredShare=t.share;preferredHost=t.host;domain.setText("");user.setText("");password.setText("");
        state.setText("Выбрано: "+t.share+". Введи логин и пароль.");user.requestFocus();
    }
    private SmbHistory.Target currentTarget(){return new SmbHistory.Target(address,shareName);}
    private void updateFavoriteLabel(){favorite.setText(history.isFavorite(currentTarget())?"★ В избранном · убрать":"☆ В избранное");}
    private void toggleCurrentFavorite(){if(busy||!connected)return;SmbHistory.Target t=currentTarget();if(!history.setFavorite(t,!history.isFavorite(t))){state.setText("В избранном не больше 12 подключений.");return;}saveHistory();updateFavoriteLabel();}

    private void connect(){if(busy)return;String ip=host.getText().toString().trim(),u=user.getText().toString().trim();if(!SmbHistory.validHost(ip)||u.isEmpty()||password.length()==0){state.setText("Укажи частный IPv4, логин и пароль.");return;}if(!ip.equals(preferredHost))preferredShare=null;address=ip;login=u;realm=domain.getText().toString().trim();clearSecret();secret=password.getText().toString().toCharArray();password.setText("");enumerate();}
    private void enumerate(){
        if(busy||secret==null)return;busy=true;state.setText("Получаю список общих папок…");
        final char[] pwd=secret.clone();worker.execute(()->{boolean authenticated=false;List<Srvsvc.ShareEntry> found=null;try(SMBClient client=new SMBClient(config());Connection conn=client.connect(address);Session session=conn.authenticate(new AuthenticationContext(login,pwd,realm))){
            authenticated=true;found=SmbShareCatalog.list(session);
        }catch(Exception e){found=null;}finally{Arrays.fill(pwd,'\0');}
        final boolean loggedIn=authenticated;final List<Srvsvc.ShareEntry> result=found;
        runOnUiThread(()->{if(closed||isFinishing())return;busy=false;if(result!=null){availableShares=new ArrayList<>(result);enumerationFailed=false;showShares();state.setText("Список от сервера получен. Доступ проверится при открытии.");}else if(loggedIn){availableShares.clear();enumerationFailed=true;showShares();state.setText("Сервер не предоставил список общих папок. Проверь права или открой по известному имени через меню.");}else{disconnect();state.setText("Не удалось подключиться. Проверь IP, логин, пароль и SMB2/3.");}});
        });
    }
    private void showShares(){
        connected=false;choosing=true;shareName=null;currentFiles.clear();formScroll.setVisibility(View.GONE);browser.setVisibility(View.GONE);sharePane.setVisibility(View.VISIBLE);
        shareSubtitle.setText(address+" · "+availableShares.size()+" общих папок · доступ проверится при открытии");shareRows.removeAllViews();
        if(availableShares.isEmpty()){shareRows.addView(text(enumerationFailed?"Перечень недоступен. Можно повторить запрос или открыть известную папку через меню «Другое».":"Сервер не вернул общих папок или дисков.",16,MainActivity.MUTED,false));return;}
        List<Srvsvc.ShareEntry> list=Srvsvc.sorted(availableShares,preferredShare);
        boolean hidden=false;for(Srvsvc.ShareEntry entry:list){if(entry.hidden()&&!hidden){hidden=true;shareRows.addView(text("Скрытые и административные",17,MainActivity.MUTED,true));}String title=(entry.name.equalsIgnoreCase(preferredShare)?"★ ":"")+entry.name+"  ›";Button row=button(title,()->openShare(entry.name));row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setMinHeight(dp(52));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(6);shareRows.addView(row,lp);}
    }
    private void shareOptions(){if(busy||!choosing)return;new AlertDialog.Builder(this).setTitle("Общие папки").setItems(new String[]{"Открыть по известному имени"},(d,i)->manualShare()).setNegativeButton("Закрыть",null).show();}
    private void manualShare(){if(busy||!choosing)return;EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Имя существующей общей папки");input.setSaveEnabled(false);if(preferredShare!=null)input.setText(preferredShare);new AlertDialog.Builder(this).setTitle("Открыть по имени").setMessage("Используй только известное имя общей папки. Права доступа не меняются.").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Открыть",(d,w)->{String name=input.getText().toString().trim();if(simple(name)&&!"IPC$".equalsIgnoreCase(name))openShare(name);else state.setText("Некорректное имя общей папки.");}).show();}
    private void openShare(String name){if(busy||!choosing||secret==null||!simple(name)||"IPC$".equalsIgnoreCase(name))return;shareName=name;browse("");}
    private SmbConfig config(){return SmbConfig.builder().withTimeout(8,TimeUnit.SECONDS).withSoTimeout(8,TimeUnit.SECONDS).withSigningRequired(true).withEncryptData(true).withDfsEnabled(false).build();}
    private interface Operation<T>{T execute(DiskShare s)throws Exception;}
    private <T>T session(Operation<T> operation)throws Exception{char[] pwd=secret.clone();try(SMBClient client=new SMBClient(config());Connection conn=client.connect(address);Session session=conn.authenticate(new AuthenticationContext(login,pwd,realm));DiskShare disk=(DiskShare)session.connectShare(shareName)){return operation.execute(disk);}finally{Arrays.fill(pwd,'\0');}}
    private String join(String base,String name){return base.isEmpty()?name:base+"\\"+name;}
    private void up(){if(busy||!connected)return;if(path.isEmpty()){showShares();state.setText("Выбери общую папку.");return;}int i=path.lastIndexOf('\\');browse(i<0?"":path.substring(0,i));}
    private void clearSecret(){if(secret!=null){Arrays.fill(secret,'\0');secret=null;}}
    private void disconnect(){if(busy){state.setText("Дождись окончания операции.");return;}connected=false;choosing=false;clearSecret();availableShares.clear();shareRows.removeAllViews();currentFiles.clear();rows.removeAllViews();formScroll.setVisibility(View.VISIBLE);sharePane.setVisibility(View.GONE);browser.setVisibility(View.GONE);state.setText("Отключено. Пароль не сохранён.");}
    private static boolean dir(FileIdBothDirectoryInformation f){return (f.getFileAttributes()&0x10)!=0;}
    private void browse(String target){if(busy||secret==null)return;busy=true;state.setText("Открываю папку…");worker.execute(()->{try{
        List<FileIdBothDirectoryInformation> files=session(s->s.list(target));ArrayList<FileIdBothDirectoryInformation> filtered=new ArrayList<>();for(FileIdBothDirectoryInformation f:files)if(simple(f.getFileName()))filtered.add(f);
        runOnUiThread(()->{if(closed||isFinishing())return;busy=false;boolean initial=!connected;path=target;connected=true;choosing=false;currentFiles=filtered;if(initial){history.recordSuccess(currentTarget());saveHistory();}updateFavoriteLabel();formScroll.setVisibility(View.GONE);sharePane.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);render();state.setText("Подключено · "+address);listScroll.scrollTo(0,0);});
    }catch(Exception e){runOnUiThread(()->{if(closed)return;busy=false;if(!connected&&!choosing)clearSecret();state.setText("Нет доступа к папке. Проверь права чтения, логин и пароль.");});}});}
    private static String size(long n){if(n<0)return "";if(n<1024)return n+" Б";if(n<1048576)return String.format(Locale.ROOT,"%.1f КБ",n/1024d);if(n<1073741824L)return String.format(Locale.ROOT,"%.1f МБ",n/1048576d);return String.format(Locale.ROOT,"%.1f ГБ",n/1073741824d);}
    private void render(){if(!connected||busy)return;rows.removeAllViews();breadcrumb.setText(shareName+(path.isEmpty()?"":" / "+path.replace('\\','/')));details.setText(address+" · "+currentFiles.size()+" элементов · "+(ascending?"А–Я":"Я–А"));
        List<FileIdBothDirectoryInformation> files=new ArrayList<>(currentFiles);files.sort((a,b)->{if(dir(a)!=dir(b))return dir(a)?-1:1;int c=a.getFileName().compareToIgnoreCase(b.getFileName());return ascending?c:-c;});
        int count=0;for(FileIdBothDirectoryInformation f:files){if(++count>500){rows.addView(text("Показаны первые 500 элементов",14,MainActivity.MUTED,false));break;}String n=f.getFileName();boolean folder=dir(f);LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(9),dp(10),dp(9));row.setBackground(bg(MainActivity.CARD,9));LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.bottomMargin=dp(4);rows.addView(row,l);
            TextView icon=text(folder?"▰":"▤",25,folder?0xffe9b851:MainActivity.GREEN,true);icon.setGravity(Gravity.CENTER);row.addView(icon,new LinearLayout.LayoutParams(dp(44),-2));LinearLayout c=column();TextView name=text(n,16,MainActivity.FG,true);name.setMaxLines(2);c.addView(name);c.addView(text(folder?"Папка":size(f.getEndOfFile()),13,MainActivity.MUTED,false));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));row.addView(text(folder?"›":"↓",24,MainActivity.GREEN,false));row.setMinimumHeight(dp(56));row.setOnClickListener(v->{if(folder)browse(join(path,n));else fileMenu(join(path,n),n,f.getEndOfFile());});
        }if(count==0)rows.addView(text("Папка пуста",17,MainActivity.MUTED,false));}
    private void fileMenu(String remote,String name,long len){if(busy)return;String lower=name.toLowerCase(Locale.ROOT);boolean image=lower.matches(".*\\.(png|jpe?g|webp|gif)$");boolean txt=lower.matches(".*\\.(txt|log|csv|json|xml|md|ini|yaml|yml)$");boolean preview=(image&&len<=10*1024*1024)||(txt&&len<=1024*1024);
        new AlertDialog.Builder(this).setTitle(name).setMessage("Размер: "+size(len)).setPositiveButton("Скачать",(d,w)->download(remote,name)).setNeutralButton(preview?"Просмотр":"Закрыть",(d,w)->{if(preview)preview(remote,name,image);}).setNegativeButton("Отмена",null).show();}
    private <T>T readRemote(String remote,Reader<T> reader)throws Exception{return session(s->{try(com.hierynomus.smbj.share.File file=s.openFile(remote,EnumSet.of(AccessMask.GENERIC_READ),EnumSet.noneOf(FileAttributes.class),SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE));InputStream in=file.getInputStream()){return reader.apply(in);}});}
    private interface Reader<T>{T apply(InputStream in)throws Exception;}
    private void preview(String remote,String name,boolean image){busy=true;state.setText("Читаю файл…");worker.execute(()->{try{
        int limit=image?10*1024*1024:65536;byte[] data=readRemote(remote,in->{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int k;while((k=in.read(b))!=-1){if(out.size()+k>limit){if(image)throw new IOException();out.write(b,0,Math.max(0,limit-out.size()));break;}out.write(b,0,k);}return out.toByteArray();});
        Bitmap bitmap=null;if(image){BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,bounds);if(bounds.outWidth<=0||bounds.outHeight<=0)throw new IOException();BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;while(bounds.outWidth/opts.inSampleSize>1600||bounds.outHeight/opts.inSampleSize>1600)opts.inSampleSize=Math.max(1,opts.inSampleSize)*2;bitmap=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(bitmap==null)throw new IOException();}
        final Bitmap pic=bitmap;runOnUiThread(()->{busy=false;if(closed)return;state.setText("Просмотр");ScrollView sc=new ScrollView(this);if(pic!=null){ImageView v=new ImageView(this);v.setAdjustViewBounds(true);v.setImageBitmap(pic);sc.addView(v);}else{TextView v=text(new String(data,StandardCharsets.UTF_8),14,MainActivity.FG,false);v.setTextIsSelectable(true);v.setPadding(dp(12),dp(8),dp(12),dp(8));sc.addView(v);}new AlertDialog.Builder(this).setTitle(name).setView(sc).setPositiveButton("Закрыть",null).show();});
        }catch(Exception e){runOnUiThread(()->{busy=false;if(!closed)state.setText("Предпросмотр недоступен.");});}});}
    private void download(String remote,String name){if(busy)return;busy=true;state.setText("Скачиваю "+name+"…");worker.execute(()->{Uri uri=null;File target=null;boolean ownTarget=false;try{
        OutputStream output;if(Build.VERSION.SDK_INT>=29){
            ContentValues v=new ContentValues();v.put(MediaStore.Downloads.DISPLAY_NAME,name);v.put(MediaStore.Downloads.MIME_TYPE,"application/octet-stream");v.put(MediaStore.Downloads.RELATIVE_PATH,"Download/PocketCommander/");v.put(MediaStore.Downloads.IS_PENDING,1);uri=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);if(uri==null)throw new IOException();output=getContentResolver().openOutputStream(uri,"w");
        }else{File folder=getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);if(folder==null)throw new IOException();target=new File(folder,name);int i=1;while(target.exists()&&i<1000)target=new File(folder,i+++"-"+name);if(!target.createNewFile())throw new IOException();ownTarget=true;output=new FileOutputStream(target);}
        if(output==null)throw new IOException();long total;try(OutputStream out=output){total=readRemote(remote,in->{byte[] b=new byte[65536];long bytes=0;int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();out.write(b,0,n);bytes+=n;}return bytes;});}
        if(uri!=null){ContentValues complete=new ContentValues();complete.put(MediaStore.Downloads.IS_PENDING,0);getContentResolver().update(uri,complete,null,null);}
        final String location=Build.VERSION.SDK_INT>=29?"Загрузки / PocketCommander":"папка приложения / Downloads";runOnUiThread(()->{busy=false;if(!closed)state.setText("Сохранено "+size(total)+" · "+location);});
    }catch(Exception e){if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}if(ownTarget&&target!=null)target.delete();runOnUiThread(()->{busy=false;if(!closed)state.setText("Скачивание не завершено. Неполный созданный файл убран.");});}});}
    @Override public void onBackPressed(){if(connected&&!busy){up();return;}if(choosing&&!busy){disconnect();return;}if(busy){state.setText("Дождись окончания операции.");return;}super.onBackPressed();}
    @Override protected void onDestroy(){closed=true;worker.shutdownNow();clearSecret();super.onDestroy();}
}
