package com.pocketcommander.mobile;
import com.hierynomus.smbj.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
final class SmbFavoriteReaderLiveTest {
    static int n;
    static void ok(boolean value){if(!value)throw new AssertionError("check "+n);n++;}
    public static void main(String[] args){
        int port=Integer.parseInt(args[0]);SmbConfig config=SmbConfig.builder().withTimeout(8,TimeUnit.SECONDS).withSoTimeout(8,TimeUnit.SECONDS).withSigningRequired(true).withEncryptData(true).withDfsEnabled(false).build();
        char[] pwd={'f','i','x','t','u','r','e','!'};
        try{
            SmbFavoriteReader.Result data=SmbFavoriteReader.open(config,new SmbQuickTarget("127.0.0.1","DATA"),port,"fixture",pwd,"");
            ok(data.authenticated&&data.directory!=null);ok(data.directory.items.stream().anyMatch(x->x.getFileName().equals("fixture.txt")));
            SmbFavoriteReader.Result denied=SmbFavoriteReader.open(config,new SmbQuickTarget("127.0.0.1","DENIED"),port,"fixture",pwd,"");
            ok(denied.authenticated&&denied.directory==null);
            SmbFavoriteReader.Result missing=SmbFavoriteReader.open(config,new SmbQuickTarget("127.0.0.1","MISSING"),port,"fixture",pwd,"");
            ok(missing.authenticated&&missing.directory==null);
            char[] wrong={'w','r','o','n','g'};
            try{SmbFavoriteReader.Result invalid=SmbFavoriteReader.open(config,new SmbQuickTarget("127.0.0.1","DATA"),port,"fixture",wrong,"");ok(!invalid.authenticated&&invalid.directory==null);}finally{Arrays.fill(wrong,'\0');}
        }finally{Arrays.fill(pwd,'\0');}
        System.out.println("PASS "+n+" real direct-favorite SMB2 checks without enumeration");
    }
}
