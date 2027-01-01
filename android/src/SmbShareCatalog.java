package com.pocketcommander.mobile;

import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.Share;
import com.hierynomus.smbj.share.PipeShare;
import com.hierynomus.smbj.share.NamedPipe;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.mssmb2.*;
import java.io.IOException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class SmbShareCatalog {
    static List<Srvsvc.ShareEntry> list(Session session)throws IOException {
        try(Share ipc=session.connectShare("IPC$")){
            if(!(ipc instanceof PipeShare))throw new IOException("IPC$ is not a named pipe");
            try(NamedPipe named=((PipeShare)ipc).open("srvsvc",SMB2ImpersonationLevel.Impersonation,
                    EnumSet.of(AccessMask.GENERIC_READ,AccessMask.GENERIC_WRITE),EnumSet.noneOf(FileAttributes.class),
                    EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ,SMB2ShareAccess.FILE_SHARE_WRITE),SMB2CreateDisposition.FILE_OPEN,EnumSet.noneOf(SMB2CreateOptions.class))){
                final long started=System.nanoTime();
                return Srvsvc.enumerate(new Srvsvc.Pipe(){
                    private byte[] transfer(byte[] request)throws IOException{
                        if(Thread.currentThread().isInterrupted()||System.nanoTime()-started>TimeUnit.SECONDS.toNanos(30))throw new IOException("SMB enumeration timeout");
                        byte[] buf=new byte[65536];int n=request==null?named.read(buf):named.transact(request,buf);
                        if(n<=0||n>buf.length)throw new IOException("Empty SMB pipe response");return Arrays.copyOf(buf,n);
                    }
                    public byte[] exchange(byte[] request)throws IOException{return transfer(request);}
                    public byte[] read()throws IOException{return transfer(null);}
                });
            }
        }
    }
}
