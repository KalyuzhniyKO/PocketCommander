package com.pocketcommander.mobile;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import com.jcraft.jsch.HostKeyRepository;

final class SftpConnectionTest {
    static int n;
    static void ok(boolean value){if(!value)throw new AssertionError("check "+n);n++;}
    interface Job{void run()throws Exception;}
    static void reject(Job r)throws Exception{try{r.run();throw new AssertionError("expected invalid");}catch(Exception expected){n++;}}
    static byte[] blob(String type){
        byte[] name=type.getBytes(StandardCharsets.US_ASCII);return ByteBuffer.allocate(4+name.length+32).putInt(name.length).put(name).put(new byte[32]).array();
    }
    public static void main(String[] args)throws Exception{
        SftpEndpoint endpoint=new SftpEndpoint("192.168.0.201",2222,"fixture");
        ok(endpoint.keyHost().equals("[192.168.0.201]:2222"));ok(endpoint.title().equals("fixture@192.168.0.201:2222"));ok(new SftpEndpoint("10.0.0.1",22,"u").keyHost().equals("10.0.0.1"));
        for(String bad:new String[]{"host.local","8.8.8.8","192.168.00.201","192.168.0.201:22",null})reject(()->new SftpEndpoint(bad,22,"fixture"));
        for(String bad:new String[]{""," user","user\n","a\u202e",null})reject(()->new SftpEndpoint("10.0.0.1",22,bad));
        reject(()->new SftpEndpoint("10.0.0.1",0,"u"));reject(()->new SftpEndpoint("10.0.0.1",65536,"u"));
        byte[] key=blob("ssh-ed25519");SftpHostPin pin=SftpHostPin.observed(endpoint,key);
        String expected="SHA256:"+Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(key));
        ok(pin.agrees(expected));ok(pin.agrees(" "+expected+" "));ok(!pin.agrees(expected+"="));ok(!pin.agrees("MD5:"+expected.substring(7)));ok(!pin.agrees(expected.substring(0,expected.length()-1)+"!"));
        ok(pin.same(SftpHostPin.observed(endpoint,key)));ok(!pin.same(SftpHostPin.observed(new SftpEndpoint(endpoint.host,endpoint.port,"different"),key)));ok(!pin.same(SftpHostPin.observed(new SftpEndpoint(endpoint.host,22,endpoint.user),key)));
        byte[] changed=key.clone();changed[changed.length-1]=1;ok(!pin.same(SftpHostPin.observed(endpoint,changed)));ok(!pin.agrees(SftpHostPin.observed(endpoint,changed).fingerprint));
        reject(()->SftpHostPin.observed(endpoint,blob("ssh-dss")));reject(()->SftpHostPin.observed(endpoint,new byte[4]));reject(()->SftpHostPin.observed(endpoint,new byte[17000]));
        SftpCancellation token=new SftpCancellation(endpoint);
        SftpConnection.PinRepository inspection=new SftpConnection.PinRepository(endpoint,null,token);
        ok(inspection.check(endpoint.keyHost(),key)==HostKeyRepository.NOT_INCLUDED);ok(!inspection.matched);ok(inspection.observed.same(pin));
        SftpConnection.PinRepository pinned=new SftpConnection.PinRepository(endpoint,pin,token);
        ok(pinned.check(endpoint.keyHost(),key)==HostKeyRepository.OK&&pinned.matched);
        ok(pinned.check(endpoint.keyHost(),changed)==HostKeyRepository.CHANGED&&!pinned.matched);
        ok(pinned.check(endpoint.host,key)==HostKeyRepository.CHANGED);
        token.cancel();ok(pinned.check(endpoint.keyHost(),key)==HostKeyRepository.CHANGED);
        reject(()->pinned.remove(endpoint.host,"ssh-ed25519"));
        ok(SftpPath.join("/home","київ.txt").equals("/home/київ.txt"));ok(SftpPath.parent("/home/dir").equals("/home"));ok(SftpPath.parent("/home").equals("/"));ok(SftpPath.parent("/").equals("/"));
        ok(SftpPath.literal("/a*?/b\\c.txt").equals("/a\\*\\?/b\\\\c.txt"));
        for(String bad:new String[]{"",".","..","a/b","a\n","a\u202e","\ufffd",null})reject(()->SftpPath.join("/home",bad));
        for(String bad:new String[]{"",null,"relative","/a//b","/a/../b","/a/","/a/./b"})reject(()->SftpPath.checked(bad));
        System.out.println("PASS "+n+" SFTP host pin, exact endpoint, cancellation and path checks");
    }
}
