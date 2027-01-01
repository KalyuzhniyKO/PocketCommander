package com.pocketcommander.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.Key;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Android storage adapter. There is no software-key fallback and no backup/export API. */
final class SmbVault {
    private static final String PREFS="smb_vault_v1", ALIAS="pocketcommander.smb.vault.v1";
    private static final Object LOCK=new Object();
    private final SharedPreferences prefs;
    SmbVault(Context context){prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    static final class Listing {
        final List<SmbVaultCodec.Profile> profiles=new ArrayList<>();
        final List<String> damaged=new ArrayList<>();
    }
    Listing list(){
        synchronized(LOCK){
            Listing l=new Listing();
            for(Map.Entry<String,?> e:prefs.getAll().entrySet()){
                if(!SmbVaultCodec.validId(e.getKey()))continue;
                try{l.profiles.add(SmbVaultCodec.decode(e.getKey(),(String)e.getValue()).profile);}catch(RuntimeException bad){l.damaged.add(e.getKey());}
            }
            l.profiles.sort(Comparator.comparing(SmbVaultCodec.Profile::title));Collections.sort(l.damaged);return l;
        }
    }
    List<SmbVaultCodec.Profile> matching(String host){
        List<SmbVaultCodec.Profile> found=new ArrayList<>();
        for(SmbVaultCodec.Profile p:list().profiles)if(p.host.equals(host))found.add(p);
        return found;
    }
    SmbVaultCodec.Profile duplicate(String host,String domain,String login){
        for(SmbVaultCodec.Profile p:list().profiles)if(p.sameAccount(host,domain,login))return p;return null;
    }
    private SecretKey key(boolean create)throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(store.containsAlias(ALIAS)){
            Key key=store.getKey(ALIAS,null);if(!(key instanceof SecretKey))throw new SecurityException("Vault key unavailable");
            return (SecretKey)key;
        }
        if(!create||!prefs.getAll().isEmpty())throw new SecurityException("Vault key unavailable");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build());return generator.generateKey();
    }
    char[] load(SmbVaultCodec.Profile expected,String host)throws Exception{
        synchronized(LOCK){
            if(!expected.host.equals(host))throw new SecurityException("Host changed");
            SmbVaultCodec.Record record=SmbVaultCodec.decode(expected.id,prefs.getString(expected.id,null));
            return SmbVaultCodec.decrypt(key(false),record,expected,host);
        }
    }
    void save(SmbVaultCodec.Profile newProfile,SmbVaultCodec.Profile replace,char[] password)throws Exception{
        synchronized(LOCK){
            SmbVaultCodec.validateSave(newProfile,replace,list().profiles,prefs.getAll().size());
            if(replace==null&&prefs.contains(newProfile.id))throw new SecurityException("Profile ID already exists");
            String encoded=SmbVaultCodec.encrypt(key(true),newProfile,password).encode();
            if(!prefs.edit().putString(newProfile.id,encoded).commit())throw new IllegalStateException("Vault save failed");
        }
    }
    boolean remove(String id){synchronized(LOCK){return SmbVaultCodec.validId(id)&&prefs.contains(id)&&prefs.edit().remove(id).commit();}}
}
