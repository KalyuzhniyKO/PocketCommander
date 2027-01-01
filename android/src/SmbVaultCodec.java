package com.pocketcommander.mobile;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Versioned SMB-only records; metadata is authenticated, secrets never serialized in plaintext. */
final class SmbVaultCodec {
    static final int LIMIT=32, MAX_PASSWORD=1024;
    private static final String VERSION="1", PROTOCOL="SMB";
    private static final Base64.Encoder ENCODER=Base64.getEncoder();
    private static final Base64.Decoder DECODER=Base64.getDecoder();
    static final class Profile {
        final String id, host, domain, login;
        Profile(String id,String host,String domain,String login){
            if(!validId(id)||!validHost(host)||!validText(domain,true)||!validText(login,false))
                throw new IllegalArgumentException("Invalid SMB profile");
            this.id=id;this.host=host;this.domain=domain;this.login=login;
        }
        boolean sameAccount(String h,String d,String u){return host.equals(h)&&domain.equalsIgnoreCase(d)&&login.equalsIgnoreCase(u);}
        String title(){return host+"  ·  "+(domain.isEmpty()?"":domain+"\\")+login;}
    }
    static final class Record {
        final Profile profile; final byte[] iv, encrypted;
        Record(Profile profile,byte[] iv,byte[] encrypted){
            if(iv.length!=12||encrypted.length<18||encrypted.length>MAX_PASSWORD*2+16||encrypted.length%2!=0)
                throw new IllegalArgumentException("Invalid encrypted record");
            this.profile=profile;this.iv=iv.clone();this.encrypted=encrypted.clone();
        }
        String encode(){return VERSION+"\t"+PROTOCOL+"\t"+profile.id+"\t"+profile.host+"\t"+enc(profile.domain)+"\t"+enc(profile.login)+"\t"+ENCODER.encodeToString(iv)+"\t"+ENCODER.encodeToString(encrypted);}
    }
    static boolean validId(String id){try{return id!=null&&UUID.fromString(id).toString().equals(id);}catch(IllegalArgumentException e){return false;}}
    static boolean validHost(String host){return SmbHistory.validHost(host)&&!host.startsWith("127.");}
    static boolean validText(String text,boolean empty){return text!=null&&text.length()<=256&&(empty||!text.trim().isEmpty())&&text.equals(text.trim())&&text.chars().noneMatch(Character::isISOControl)&&new String(text.getBytes(StandardCharsets.UTF_8),StandardCharsets.UTF_8).equals(text);}
    static void validateSave(Profile next,Profile replace,java.util.List<Profile> current,int storedCount){
        boolean matched=false;
        for(Profile p:current){
            if(p.sameAccount(next.host,next.domain,next.login)&&(replace==null||!p.id.equals(replace.id)))throw new SecurityException("Duplicate SMB account");
            if(replace!=null&&p.id.equals(replace.id)){
                matched=p.host.equals(replace.host)&&p.login.equals(replace.login)&&p.domain.equals(replace.domain)&&next.id.equals(replace.id);
            }else if(p.id.equals(next.id))throw new SecurityException("Profile ID already exists");
        }
        if(replace!=null&&!matched)throw new SecurityException("Profile changed");
        if(replace==null&&storedCount>=LIMIT)throw new SecurityException("Vault full");
    }
    static Profile create(String h,String d,String u){return new Profile(UUID.randomUUID().toString(),h,d,u);}
    private static String enc(String value){return ENCODER.encodeToString(value.getBytes(StandardCharsets.UTF_8));}
    private static String dec(String value){
        byte[] bytes=DECODER.decode(value);String decoded=new String(bytes,StandardCharsets.UTF_8);
        if(!enc(decoded).equals(value))throw new IllegalArgumentException("Invalid encoded metadata");
        return decoded;
    }
    private static byte[] aad(Profile p){return (VERSION+"\t"+PROTOCOL+"\t"+p.id+"\t"+p.host+"\t"+enc(p.domain)+"\t"+enc(p.login)).getBytes(StandardCharsets.UTF_8);}
    static Record decode(String key,String value){
        if(!validId(key)||value==null||value.length()>12000)throw new IllegalArgumentException("Invalid record");
        String[] parts=value.split("\\t",-1);
        if(parts.length!=8||!VERSION.equals(parts[0])||!PROTOCOL.equals(parts[1])||!key.equals(parts[2]))throw new IllegalArgumentException("Invalid record");
        return new Record(new Profile(key,parts[3],dec(parts[4]),dec(parts[5])),DECODER.decode(parts[6]),DECODER.decode(parts[7]));
    }
    static Record encrypt(SecretKey key,Profile profile,char[] password)throws Exception{
        if(password==null||password.length==0||password.length>MAX_PASSWORD)throw new IllegalArgumentException("Invalid password length");
        byte[] bytes=new byte[password.length*2];
        try{
            ByteBuffer buf=ByteBuffer.wrap(bytes);for(char c:password)buf.putChar(c);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key);cipher.updateAAD(aad(profile));
            return new Record(profile,cipher.getIV(),cipher.doFinal(bytes));
        }finally{Arrays.fill(bytes,(byte)0);}
    }
    static char[] decrypt(SecretKey key,Record record,Profile expected,String target)throws Exception{
        Profile p=record.profile;
        if(!validHost(target)||!target.equals(p.host)||!p.id.equals(expected.id)||!p.host.equals(expected.host)||!p.domain.equals(expected.domain)||!p.login.equals(expected.login))
            throw new SecurityException("SMB profile mismatch");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,record.iv));cipher.updateAAD(aad(p));
        byte[] bytes=cipher.doFinal(record.encrypted);
        try{
            if(bytes.length<2||bytes.length>MAX_PASSWORD*2||bytes.length%2!=0)throw new SecurityException("Invalid secret");
            char[] result=new char[bytes.length/2];ByteBuffer buf=ByteBuffer.wrap(bytes);for(int i=0;i<result.length;i++)result[i]=buf.getChar();return result;
        }finally{Arrays.fill(bytes,(byte)0);}
    }
}
