package com.pocketcommander.mobile;

import com.hierynomus.smbj.*;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;

/** Direct authenticated read of exactly one known share, with no enumeration or credential fallback. */
final class SmbFavoriteReader {
    static final class Result {
        final boolean authenticated;
        final SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> directory;
        Result(boolean authenticated,SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> directory){this.authenticated=authenticated;this.directory=directory;}
    }
    static Result open(SmbConfig config,SmbQuickTarget target,int port,String login,char[] password,String domain){
        if(target.share==null||port<1||port>65535)throw new IllegalArgumentException("Invalid direct favorite");
        boolean authenticated=false;SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> directory=null;
        try(SMBClient client=new SMBClient(config);Connection conn=client.connect(target.host,port);Session session=conn.authenticate(new AuthenticationContext(login,password,domain))){
            authenticated=!session.getSessionContext().isGuest()&&!session.getSessionContext().isAnonymous();
            if(authenticated)try(DiskShare disk=(DiskShare)session.connectShare(target.share)){directory=SmbDirectoryReader.list(disk,"");}
        }catch(Exception ignored){}
        return new Result(authenticated,directory);
    }
}
