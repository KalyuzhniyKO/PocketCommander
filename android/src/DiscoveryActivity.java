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
    static final String EXTRA_MAP="show_network_map";
    static final class Found {String ip,name="",source="",host="";int port;boolean pocket,smb,wsd;Found(String ip){this.ip=ip;}}
    static final class Link {Network network;InetAddress address;int prefix;NetworkSnapshot.LocalLink evidence;}
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService probes=Executors.newFixedThreadPool(4);
    private final Map<String,Found> results=new LinkedHashMap<>();
    private final ArrayDeque<NsdServiceInfo> queue=new ArrayDeque<>();private final Set<String> pending=new HashSet<>();
    private final List<NsdManager.DiscoveryListener> listeners=new ArrayList<>();
    private NsdManager nsd;private WifiManager.MulticastLock multicast;
    private TextView status,resultsHeading;private LinearLayout rows;private NetworkMapView mapView;private Button modeSwitch;private PocketUi uiDesign;private Link link;private long capturedAt;private int generation;private boolean running,resolving,scanned,mapMode;
    @Override public void onCreate(Bundle b){
        PocketTheme.apply(this);super.onCreate(b);
        uiDesign=new PocketUi(this);LinearLayout root=uiDesign.page();
        mapMode=b==null?getIntent().getBooleanExtra(EXTRA_MAP,false):b.getBoolean(EXTRA_MAP,false);
        uiDesign.add(root,uiDesign.button(getString(R.string.discovery_back),PocketUi.Kind.QUIET,this::finish),0);
        uiDesign.add(root,uiDesign.heading(getString(R.string.discovery_title),27),8);
        uiDesign.add(root,uiDesign.text(getString(R.string.discovery_help),14,uiDesign.palette.MUTED,false),6);
        LinearLayout scan=uiDesign.card();
        uiDesign.add(scan,uiDesign.text(getString(R.string.discovery_heading),12,uiDesign.palette.MUTED,true),0);
        status=uiDesign.text(getString(R.string.discovery_preparing),18,uiDesign.palette.FG,true);uiDesign.add(scan,status,8);
        uiDesign.add(scan,uiDesign.button(getString(R.string.discovery_refresh),PocketUi.Kind.PRIMARY,this::startScan),12);
        uiDesign.add(root,scan,18);
        modeSwitch=uiDesign.button("",PocketUi.Kind.SECONDARY,()->{mapMode=!mapMode;renderResults();});
        uiDesign.add(root,modeSwitch,12);
        resultsHeading=uiDesign.heading("",18);uiDesign.add(root,resultsHeading,20);
        rows=uiDesign.column();uiDesign.add(root,rows,10);
        mapView=new NetworkMapView(this,uiDesign);uiDesign.add(root,mapView,10);
        renderResults();
        nsd=(NsdManager)getSystemService(NSD_SERVICE);
    }
    @Override public void onResume(){
        super.onResume();
        if(!scanned||!sameScope(link,localLink()))startScan();
        else if(!running){status.setText(link==null?getString(R.string.discovery_connect_wifi):getString(R.string.discovery_summary,snapshot().devices.size()));renderResults();}
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putBoolean(EXTRA_MAP,mapMode);super.onSaveInstanceState(out);}
    @Override protected void onPause(){stop();super.onPause();}
    @Override protected void onDestroy(){probes.shutdownNow();super.onDestroy();}
    private Link localLink(){
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        if(cm==null)return null;
        LinkedHashSet<Network> networks=new LinkedHashSet<>();
        Network activeNetwork=cm.getActiveNetwork();if(activeNetwork!=null)networks.add(activeNetwork);
        Collections.addAll(networks,cm.getAllNetworks());
        for(Network n:networks){
            NetworkCapabilities c=cm.getNetworkCapabilities(n);
            if(c==null||c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||!(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)))continue;
            LinkProperties lp=cm.getLinkProperties(n);if(lp==null)continue;
            for(LinkAddress a:lp.getLinkAddresses()){
                if(!(a.getAddress() instanceof Inet4Address)||a.getAddress().isLoopbackAddress()||!MainActivity.privateIp(a.getAddress().getHostAddress())||a.getPrefixLength()<1||a.getPrefixLength()>30)continue;
                List<NetworkSnapshot.Route> routes=new ArrayList<>();
                for(RouteInfo route:lp.getRoutes()){
                    InetAddress gate=route.getGateway();
                    boolean defaultIpv4=route.isDefaultRoute()&&route.getDestination().getAddress() instanceof Inet4Address&&gate instanceof Inet4Address;
                    boolean unicast=Build.VERSION.SDK_INT<33||route.getType()==RouteInfo.RTN_UNICAST;
                    routes.add(new NetworkSnapshot.Route(gate==null?null:gate.getHostAddress(),route.getInterface(),defaultIpv4,unicast));
                }
                Link l=new Link();l.network=n;l.address=a.getAddress();l.prefix=a.getPrefixLength();
                NetworkSnapshot.Transport transport=c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?NetworkSnapshot.Transport.WIFI:NetworkSnapshot.Transport.ETHERNET;
                try{l.evidence=new NetworkSnapshot.LocalLink(l.address.getHostAddress(),l.prefix,lp.getInterfaceName(),transport,routes);}
                catch(IllegalArgumentException invalid){continue;}
                return l;
            }
        }
        return null;
    }
    private boolean sameScope(Link first,Link second){
        if(first==null||second==null)return first==second;
        return first.network.equals(second.network)&&first.address.equals(second.address)&&first.prefix==second.prefix
            &&first.evidence.transport==second.evidence.transport&&first.evidence.iface.equals(second.evidence.iface)&&new HashSet<>(first.evidence.gateways).equals(new HashSet<>(second.evidence.gateways));
    }
    private boolean allowed(InetAddress a){return a instanceof Inet4Address&&link!=null&&MainActivity.privateIp(a.getHostAddress())&&LanProtocol.onLink(link.address.getAddress(),a.getAddress(),link.prefix);}
    private void startScan(){stop();results.clear();scanned=true;link=localLink();capturedAt=System.currentTimeMillis();if(link==null){status.setText(getString(R.string.discovery_connect_wifi));renderResults();return;}running=true;final int gen=++generation;status.setText(getString(R.string.discovery_searching));renderResults();try{WifiManager wifi=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);if(wifi!=null){multicast=wifi.createMulticastLock("PocketCommander.discovery");multicast.setReferenceCounted(false);multicast.acquire();}}catch(Exception ignored){}
        discover(POCKET,gen);discover(SMB,gen);final Link target=link;probes.execute(()->wsd(gen,target));
        ui.postDelayed(()->{if(gen==generation){stop();status.setText(snapshot().devices.isEmpty()?getString(R.string.discovery_none):getString(R.string.discovery_summary,snapshot().devices.size()));renderResults();}},12000);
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
    private NetworkSnapshot snapshot(){
        ArrayList<NetworkSnapshot.Device> observations=new ArrayList<>();
        for(Found f:results.values()){
            EnumSet<NetworkSnapshot.Source> evidence=EnumSet.noneOf(NetworkSnapshot.Source.class);
            if(f.pocket)evidence.add(NetworkSnapshot.Source.POCKET_AGENT);
            if(f.smb)evidence.add(NetworkSnapshot.Source.SMB_DNS_SD);
            if(f.wsd)evidence.add(NetworkSnapshot.Source.WINDOWS_DISCOVERY);
            NetworkSnapshot.Source nameSource="Pocket Agent".equals(f.source)?NetworkSnapshot.Source.POCKET_AGENT:
                "DNS-SD / SMB".equals(f.source)?NetworkSnapshot.Source.SMB_DNS_SD:"NetBIOS".equals(f.source)?NetworkSnapshot.Source.NETBIOS:null;
            if(nameSource==NetworkSnapshot.Source.NETBIOS)evidence.add(nameSource);
            try{observations.add(new NetworkSnapshot.Device(f.ip,f.name,f.host,nameSource,evidence,f.port));}catch(IllegalArgumentException invalid){}
        }
        return new NetworkSnapshot(link==null?null:link.evidence,capturedAt,observations);
    }
    private void draw(){
        status.setText((running?getString(R.string.discovery_count,snapshot().devices.size()):getString(R.string.discovery_devices_count,snapshot().devices.size())));
        renderResults();
    }
    private void renderResults(){
        if(mapView==null)return;
        modeSwitch.setText(getString(mapMode?R.string.map_show_list:R.string.map_title));
        resultsHeading.setText(getString(mapMode?R.string.map_title:R.string.discovery_found_heading));
        rows.setVisibility(mapMode?android.view.View.GONE:android.view.View.VISIBLE);
        mapView.setVisibility(mapMode?android.view.View.VISIBLE:android.view.View.GONE);
        if(mapMode){mapView.render(snapshot(),running,this::showNode);return;}
        drawList();
    }
    private void pairDevice(NetworkSnapshot.Device device){
        if(!device.canPair())return;
        if(!sameScope(link,localLink())){startScan();return;}
        Intent data=new Intent().putExtra("pair_address",device.ip).putExtra("pair_port",device.agentPort).putExtra("pair_name",device.name);
        setResult(RESULT_OK,data);finish();
    }
    private void browseDevice(NetworkSnapshot.Device device){
        if(device.canBrowse()&&sameScope(link,localLink()))startActivity(new Intent(this,SmbActivity.class).putExtra("host",device.ip));
        else startScan();
    }
    private void showNode(NetworkSnapshot.Device device){
        if(!sameScope(link,localLink())){startScan();return;}
        String name=device.name.isEmpty()?getString(R.string.discovery_name_missing):device.name;
        String info=device.ip+"\n"+getString(R.string.map_seen)+" · "+NetworkMapView.sources(this,device);
        if(!device.host.isEmpty()&&!device.host.equals(device.name))info+="\n"+getString(R.string.discovery_host,device.host);
        if(device.nameSource!=null)info+="\n"+getString(R.string.discovery_source,NetworkMapView.source(this,device.nameSource));
        AlertDialog.Builder actions=new AlertDialog.Builder(this).setTitle(name).setMessage(info).setNeutralButton(getString(R.string.close),null);
        if(device.canPair())actions.setPositiveButton(getString(R.string.discovery_pair),(d,w)->pairDevice(device));
        if(device.canBrowse())actions.setNegativeButton(getString(R.string.discovery_open_smb),(d,w)->browseDevice(device));
        actions.show();
    }
    private void drawList(){
        rows.removeAllViews();int count=0;
        for(NetworkSnapshot.Device device:snapshot().devices){
            LinearLayout card=uiDesign.card();
            uiDesign.add(card,uiDesign.text(device.name.isEmpty()?getString(R.string.discovery_name_missing):device.name,20,uiDesign.palette.FG,true),0);
            uiDesign.add(card,uiDesign.text(device.ip,13,uiDesign.palette.MUTED,false),5);
            if(!device.sources.isEmpty())uiDesign.addBadge(card,NetworkMapView.sources(this,device),uiDesign.palette.ACCENT,10);
            if(!device.host.isEmpty()&&!device.host.equals(device.name))uiDesign.add(card,uiDesign.text(getString(R.string.discovery_host,device.host),13,uiDesign.palette.MUTED,false),8);
            if(device.nameSource!=null)uiDesign.add(card,uiDesign.text(getString(R.string.discovery_source,NetworkMapView.source(this,device.nameSource)),12,uiDesign.palette.MUTED,false),5);
            ArrayList<android.view.View> controls=new ArrayList<>();
            if(device.canPair())controls.add(uiDesign.button(getString(R.string.discovery_pair),PocketUi.Kind.PRIMARY,()->pairDevice(device)));
            if(device.canBrowse())controls.add(uiDesign.button(getString(R.string.discovery_open_smb),PocketUi.Kind.SECONDARY,()->browseDevice(device)));
            if(!controls.isEmpty())uiDesign.row(card,12,controls.toArray(new android.view.View[0]));
            uiDesign.add(rows,card,count++==0?0:10);
        }
    }
}
