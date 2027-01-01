package com.pocketcommander.mobile;

import java.io.*;
import java.util.concurrent.TimeUnit;

/** A remote SMB server controls both file metadata and stream contents. Enforce local limits. */
final class DownloadPolicy {
    static final long MAX_BYTES=2L*1024*1024*1024,RESERVE_BYTES=64L*1024*1024;
    private DownloadPolicy(){}
    static boolean allowed(long expected,long free){return expected>=0&&expected<=MAX_BYTES&&free>=RESERVE_BYTES&&expected<=free-RESERVE_BYTES;}
    static boolean safeName(String name){return SmbHistory.validShare(name)&&name.equals(name.trim())&&name.codePoints().noneMatch(c->Character.getType(c)==Character.FORMAT);}
    static File localTarget(File folder,String name)throws IOException{
        if(!safeName(name))throw new IOException("invalid local filename");File f=new File(folder,name);if(!folder.getCanonicalFile().equals(f.getCanonicalFile().getParentFile())||!name.equals(f.getCanonicalFile().getName()))throw new IOException("invalid local path");return f;
    }
    static long copy(InputStream in,OutputStream out,long expected)throws IOException{
        if(expected<0||expected>MAX_BYTES)throw new IOException("invalid download length");byte[] b=new byte[65536];long total=0,started=System.nanoTime();int zero=0;
        for(;;){if(Thread.currentThread().isInterrupted()||System.nanoTime()-started>TimeUnit.MINUTES.toNanos(30))throw new InterruptedIOException();int n=in.read(b);if(n<0)break;if(n==0){if(++zero>8)throw new IOException("stalled stream");continue;}zero=0;if(n>expected-total)throw new IOException("file exceeds listed size");out.write(b,0,n);total+=n;}
        if(total!=expected)throw new IOException("file changed during download");return total;
    }
}
