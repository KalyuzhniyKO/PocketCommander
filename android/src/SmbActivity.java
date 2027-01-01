package com.pocketcommander.mobile;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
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

public class SmbActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout root, rows; private TextView state;
    private EditText host,share,domain,user,password;
    private String address,shareName,login,realm,path="",downloadPath,downloadName;
    private char[] secret; private boolean busy;
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(22,22,22,22);root.setBackgroundColor(MainActivity.BG);scroll.addView(root);setContentView(scroll);root.addView(text("SMB · Общие папки",26,MainActivity.FG));root.addView(text("SMB2/3, обязательная подпись; шифрование при согласовании. Только личные ПК в частной сети. Пароль хранится лишь в памяти сеанса.",14,MainActivity.MUTED));
        host=field("IP компьютера",false);share=field("Имя общей папки",false);domain=field("Домен или имя ПК (необязательно)",false);user=field("Пользователь",false);password=field("Пароль",true);
        root.addView(button("Подключиться",()->connect()));root.addView(button("← На главный экран",()->finish()));state=text("Не подключено",16,MainActivity.GREEN);root.addView(state);rows=new LinearLayout(this);rows.setOrientation(1);root.addView(rows);
    }
    TextView text(String s,int size,int c){TextView t=new TextView(this);t.setText(s);t.setTextColor(c);t.setTextSize(size);return t;}
    EditText field(String hint,boolean pass){EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setInputType(InputType.TYPE_CLASS_TEXT|(pass?InputType.TYPE_TEXT_VARIATION_PASSWORD:0));root.addView(e);return e;}
    Button button(String s,Runnable task){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(MainActivity.GREEN);b.setOnClickListener(v->task.run());return b;}
    boolean simple(String s){return s!=null&&!s.trim().isEmpty()&&s.length()<=255&&!s.equals(".")&&!s.equals("..")&&!s.contains("/")&&!s.contains("\\")&&!s.contains(":")&&s.chars().noneMatch(Character::isISOControl);}
    private void connect(){if(busy)return;String ip=host.getText().toString().trim();String sh=share.getText().toString().trim(),u=user.getText().toString().trim();if(!MainActivity.privateIp(ip)||!simple(sh)||u.isEmpty()||password.length()==0){state.setText("Укажи частный IPv4, имя шары, логин и пароль.");return;}address=ip;shareName=sh;login=u;realm=domain.getText().toString().trim();if(secret!=null)Arrays.fill(secret,'\0');secret=password.getText().toString().toCharArray();password.setText("");browse("");}
    private SmbConfig config(){return SmbConfig.builder().withTimeout(8,TimeUnit.SECONDS).withSoTimeout(8,TimeUnit.SECONDS).withSigningRequired(true).withEncryptData(true).withDfsEnabled(false).build();}
    private interface Operation<T>{T execute(DiskShare s)throws Exception;}
    private <T>T session(Operation<T> operation)throws Exception{char[] pwd=secret.clone();try(SMBClient client=new SMBClient(config());Connection conn=client.connect(address);Session session=conn.authenticate(new AuthenticationContext(login,pwd,realm));DiskShare disk=(DiskShare)session.connectShare(shareName)){return operation.execute(disk);}finally{Arrays.fill(pwd,'\0');}}
    private String join(String base,String name){return base.isEmpty()?name:base+"\\"+name;}
    private void browse(String target){if(busy||secret==null)return;busy=true;state.setText("Читаю "+shareName+" / "+target+"…");rows.removeAllViews();worker.execute(()->{try{List<FileIdBothDirectoryInformation> files=session(s->s.list(target));runOnUiThread(()->{if(isFinishing())return;busy=false;path=target;state.setText("Подключено · "+shareName+" / "+target);if(!target.isEmpty())rows.addView(button("↑ Родительская папка",()->{int i=path.lastIndexOf('\\');browse(i<0?"":path.substring(0,i));}));int count=0;for(FileIdBothDirectoryInformation f:files){String name=f.getFileName();if(!simple(name))continue;if(++count>500){rows.addView(text("Более 500 элементов. Открыта первая часть.",14,MainActivity.MUTED));break;}boolean dir=(f.getFileAttributes()&0x10)!=0;rows.addView(button((dir?"▸  ":"↓  ")+name,()->{if(dir)browse(join(target,name));else pick(join(target,name),name);}));}if(count==0)rows.addView(text("Папка пуста",16,MainActivity.MUTED));});}catch(Exception e){runOnUiThread(()->{busy=false;state.setText("Нет доступа. Проверь адрес, имя общей папки, пароль и поддержку SMB2/3 с подписью.");});}});}
    private void pick(String remote,String name){if(busy)return;downloadPath=remote;downloadName=name;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/octet-stream");i.putExtra(Intent.EXTRA_TITLE,name);startActivityForResult(i,21);}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req!=21||result!=RESULT_OK||data==null||data.getData()==null||downloadPath==null||secret==null||busy)return;Uri uri=data.getData();String remote=downloadPath;busy=true;state.setText("Скачиваю "+downloadName+"…");worker.execute(()->{try{long total=session(s->{try(com.hierynomus.smbj.share.File f=s.openFile(remote,EnumSet.of(AccessMask.GENERIC_READ),EnumSet.noneOf(FileAttributes.class),SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE));InputStream in=f.getInputStream();OutputStream out=getContentResolver().openOutputStream(uri,"w")){if(out==null)throw new IOException();byte[] bytes=new byte[65536];long n=0;int k;while((k=in.read(bytes))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();out.write(bytes,0,k);n+=k;}return n;}});runOnUiThread(()->{busy=false;state.setText("Сохранено: "+total+" байт");});}catch(Exception e){runOnUiThread(()->{busy=false;state.setText("Скачивание не завершено. В выбранном файле могут остаться неполные данные.");});}});}
    @Override protected void onDestroy(){worker.shutdownNow();if(secret!=null)Arrays.fill(secret,'\0');super.onDestroy();}
}
