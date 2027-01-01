package com.pocketcommander.mobile;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/** OpenSSH SHA256 fingerprint of the SSH public-key wire blob, not TLS certificate or password. */
final class SftpHostPin {
    final SftpEndpoint endpoint;final String keyType,fingerprint;private final byte[] digest;
    private SftpHostPin(SftpEndpoint endpoint,String type,byte[] digest){
        this.endpoint=endpoint;keyType=type;this.digest=digest.clone();fingerprint="SHA256:"+Base64.getEncoder().withoutPadding().encodeToString(digest);
    }
    static SftpHostPin observed(SftpEndpoint endpoint,byte[] blob)throws Exception{
        if(blob==null||blob.length<8||blob.length>16384)throw new IllegalArgumentException("Invalid host key");
        ByteBuffer b=ByteBuffer.wrap(blob);int len=b.getInt();if(len<1||len>64||len>b.remaining())throw new IllegalArgumentException("Invalid host key type");
        byte[] name=new byte[len];b.get(name);String type=new String(name,StandardCharsets.US_ASCII);
        if(!type.matches("ssh-ed25519|ssh-rsa|ecdsa-sha2-nistp(256|384|521)"))throw new IllegalArgumentException("Unsupported host key");
        return new SftpHostPin(endpoint,type,MessageDigest.getInstance("SHA-256").digest(blob));
    }
    boolean agrees(String independent){
        if(independent==null)return false;String value=independent.trim();
        if(!value.matches("SHA256:[A-Za-z0-9+/]{43}"))return false;
        try{
            byte[] expected=Base64.getDecoder().decode(value.substring(7));
            return expected.length==32&&Base64.getEncoder().withoutPadding().encodeToString(expected).equals(value.substring(7))&&MessageDigest.isEqual(expected,digest);
        }catch(IllegalArgumentException e){return false;}
    }
    boolean same(SftpHostPin other){
        return other!=null&&endpoint.equals(other.endpoint)&&keyType.equals(other.keyType)&&MessageDigest.isEqual(digest,other.digest);
    }
}
