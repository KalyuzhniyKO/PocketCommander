package com.pocketcommander.mobile;
final class SmbHistoryTest {
    static int count;
    static void ok(boolean value){if(!value)throw new AssertionError("check "+count);count++;}
    static SmbHistory.Target t(String host,String share){return new SmbHistory.Target(host,share);}
    static void invalid(String host,String share){try{t(host,share);throw new AssertionError("accepted invalid target");}catch(IllegalArgumentException expected){count++;}}
    public static void main(String[] args){
        SmbHistory h=new SmbHistory(); SmbHistory.Target a=t("192.168.0.1","Disk-D"),b=t("192.168.0.2","Загальні документи $"),a2=t("192.168.0.1","disk-d");
        ok(h.recent().isEmpty()&&h.favorites().isEmpty());h.recordSuccess(a);h.recordSuccess(b);h.recordSuccess(a2);ok(h.recent().size()==2);ok(h.recent().get(0).same(a));ok(h.recent().get(1).same(b));
        ok(h.setFavorite(a,true));ok(h.setFavorite(a2,true));ok(h.favorites().size()==1);ok(h.isFavorite(a2));
        String encoded=h.encode();SmbHistory restored=SmbHistory.decode(encoded);ok(restored.encode().equals(encoded));ok(restored.recent().get(1).share.equals(b.share));ok(!encoded.contains("password")&&!encoded.contains("domain")&&!encoded.contains("user"));
        restored.remove(a2);ok(restored.favorites().isEmpty());ok(restored.recent().size()==1);ok(restored.recent().get(0).same(b));
        restored.setFavorite(b,true);restored.setFavorite(b,false);ok(!restored.isFavorite(b)&&restored.recent().size()==1);
        for(int i=10;i<30;i++)restored.recordSuccess(t("192.168.0."+i,"share"));ok(restored.recent().size()==SmbHistory.LIMIT);ok(restored.recent().get(0).host.endsWith(".29"));ok(restored.recent().get(11).host.endsWith(".18"));
        for(int i=30;i<42;i++)ok(restored.setFavorite(t("192.168.0."+i,"share"),true));ok(!restored.setFavorite(t("192.168.0.42","share"),true));ok(restored.favorites().size()==12);
        String malformed="unknown\t192.168.0.1\tZGlzaw==\nR\t8.8.8.8\tZGlzaw==\nR\t192.168.0.1\t###\nR\t192.168.0.1\tLi4=\n";
        ok(SmbHistory.decode(malformed).recent().isEmpty());ok(SmbHistory.decode(malformed+encoded).encode().equals(encoded));ok(SmbHistory.decode(null).recent().isEmpty());ok(SmbHistory.decode(encoded+encoded).encode().equals(encoded));
        for(String IP:new String[]{"8.8.8.8","0.0.0.0","224.0.0.1","192.168.1.256","192.168.01.1","192.168.0.1:445","http://192.168.0.1",null})invalid(IP,"disk");
        for(String sh:new String[]{"",".","..","path/sub","path\\sub","name:other","bad\nshare"," leading",null})invalid("192.168.0.1",sh);
        ok(t("10.0.0.1","Share").title().equals("//10.0.0.1/Share"));ok(!t("10.0.0.2","Share").same(t("10.0.0.1","Share")));
        System.out.println("PASS "+count+" SMB history checks");
    }
}
