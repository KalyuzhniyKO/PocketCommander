package com.pocketcommander.mobile;

import java.util.*;

/** Immutable logical LAN discovery evidence. No Android or UI dependencies. */
final class NetworkSnapshot {
    enum Transport { WIFI, ETHERNET }
    enum Source { POCKET_AGENT, SMB_DNS_SD, WINDOWS_DISCOVERY, NETBIOS }
    static final class Route {
        final String gateway, iface;
        final boolean defaultIpv4, unicast;
        Route(String gateway,String iface,boolean defaultIpv4,boolean unicast){
            this.gateway=gateway;this.iface=iface;this.defaultIpv4=defaultIpv4;this.unicast=unicast;
        }
    }
    static final class LocalLink {
        final String ip,iface,subnet;
        final int prefix;
        final Transport transport;
        final List<String> gateways;
        LocalLink(String ip,int prefix,String iface,Transport transport,Collection<Route> routes){
            long number=ipv4(ip);if(!usable(number)||prefix<1||prefix>30||transport==null)throw new IllegalArgumentException("Invalid local IPv4");
            this.ip=ip;this.prefix=prefix;this.iface=iface==null?"":iface;this.transport=transport;
            subnet=formatIp(number&mask(prefix))+"/"+prefix;
            LinkedHashSet<String> verified=new LinkedHashSet<>();
            if(routes!=null)for(Route route:routes){
                if(route==null||!route.defaultIpv4||!route.unicast)continue;
                if(!this.iface.isEmpty()&&route.iface!=null&&!route.iface.isEmpty()&&!this.iface.equals(route.iface))continue;
                long gateway=ipv4(route.gateway);
                if(usable(gateway)&&gateway!=number)verified.add(route.gateway);
            }
            gateways=Collections.unmodifiableList(new ArrayList<>(verified));
        }
        boolean onLink(String other){long address=ipv4(other);return usable(address)&&(ipv4(ip)&mask(prefix))==(address&mask(prefix));}
    }
    static final class Device {
        final String ip,name,host;
        final Source nameSource;
        final Set<Source> sources;
        final int agentPort;
        Device(String ip,String name,String host,Source nameSource,Collection<Source> evidence,int agentPort){
            if(!usable(ipv4(ip)))throw new IllegalArgumentException("Invalid device IPv4");
            this.ip=ip;this.name=clean(name);this.host=clean(host);
            EnumSet<Source> set=EnumSet.noneOf(Source.class);
            if(evidence!=null)for(Source source:evidence)if(source!=null)set.add(source);
            if(agentPort<1024||agentPort>65535)set.remove(Source.POCKET_AGENT);
            this.agentPort=set.contains(Source.POCKET_AGENT)?agentPort:0;
            sources=Collections.unmodifiableSet(set);
            this.nameSource=this.name.isEmpty()||!set.contains(nameSource)?null:nameSource;
        }
        boolean canPair(){return sources.contains(Source.POCKET_AGENT)&&agentPort>=1024&&agentPort<=65535;}
        boolean canBrowse(){return sources.contains(Source.SMB_DNS_SD)||sources.contains(Source.WINDOWS_DISCOVERY)||canPair();}
    }
    final LocalLink link;
    final long capturedAtMillis;
    final List<Device> devices;
    NetworkSnapshot(LocalLink link,long capturedAtMillis,Collection<Device> observations){
        this.link=link;this.capturedAtMillis=capturedAtMillis;
        Map<String,Device> byIp=new LinkedHashMap<>();
        if(link!=null&&observations!=null)for(Device d:observations){
            if(d==null||d.ip.equals(link.ip)||!link.onLink(d.ip))continue;
            Device previous=byIp.get(d.ip);
            if(previous!=null)d=merge(previous,d);
            byIp.put(d.ip,d);
        }
        ArrayList<Device> sorted=new ArrayList<>();for(Device d:byIp.values())if(d.canBrowse())sorted.add(d);
        sorted.sort(Comparator.comparing((Device d)->d.name.isEmpty()?d.ip:d.name.toLowerCase(Locale.ROOT)).thenComparing(d->d.ip));
        devices=Collections.unmodifiableList(sorted);
    }
    Device find(String ip){for(Device d:devices)if(d.ip.equals(ip))return d;return null;}
    List<Device> nonGatewayDevices(){
        List<Device> list=new ArrayList<>();if(link!=null)for(Device d:devices)if(!link.gateways.contains(d.ip))list.add(d);
        return Collections.unmodifiableList(list);
    }
    private static Device merge(Device old,Device newer){
        EnumSet<Source> evidence=EnumSet.noneOf(Source.class);evidence.addAll(old.sources);evidence.addAll(newer.sources);
        Device named=(newer.name.isEmpty()||(!old.name.isEmpty()&&old.nameSource==Source.POCKET_AGENT&&newer.nameSource!=Source.POCKET_AGENT))?old:newer;
        String host=newer.host.isEmpty()?old.host:newer.host;
        int port=newer.canPair()?newer.agentPort:old.agentPort;
        return new Device(old.ip,named.name,host,named.nameSource,evidence,port);
    }
    private static String clean(String value){
        if(value==null)return "";String cleaned=value.replaceAll("[\\p{Cntrl}]","").trim();
        return cleaned.substring(0,Math.min(80,cleaned.length()));
    }
    static long ipv4(String s){
        if(s==null||!s.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return -1;
        long value=0;for(String piece:s.split("\\.")){
            int n=Integer.parseInt(piece);if(n>255||!Integer.toString(n).equals(piece))return -1;
            value=(value<<8)|n;
        }return value;
    }
    private static boolean usable(long n){return n>0&&n<0xe0000000L&&((n>>>24)&255)!=127&&((n>>>24)&255)!=0;}
    private static long mask(int prefix){return (0xffffffffL<<(32-prefix))&0xffffffffL;}
    private static String formatIp(long n){return ((n>>>24)&255)+"."+((n>>>16)&255)+"."+((n>>>8)&255)+"."+(n&255);}
}
