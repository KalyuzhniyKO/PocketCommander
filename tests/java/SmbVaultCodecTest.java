package com.pocketcommander.mobile;
import java.util.*;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

public final class SmbVaultCodecTest {
    private static int n;
    private static void ok(boolean value){if(!value)throw new AssertionError("check "+n);n++;}
    interface Check{void run()throws Exception;}
    private static void reject(Check c)throws Exception{try{c.run();throw new AssertionError("accepted invalid input "+n);}catch(Exception expected){n++;}}
    public static void main(String[] args)throws Exception{
        KeyGenerator gen=KeyGenerator.getInstance("AES");gen.init(256);SecretKey key=gen.generateKey();
        SmbVaultCodec.Profile p=SmbVaultCodec.create("192.168.0.201","LAB","tester");
        char[] secret={'s','y','n','t','h','-','\u0000','\uD83D','\uDE00','\uFFFF'};
        SmbVaultCodec.Record r=SmbVaultCodec.encrypt(key,p,secret);
        SmbVaultCodec.Record read=SmbVaultCodec.decode(p.id,r.encode());
        ok(Arrays.equals(secret,SmbVaultCodec.decrypt(key,read,p,p.host)));
        ok(!r.encode().contains("synth"));ok(!r.encode().contains(Base64.getEncoder().encodeToString("synth".getBytes("UTF-8"))));
        Set<String> ivs=new HashSet<>();
        for(int i=0;i<128;i++){SmbVaultCodec.Record a=SmbVaultCodec.encrypt(key,p,secret);ok(ivs.add(Base64.getEncoder().encodeToString(a.iv)));ok(Arrays.equals(secret,SmbVaultCodec.decrypt(key,a,p,p.host)));}
        reject(()->SmbVaultCodec.decrypt(gen.generateKey(),read,p,p.host));
        reject(()->SmbVaultCodec.decrypt(key,read,p,"192.168.0.202"));
        reject(()->SmbVaultCodec.decrypt(key,read,p,"192.168.000.201"));
        for(String host:new String[]{"127.0.0.1","192.168.001.2","8.8.8.8","192.168.0.256","host","192.168.0.2:445","10.1.2.3\r",""})reject(()->SmbVaultCodec.create(host,"","u"));
        for(String login:new String[]{""," ","u\n","u\t"," x ","\uD800"})reject(()->SmbVaultCodec.create("10.0.0.1","",login));
        for(String raw:new String[]{"","2"+r.encode().substring(1),r.encode().replace("\tSMB\t","\tSSH\t"),r.encode()+"\textra",r.encode().replace("\t192.168.0.201\t","\t192.168.00.201\t"),r.encode().replace("\tTEFC\t","\t?\t")})reject(()->SmbVaultCodec.decode(p.id,raw));
        reject(()->SmbVaultCodec.decode(UUID.randomUUID().toString(),r.encode()));
        SmbVaultCodec.Profile hostAlter=new SmbVaultCodec.Profile(p.id,"192.168.0.202",p.domain,p.login);
        SmbVaultCodec.Profile domainAlter=new SmbVaultCodec.Profile(p.id,p.host,"OTHER",p.login);
        SmbVaultCodec.Profile loginAlter=new SmbVaultCodec.Profile(p.id,p.host,p.domain,"other");
        SmbVaultCodec.Profile idAlter=SmbVaultCodec.create(p.host,p.domain,p.login);
        for(SmbVaultCodec.Profile altered:Arrays.asList(hostAlter,domainAlter,loginAlter,idAlter)){
            SmbVaultCodec.Record tamper=new SmbVaultCodec.Record(altered,r.iv,r.encrypted);
            reject(()->SmbVaultCodec.decrypt(key,tamper,altered,altered.host));
            reject(()->SmbVaultCodec.decrypt(key,r,altered,altered.host));
        }
        byte[] iv=r.iv.clone();iv[0]^=1;reject(()->SmbVaultCodec.decrypt(key,new SmbVaultCodec.Record(p,iv,r.encrypted),p,p.host));
        for(int i=0;i<r.encrypted.length;i++){byte[] cipher=r.encrypted.clone();cipher[i]^=1;reject(()->SmbVaultCodec.decrypt(key,new SmbVaultCodec.Record(p,r.iv,cipher),p,p.host));}
        reject(()->SmbVaultCodec.encrypt(key,p,new char[0]));reject(()->SmbVaultCodec.encrypt(key,p,new char[1025]));
        List<SmbVaultCodec.Profile> current=Collections.singletonList(p);
        SmbVaultCodec.validateSave(p,p,current,32);n++;
        SmbVaultCodec.validateSave(hostAlter,p,current,32);n++;
        SmbVaultCodec.validateSave(SmbVaultCodec.create("192.168.0.202","LAB","tester"),null,current,1);n++;
        reject(()->SmbVaultCodec.validateSave(SmbVaultCodec.create(p.host,"lab","TESTER"),null,current,1));
        reject(()->SmbVaultCodec.validateSave(idAlter,p,current,1));
        reject(()->SmbVaultCodec.validateSave(hostAlter,p,Collections.emptyList(),0));
        reject(()->SmbVaultCodec.validateSave(hostAlter,p,Collections.singletonList(domainAlter),1));
        reject(()->SmbVaultCodec.validateSave(SmbVaultCodec.create("192.168.0.202","LAB","tester"),null,current,32));
        SmbHistory legacy=new SmbHistory();SmbHistory.Target target=new SmbHistory.Target(p.host,"DATA");legacy.setFavorite(target,true);legacy.recordSuccess(target);
        String old=legacy.encode();ok(SmbHistory.decode(old).isFavorite(target));ok(SmbHistory.decode(old).encode().equals(old));
        System.out.println("PASS "+n+" vault codec, host binding, duplicate and history checks");
    }
}
