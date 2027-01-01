package com.pocketcommander.mobile;

import java.io.*;
import java.net.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.jcraft.jsch.SocketFactory;

/** Owns exactly one socket. Cancel closes the outstanding connect/read directly. */
final class SftpCancellation implements SocketFactory {
    static final int TIMEOUT=8000;
    private final SftpEndpoint endpoint;
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private Socket socket;
    SftpCancellation(SftpEndpoint endpoint){this.endpoint=endpoint;}
    boolean cancelled(){return cancelled.get()||Thread.currentThread().isInterrupted();}
    @Override public Socket createSocket(String host,int port)throws IOException{
        if(!endpoint.host.equals(host)||endpoint.port!=port||cancelled())throw new IOException("SFTP cancelled or endpoint changed");
        Socket value=new Socket();
        synchronized(this){if(cancelled()){value.close();throw new IOException("SFTP cancelled");}if(socket!=null){value.close();throw new IOException("Socket already allocated");}socket=value;}
        try{value.connect(new InetSocketAddress(host,port),TIMEOUT);value.setSoTimeout(TIMEOUT);value.setTcpNoDelay(true);if(cancelled())throw new IOException("SFTP cancelled");return value;}
        catch(IOException e){try{value.close();}catch(IOException ignored){}throw e;}
    }
    @Override public InputStream getInputStream(Socket value)throws IOException{return value.getInputStream();}
    @Override public OutputStream getOutputStream(Socket value)throws IOException{return value.getOutputStream();}
    void closeSocket(){Socket value;synchronized(this){value=socket;}if(value!=null)try{value.close();}catch(IOException ignored){}}
    void cancel(){cancelled.set(true);closeSocket();}
}
