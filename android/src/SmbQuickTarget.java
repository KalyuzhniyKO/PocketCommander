package com.pocketcommander.mobile;

import java.util.*;

/** Immutable UI action target; no credentials, network calls or persistence. */
final class SmbQuickTarget {
    final String host,share;
    SmbQuickTarget(String host,String share){
        if(!SmbHistory.validHost(host)||share!=null&&(!SmbHistory.validShare(share)||!share.equals(share.trim())||"IPC$".equalsIgnoreCase(share)))
            throw new IllegalArgumentException("Invalid SMB target");
        this.host=host;this.share=share;
    }
    String title(){return "//"+host+(share==null?"":"/"+share);}
    boolean accepts(SmbVaultCodec.Profile profile){return profile!=null&&SmbVaultCodec.validHost(host)&&host.equals(profile.host);}
    boolean matches(String currentHost,String currentShare){return host.equals(currentHost)&&Objects.equals(share,currentShare);}
    List<SmbVaultCodec.Profile> matching(List<SmbVaultCodec.Profile> candidates){
        ArrayList<SmbVaultCodec.Profile> result=new ArrayList<>();HashSet<String> seen=new HashSet<>();
        for(SmbVaultCodec.Profile p:candidates)if(accepts(p)&&seen.add(p.id))result.add(p);
        return Collections.unmodifiableList(result);
    }
    static String account(SmbVaultCodec.Profile profile){return (profile.domain.isEmpty()?"":profile.domain+"\\")+profile.login;}
}
