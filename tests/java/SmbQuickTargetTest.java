package com.pocketcommander.mobile;
import java.util.*;

final class SmbQuickTargetTest {
    static int n;
    static void ok(boolean value){if(!value)throw new AssertionError("check "+n);n++;}
    static void invalid(Runnable r){try{r.run();throw new AssertionError("expected invalid");}catch(IllegalArgumentException expected){n++;}}
    public static void main(String[] args){
        SmbVaultCodec.Profile one=SmbVaultCodec.create("192.168.0.201","DOMAIN","alice");
        SmbVaultCodec.Profile two=SmbVaultCodec.create("192.168.0.201","","bob");
        SmbVaultCodec.Profile other=SmbVaultCodec.create("192.168.0.202","","alice");
        SmbQuickTarget computer=new SmbQuickTarget("192.168.0.201",null);
        SmbQuickTarget share=new SmbQuickTarget("192.168.0.201","DATA");
        ok(computer.accepts(one));ok(computer.accepts(two));ok(!computer.accepts(other));ok(!computer.accepts(null));
        ok(computer.matches("192.168.0.201",null));ok(!computer.matches("192.168.0.202",null));ok(!computer.matches("192.168.0.201","DATA"));
        ok(share.matches("192.168.0.201","DATA"));ok(!share.matches("192.168.0.201","data"));ok(!share.matches("192.168.0.201","OTHER"));ok(!share.matches("192.168.0.202","DATA"));ok(!share.matches("192.168.0.201",null));
        ok(computer.title().equals("//192.168.0.201"));ok(share.title().equals("//192.168.0.201/DATA"));
        ok(SmbQuickTarget.account(one).equals("DOMAIN\\alice"));ok(SmbQuickTarget.account(two).equals("bob"));
        List<SmbVaultCodec.Profile> found=share.matching(Arrays.asList(one,two,one,other,null));ok(found.size()==2);ok(found.get(0)==one&&found.get(1)==two);
        try{found.clear();throw new AssertionError();}catch(UnsupportedOperationException expected){n++;}
        ok(share.matching(Collections.singletonList(other)).isEmpty());
        ok(new SmbQuickTarget("127.0.0.1","DATA").matching(Arrays.asList(one,two)).isEmpty());
        for(String bad:new String[]{"8.8.8.8","192.168.00.201","host.local","192.168.0.201:445","",null})invalid(()->new SmbQuickTarget(bad,null));
        for(String bad:new String[]{"IPC$","ipc$","A/B","A\\B"," "," DATA ",".",".."})invalid(()->new SmbQuickTarget("192.168.0.201",bad));
        // Legacy bookmarks and profiles remain distinct, no credential reference stored in Target.
        SmbHistory h=new SmbHistory();SmbHistory.Target t=new SmbHistory.Target(share.host,share.share);h.setFavorite(t,true);h.recordSuccess(t);
        ok(SmbHistory.decode(h.encode()).isFavorite(t));ok(!h.encode().contains(one.id));ok(!h.encode().contains(one.login));
        System.out.println("PASS "+n+" quick SMB target/profile binding checks");
    }
}
