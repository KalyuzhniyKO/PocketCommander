package com.pocketcommander.mobile;
import java.util.*;
final class NetworkSnapshotTest {
    static int checks;
    static void ok(boolean v){if(!v)throw new AssertionError("check "+checks);checks++;}
    static void reject(Runnable fn){try{fn.run();throw new AssertionError("accepted invalid input");}catch(IllegalArgumentException expected){checks++;}}
    static void immutable(Runnable fn){try{fn.run();throw new AssertionError("mutable");}catch(UnsupportedOperationException expected){checks++;}}
    static NetworkSnapshot.Route route(String gateway,String iface,boolean isDefault,boolean unicast){return new NetworkSnapshot.Route(gateway,iface,isDefault,unicast);}
    static NetworkSnapshot.LocalLink link(Collection<NetworkSnapshot.Route> routes){return new NetworkSnapshot.LocalLink("192.168.10.15",24,"wlan0",NetworkSnapshot.Transport.WIFI,routes);}
    static NetworkSnapshot.Device d(String ip,String name,NetworkSnapshot.Source source,int port){
        return new NetworkSnapshot.Device(ip,name,"",source,Arrays.asList(source),port);
    }
    public static void main(String[] args){
        NetworkSnapshot.LocalLink link=link(Arrays.asList(
            route("192.168.10.1","wlan0",true,true),route("192.168.10.1","wlan0",true,true),
            route("192.168.10.2","wlan1",true,true),route("192.168.10.3","wlan0",false,true),
            route("192.168.10.4","wlan0",true,false),route("fe80::1","wlan0",true,true),
            route("0.0.0.0","wlan0",true,true),route("192.168.10.15","wlan0",true,true),
            route("127.0.0.1","wlan0",true,true),route(null,"wlan0",true,true),
            route("192.168.10.254","wlan0",true,true)));
        ok(link.subnet.equals("192.168.10.0/24"));
        ok(link.gateways.equals(Arrays.asList("192.168.10.1","192.168.10.254")));
        ok(link.onLink("192.168.10.254"));ok(!link.onLink("192.168.11.1"));ok(!link.onLink("192.168.010.4"));
        ok(link(Collections.emptyList()).gateways.isEmpty());ok(link(null).gateways.isEmpty());
        immutable(()->link.gateways.add("192.168.10.2"));
        ok(new NetworkSnapshot.LocalLink("10.2.3.4",16,"eth0",NetworkSnapshot.Transport.ETHERNET,null).subnet.equals("10.2.0.0/16"));
        ok(new NetworkSnapshot.LocalLink("10.0.0.6",30,"eth0",NetworkSnapshot.Transport.ETHERNET,null).subnet.equals("10.0.0.4/30"));
        for(String invalid:new String[]{"192.168.10.256","192.168.10.01","127.0.0.1","0.0.0.0","224.0.0.1","::1","8.8.8","not-ip"})
            reject(()->new NetworkSnapshot.LocalLink(invalid,24,"wlan0",NetworkSnapshot.Transport.WIFI,null));
        for(int prefix:new int[]{0,31,32,-1})reject(()->new NetworkSnapshot.LocalLink("192.168.10.2",prefix,"wlan0",NetworkSnapshot.Transport.WIFI,null));
        reject(()->new NetworkSnapshot.LocalLink("192.168.10.2",24,"wlan0",null,null));

        NetworkSnapshot.Device agent=d("192.168.10.8","Agent",NetworkSnapshot.Source.POCKET_AGENT,8765);
        NetworkSnapshot.Device smb=d("192.168.10.8","SMB name",NetworkSnapshot.Source.SMB_DNS_SD,0);
        NetworkSnapshot.Device gateway=d("192.168.10.1","Gateway service",NetworkSnapshot.Source.SMB_DNS_SD,0);
        NetworkSnapshot.Device external=d("192.168.11.2","Out of scope",NetworkSnapshot.Source.SMB_DNS_SD,0);
        NetworkSnapshot.Device self=d("192.168.10.15","Phone",NetworkSnapshot.Source.SMB_DNS_SD,0);
        NetworkSnapshot.Device noPort=d("192.168.10.9","Invalid agent",NetworkSnapshot.Source.POCKET_AGENT,0);
        NetworkSnapshot.Device wsd=d("192.168.10.10","",NetworkSnapshot.Source.WINDOWS_DISCOVERY,0);
        NetworkSnapshot.Device netbios=d("192.168.10.10","Resolved name",NetworkSnapshot.Source.NETBIOS,0);
        NetworkSnapshot.Device netbiosOnly=d("192.168.10.11","Not independently discovered",NetworkSnapshot.Source.NETBIOS,0);
        NetworkSnapshot snap=new NetworkSnapshot(link,123456,Arrays.asList(agent,smb,gateway,external,self,noPort,wsd,netbios,netbiosOnly));
        ok(snap.capturedAtMillis==123456);ok(snap.devices.size()==3);
        ok(snap.find("192.168.10.8").name.equals("Agent"));
        ok(snap.find("192.168.10.8").sources.contains(NetworkSnapshot.Source.POCKET_AGENT));
        ok(snap.find("192.168.10.8").sources.contains(NetworkSnapshot.Source.SMB_DNS_SD));
        ok(snap.find("192.168.10.8").canPair());ok(snap.find("192.168.10.8").agentPort==8765);
        ok(snap.find("192.168.10.10").name.equals("Resolved name"));ok(snap.find("192.168.10.10").canBrowse());
        ok(!snap.find("192.168.10.10").canPair());ok(snap.find("192.168.10.10").nameSource==NetworkSnapshot.Source.NETBIOS);
        ok(snap.find("192.168.10.1")!=null);ok(snap.nonGatewayDevices().size()==2);
        ok(snap.find("192.168.11.2")==null);ok(snap.find("192.168.10.15")==null);ok(snap.find("192.168.10.9")==null);
        ok(snap.find("192.168.10.11")==null);ok(new NetworkSnapshot(null,1,Arrays.asList(agent)).devices.isEmpty());
        ok(new NetworkSnapshot(link,1,null).devices.isEmpty());
        immutable(()->snap.devices.clear());immutable(()->snap.nonGatewayDevices().clear());immutable(()->agent.sources.clear());
        ok(d("192.168.10.8","\n\t",NetworkSnapshot.Source.SMB_DNS_SD,0).name.isEmpty());
        ok(d("192.168.10.8","Name",NetworkSnapshot.Source.POCKET_AGENT,65536).nameSource==null);
        reject(()->d("999.1.1.1","Invalid",NetworkSnapshot.Source.SMB_DNS_SD,0));
        System.out.println("PASS "+checks+" network topology evidence checks");
    }
}
