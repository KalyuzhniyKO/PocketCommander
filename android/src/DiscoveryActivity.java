package com.pocketcommander.mobile;
import android.app.*;
import android.content.*;
import android.net.*;
import android.net.nsd.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.widget.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class DiscoveryActivity extends LocalizedActivity {
    static final String POCKET="_pocketcommander._tcp.",SMB="_smb._tcp.";
    static final class Found {String ip,name="",source="",host="";int port;boolean pocket,smb,wsd;Found(String ip){this.ip=ip;}}
    static final class Link {Network network;InetAddress address;int prefix;}
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService probes=Executors.newFixedThreadPool(4);
    private final Map<String,Found> results=new LinkedHashMap<>();
    private final ArrayDeque<NsdServiceInfo> queue=new ArrayDeque<>();private final Set<String> pending=new HashSet<>();
    private final List<NsdManager.DiscoveryListener> listeners=new ArrayList<>();
    private NsdManager nsd;private WifiManager.MulticastLock multicast;
    private TextView status;private LinearLayout rows;private PocketUi uiDesign;private Link link;private int generation;private boolean running,resolving,scanned;
    @Override public void onCreate(Bundle b){
        PocketTheme.apply(this);super.onCreate(b);
        uiDesign=new PocketUi(this);LinearLayout root=uiDesign.page();
        uiDesign.add(root,uiDesign.button(getString(R.string.discovery_back),PocketUi.Kind.QUIET,this::finish),0);
        uiDesign.add(root,uiDesign.heading(getString(R.string.discovery_title),27),8);
        uiDesign.add(root,uiDesign.text(getString(R.string.discovery_help),14,uiDesign.palette.MUTED,false),6);
        LinearLayout scan=uiDesign.card();
        uiDesign.add(scan,uiDesign.text(getString(R.string.discovery_heading),12,uiDesign.palette.MUTED,true),0);
        status=uiDesign.text(getString(R.string.discovery_preparing),18,uiDesign.palette.FG,true);uiDesign.add(scan,status,8);
        uiDesign.add(scan,uiDesign.button(getString(R.string.discovery_refresh),PocketUi.Kind.PRIMARY,this::startScan),12);
        uiDesign.add(root,scan,18);
        uiDesign.add(root,uiDesign.heading(getString(R.string.discovery_found_heading),18),20);
        rows=uiDesign.column();uiDesign.add(root,rows,10);
        nsd=(NsdManager)getSystemService(NSD_SERVICE);
    }
    @Override public void onResume(){super.onResume();if(!scanned)startScan();}
    @Override protected void onPause(){stop();super.onPause();}
    @Override protected void onDestroy(){probes.shutdownNow();super.onDestroy();}
    private Link localLink(){ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);for(Network n:cm.getAllNetworks()){NetworkCapabilities c=cm.getNetworkCapabilities(n);if(c==null||c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||!(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)))continue;LinkProperties lp=cm.getLinkProperties(n);if(lp==null)continue;for(LinkAddress a:lp.getLinkAddresses())if(a.getAddress() instanceof Inet4Address&&!a.getAddress().isLoopbackAddress()&&MainActivity.privateIp(a.getAddress().getHostAddress())&&a.getPrefixLength()>=1&&a.getPrefixLength()<=30){Link l=new Link();l.network=n;l.address=a.getAddress();l.prefix=a.getPrefixLength();return l;}}return null;}
    private boolean allowed(InetAddress a){return a instanceof Inet4Address&&link!=null&&MainActivity.privateIp(a.getHostAddress())&&LanProtocol.onLink(link.address.getAddress(),a.getAddress(),link.prefix);}
    private void startScan(){stop();results.clear();rows.removeAllViews();scanned=true;link=localLink();if(link==null){status.setText(getString(R.string.discovery_connect_wifi));return;}running=true;final int gen=++generation;status.setText(getString(R.string.discovery_searching));try{WifiManager wifi=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);if(wifi!=null){multicast=wifi.createMulticastLock("PocketCommander.discovery");multicast.setReferenceCounted(false);multicast.acquire();}}catch(Exception ignored){}
        discover(POCKET,gen);discover(SMB,gen);final Link target=link;probes.execute(()->wsd(gen,target));
        ui.postDelayed(()->{if(gen==generation){stop();status.setText(results.isEmpty()?getString(R.string.discovery_none):getString(R.string.discovery_summary, results.size()));}},12000);
    }
    private void stop(){running=false;generation++;queue.clear();pending.clear();resolving=false;for(NsdManager.DiscoveryListener l:listeners)try{nsd.stopServiceDiscovery(l);}catch(Exception ignored){}listeners.clear();if(multicast!=null){try{if(multicast.isHeld())multicast.release();}catch(Exception ignored){}multicast=null;}}
    private boolean current(int gen){return running&&gen==generation&&!isFinishing();}
    private void discover(String type,int gen){if(nsd==null)return;NsdManager.DiscoveryListener l=new NsdManager.DiscoveryListener(){
        public void onDiscoveryStarted(String t){if(!current(gen))try{nsd.stopServiceDiscovery(this);}catch(Exception ignored){}}
        public void onDiscoveryStopped(String t){}
        public void onStartDiscoveryFailed(String t,int err){}
        public void onStopDiscoveryFailed(String t,int err){}
        public void onServiceLost(NsdServiceInfo info){}
        public void onServiceFound(NsdServiceInfo info){ui.post(()->{if(!current(gen)||pending.size()>=80)return;String id=info.getServiceType()+"|"+info.getServiceName();if(pending.add(id)){queue.add(info);resolve(gen);}});}
    };try{listeners.add(l);nsd.discoverServices(type,NsdManager.PROTOCOL_DNS_SD,l);}catch(Exception ignored){}}
    private void resolve(int gen){if(!current(gen)||resolving||queue.isEmpty())return;resolving=true;NsdServiceInfo item=queue.poll();
        try{nsd.resolveService(item,new NsdManager.ResolveListener(){
            public void onResolveFailed(NsdServiceInfo s,int code){ui.post(()->{if(current(gen)){resolving=false;resolve(gen);}});}
            public void onServiceResolved(NsdServiceInfo s){ui.post(()->{if(!current(gen))return;resolving=false;InetAddress a=s.getHost();if(allowed(a)){String ip=a.getHostAddress();Found f=found(ip);if(f!=null){String t=s.getServiceType();if(t!=null&&t.contains("_pocketcommander._tcp")&&s.getPort()>=1024&&s.getPort()<=65535){f.pocket=true;f.port=s.getPort();f.name=safe(txt(s,"name"));f.host=safe(txt(s,"host"));f.source="Pocket Agent";}else if(t!=null&&t.contains("_smb._tcp")){f.smb=true;if(f.name.isEmpty()||!f.pocket){String n=safe(s.getServiceName());if(!n.isEmpty()){f.name=n;f.source="DNS-SD / SMB";}}}draw();}}resolve(gen);});}
        });}catch(Exception e){resolving=false;resolve(gen);}}
    private String txt(NsdServiceInfo s,String key){byte[] data=s.getAttributes().get(key);return data==null?"":new String(data,StandardCharsets.UTF_8);}
    private String safe(String n){if(n==null)return "";return n.replaceAll("[\\p{Cntrl}]","").trim().substring(0,Math.min(80,n.replaceAll("[\\p{Cntrl}]","").trim().length()));}
    private Found found(String ip){Found f=results.get(ip);if(f!=null)return f;if(results.size()>=80)return null;f=new Found(ip);results.put(ip,f);return f;}
    private void wsd(int gen,Link wifi){
        String id="urn:uuid:"+UUID.randomUUID();byte[] probe=LanProtocol.probe(id).getBytes(StandardCharsets.UTF_8);Set<String> seen=new HashSet<>();
        try(MulticastSocket sock=new MulticastSocket(null)){
            sock.setTimeToLive(1);wifi.network.bindSocket(sock);sock.bind(new InetSocketAddress(wifi.address,0));sock.setSoTimeout(500);
            DatagramPacket request=new DatagramPacket(probe,probe.length,InetAddress.getByName("239.255.255.250"),3702);sock.send(request);
            long end=SystemClock.elapsedRealtime()+4500;
            while(SystemClock.elapsedRealtime()<end&&seen.size()<48&&!Thread.currentThread().isInterrupted()){
                byte[] data=new byte[16384];DatagramPacket packet=new DatagramPacket(data,data.length);try{sock.receive(packet);}catch(SocketTimeoutException e){continue;}
                InetAddress addr=packet.getAddress();if(!(addr instanceof Inet4Address)||!LanProtocol.onLink(wifi.address.getAddress(),addr.getAddress(),wifi.prefix)||!MainActivity.privateIp(addr.getHostAddress())||!LanProtocol.computerResponse(data,packet.getLength(),id)||!seen.add(addr.getHostAddress()))continue;
                String ip=addr.getHostAddress();ui.post(()->{if(current(gen)){Found f=found(ip);if(f!=null){f.wsd=true;draw();}}});
                probes.execute(()->{String name=netbios(wifi,addr);if(name!=null)ui.post(()->{if(current(gen)){Found f=found(ip);if(f!=null&&!f.pocket){f.name=name;f.source="NetBIOS";draw();}}});});
            }
        }catch(Exception ignored){}
    }
    private String netbios(Link wifi,InetAddress addr){int id=new java.security.SecureRandom().nextInt(65536);byte[] q=LanProtocol.nbQuery(id);
        try(DatagramSocket s=new DatagramSocket(null)){wifi.network.bindSocket(s);s.bind(new InetSocketAddress(wifi.address,0));s.connect(addr,137);s.setSoTimeout(650);s.send(new DatagramPacket(q,q.length));byte[] buf=new byte[2048];DatagramPacket r=new DatagramPacket(buf,buf.length);s.receive(r);if(!addr.equals(r.getAddress()))return null;return LanProtocol.nbName(buf,r.getLength(),id);}catch(Exception e){return null;}}
    private void draw(){
        rows.removeAllViews();status.setText((running?getString(R.string.discovery_count, results.size()):getString(R.string.discovery_devices_count, results.size())));
        List<Found> sorted=new ArrayList<>(results.values());sorted.sort(Comparator.comparing(f->f.name.isEmpty()?f.ip:f.name.toLowerCase(Locale.ROOT)));
        int count=0;
        for(Found f:sorted){
            LinearLayout card=uiDesign.card();
            uiDesign.add(card,uiDesign.text(f.name.isEmpty()?getString(R.string.discovery_name_missing):f.name,20,uiDesign.palette.FG,true),0);
            uiDesign.add(card,uiDesign.text(f.ip,13,uiDesign.palette.MUTED,false),5);
            ArrayList<String> methods=new ArrayList<>();
            if(f.pocket)methods.add("Pocket Agent");if(f.smb)methods.add("SMB");if(f.wsd)methods.add(getString(R.string.discovery_wsd));
            if(!methods.isEmpty())uiDesign.addBadge(card,android.text.TextUtils.join(" · ",methods),uiDesign.palette.ACCENT,10);
            if(!f.host.isEmpty()&&!f.host.equals(f.name))uiDesign.add(card,uiDesign.text(getString(R.string.discovery_host, f.host),13,uiDesign.palette.MUTED,false),8);
            if(!f.source.isEmpty())uiDesign.add(card,uiDesign.text(getString(R.string.discovery_source, f.source),12,uiDesign.palette.MUTED,false),5);
            ArrayList<android.view.View> controls=new ArrayList<>();
            if(f.pocket)controls.add(uiDesign.button(getString(R.string.discovery_pair),PocketUi.Kind.PRIMARY,()->{
                Intent data=new Intent().putExtra("pair_address",f.ip).putExtra("pair_port",f.port).putExtra("pair_name",f.name);setResult(RESULT_OK,data);finish();
            }));
            if(f.smb||f.wsd||f.pocket)controls.add(uiDesign.button(getString(R.string.discovery_open_smb),PocketUi.Kind.SECONDARY,()->startActivity(new Intent(this,SmbActivity.class).putExtra("host",f.ip))));
            if(!controls.isEmpty())uiDesign.row(card,12,controls.toArray(new android.view.View[0]));
            uiDesign.add(rows,card,count++==0?0:10);
        }
    }
}
