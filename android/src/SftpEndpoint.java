package com.pocketcommander.mobile;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Explicit canonical private IPv4 endpoint. No DNS lookup or discovery. */
final class SftpEndpoint {
    final String host,user;final int port;
    SftpEndpoint(String host,int port,String user){
        if(!SmbHistory.validHost(host)||port<1||port>65535||user==null||user.isEmpty()||user.length()>128||!user.equals(user.trim())||
            user.chars().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)||
            !new String(user.getBytes(StandardCharsets.UTF_8),StandardCharsets.UTF_8).equals(user))
            throw new IllegalArgumentException("Invalid SFTP endpoint");
        this.host=host;this.port=port;this.user=user;
    }
    String keyHost(){return port==22?host:"["+host+"]:"+port;}
    String title(){return user+"@"+host+":"+port;}
    @Override public boolean equals(Object o){if(!(o instanceof SftpEndpoint))return false;SftpEndpoint e=(SftpEndpoint)o;return port==e.port&&host.equals(e.host)&&user.equals(e.user);}
    @Override public int hashCode(){return Objects.hash(host,port,user);}
}
