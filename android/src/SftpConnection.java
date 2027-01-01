package com.pocketcommander.mobile;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import com.jcraft.jsch.*;

/** SSHv2 SFTP only. Strict ephemeral host-pin repository precedes any password authentication. */
final class SftpConnection implements AutoCloseable {
    enum Kind { CANCELLED, CONNECTION, KEY_MISMATCH, AUTHENTICATION, PATH, READ }
    static final class Failure extends IOException {
        private static final long serialVersionUID=1L;final Kind kind;
        Failure(Kind kind){super(kind.name());this.kind=kind;}
    }
    private static final String KEX="curve25519-sha256,curve25519-sha256@libssh.org,ecdh-sha2-nistp256,ecdh-sha2-nistp384,ecdh-sha2-nistp521,diffie-hellman-group14-sha256,diffie-hellman-group16-sha512";
    private static final String HOST_KEYS="ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,ecdsa-sha2-nistp521,rsa-sha2-512,rsa-sha2-256";
    private static final String CIPHERS="aes128-gcm@openssh.com,aes256-gcm@openssh.com,aes128-ctr,aes256-ctr";
    private static final String MACS="hmac-sha2-256-etm@openssh.com,hmac-sha2-512-etm@openssh.com,hmac-sha2-256,hmac-sha2-512";
    private final Session session;private final ChannelSftp channel;private final SftpCancellation cancellation;
    static final class PinRepository implements HostKeyRepository {
        final SftpEndpoint endpoint;final SftpHostPin expected;final SftpCancellation cancellation;
        SftpHostPin observed;boolean matched;
        PinRepository(SftpEndpoint endpoint,SftpHostPin expected,SftpCancellation cancellation){this.endpoint=endpoint;this.expected=expected;this.cancellation=cancellation;}
        @Override public int check(String host,byte[] key){
            matched=false;
            if(cancellation.cancelled()||!endpoint.keyHost().equals(host))return CHANGED;
            try{observed=SftpHostPin.observed(endpoint,key);}catch(Exception e){return CHANGED;}
            if(expected==null)return NOT_INCLUDED; // inspection always aborts at host check
            matched=expected.same(observed);return matched?OK:CHANGED;
        }
        @Override public void add(HostKey key,UserInfo info){throw new SecurityException("Host-key mutation forbidden");}
        @Override public void remove(String host,String type){throw new SecurityException("Host-key mutation forbidden");}
        @Override public void remove(String host,String type,byte[] key){throw new SecurityException("Host-key mutation forbidden");}
        @Override public String getKnownHostsRepositoryID(){return "Pocket Commander ephemeral SFTP pin";}
        @Override public HostKey[] getHostKey(){return new HostKey[0];}
        @Override public HostKey[] getHostKey(String host,String type){return new HostKey[0];}
    }
    private static Session configured(SftpEndpoint endpoint,PinRepository repository,boolean inspect)throws JSchException{
        JSch jsch=new JSch();jsch.setHostKeyRepository(repository);
        jsch.setInstanceLogger(new Logger(){public boolean isEnabled(int level){return false;}public void log(int level,String message){}});
        Session s=jsch.getSession(endpoint.user,endpoint.host,endpoint.port);s.setSocketFactory(repository.cancellation);
        s.setConfig("StrictHostKeyChecking","yes");s.setConfig("HashKnownHosts","no");s.setConfig("host_certificate_to_key_fallback","no");
        s.setConfig("PreferredAuthentications",inspect?"none":"password");s.setConfig("MaxAuthTries","1");
        s.setConfig("enable_strict_kex","yes");s.setConfig("require_strict_kex","yes");
        s.setConfig("kex",KEX);s.setConfig("server_host_key",HOST_KEYS);
        s.setConfig("cipher.c2s",CIPHERS);s.setConfig("cipher.s2c",CIPHERS);s.setConfig("mac.c2s",MACS);s.setConfig("mac.s2c",MACS);
        s.setConfig("compression.c2s","none");s.setConfig("compression.s2c","none");
        // Use existing BC lightweight implementations on base Java 8/Android without changing global providers.
        s.setConfig("xdh","com.jcraft.jsch.bc.XDH");s.setConfig("ssh-ed25519","com.jcraft.jsch.bc.SignatureEd25519");
        s.setTimeout(SftpCancellation.TIMEOUT);
        return s;
    }
    static SftpHostPin inspect(SftpEndpoint endpoint,SftpCancellation cancellation)throws Failure{
        PinRepository repo=new PinRepository(endpoint,null,cancellation);Session session=null;
        try{
            session=configured(endpoint,repo,true);
            if(cancellation.cancelled())throw new Failure(Kind.CANCELLED);
            session.connect(SftpCancellation.TIMEOUT); // intentionally must fail strict host-key check
        }catch(Exception e){
            if(cancellation.cancelled())throw new Failure(Kind.CANCELLED);
            if(repo.observed!=null&&!repo.matched)return repo.observed;
            throw new Failure(Kind.CONNECTION);
        }finally{if(session!=null)session.disconnect();cancellation.closeSocket();}
        throw new Failure(Kind.CONNECTION); // fail closed if inspection somehow authenticated
    }
    private SftpConnection(Session session,ChannelSftp channel,SftpCancellation cancellation){this.session=session;this.channel=channel;this.cancellation=cancellation;}
    static SftpConnection connect(SftpEndpoint endpoint,SftpHostPin observation,String independent,char[] password,SftpCancellation cancellation)throws Failure{
        if(observation==null||!endpoint.equals(observation.endpoint)||!observation.agrees(independent))throw new Failure(Kind.KEY_MISMATCH);
        if(password==null||password.length==0||password.length>1024)throw new Failure(Kind.AUTHENTICATION);
        PinRepository repo=new PinRepository(endpoint,observation,cancellation);Session session=null;ChannelSftp channel=null;
        boolean success=false,authenticated=false;byte[] bytes=null;ByteBuffer encoded=null;
        try{
            if(cancellation.cancelled())throw new Failure(Kind.CANCELLED);
            encoded=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(password));
            bytes=new byte[encoded.remaining()];encoded.get(bytes);session=configured(endpoint,repo,false);
            session.setPassword(bytes);Arrays.fill(bytes,(byte)0);
            session.connect(SftpCancellation.TIMEOUT);
            if(!repo.matched)throw new Failure(Kind.KEY_MISMATCH);authenticated=true;
            if(cancellation.cancelled())throw new Failure(Kind.CANCELLED);
            channel=(ChannelSftp)session.openChannel("sftp");channel.setBulkRequests(1);channel.connect(SftpCancellation.TIMEOUT);
            success=true;return new SftpConnection(session,channel,cancellation);
        }catch(Failure e){throw e;}
        catch(Exception e){
            if(cancellation.cancelled())throw new Failure(Kind.CANCELLED);
            if(repo.observed!=null&&!repo.matched)throw new Failure(Kind.KEY_MISMATCH);
            throw new Failure(repo.matched&&!authenticated?Kind.AUTHENTICATION:Kind.CONNECTION);
        }finally{
            if(bytes!=null)Arrays.fill(bytes,(byte)0);
            if(encoded!=null&&encoded.hasArray())Arrays.fill(encoded.array(),(byte)0);
            if(password!=null)Arrays.fill(password,'\0');
            if(!success){cancellation.closeSocket();if(channel!=null)channel.disconnect();if(session!=null)session.disconnect();}
        }
    }
    static final int MAX_ENTRIES=500,MAX_SCANNED=1024;
    enum Type{DIRECTORY,FILE,LINK,OTHER}
    static final class Entry {
        final String name;final Type type;final long size;
        Entry(String name,Type type,long size){this.name=name;this.type=type;this.size=size;}
    }
    static final class Listing {
        final String path;final List<Entry> entries;final boolean truncated;final int skipped;
        Listing(String path,List<Entry> entries,boolean truncated,int skipped){this.path=path;this.entries=Collections.unmodifiableList(new ArrayList<>(entries));this.truncated=truncated;this.skipped=skipped;}
    }
    boolean alive(){return !cancellation.cancelled()&&session.isConnected()&&channel.isConnected();}
    String home()throws Exception{ensure();return SftpPath.checked(channel.pwd());}
    private void ensure()throws Failure{
        if(cancellation.cancelled())throw new Failure(Kind.CANCELLED);
        if(!session.isConnected()||!channel.isConnected())throw new Failure(Kind.CONNECTION);
    }
    Listing list(String path)throws Exception{
        ensure();String literal=SftpPath.literal(path);SftpATTRS before=channel.lstat(literal);
        if(!before.isDir()||before.isLink())throw new Failure(Kind.PATH);
        List<Entry> values=new ArrayList<>();Set<String> names=new HashSet<>();int[] scanned={0},skipped={0};boolean[] truncated={false};
        channel.ls(literal,entry->{
            if(cancellation.cancelled())return ChannelSftp.LsEntrySelector.BREAK;
            if(++scanned[0]>MAX_SCANNED){truncated[0]=true;return ChannelSftp.LsEntrySelector.BREAK;}
            String name=entry.getFilename();if(".".equals(name)||"..".equals(name))return ChannelSftp.LsEntrySelector.CONTINUE;
            if(!SftpPath.name(name)||!names.add(name)){skipped[0]++;return ChannelSftp.LsEntrySelector.CONTINUE;}
            if(values.size()>=MAX_ENTRIES){truncated[0]=true;return ChannelSftp.LsEntrySelector.BREAK;}
            SftpATTRS attrs=entry.getAttrs();Type type=attrs.isLink()?Type.LINK:attrs.isDir()?Type.DIRECTORY:attrs.isReg()?Type.FILE:Type.OTHER;
            values.add(new Entry(name,type,type==Type.FILE?attrs.getSize():-1));return ChannelSftp.LsEntrySelector.CONTINUE;
        });
        ensure();values.sort((a,b)->{if(a.type==Type.DIRECTORY&&b.type!=Type.DIRECTORY)return -1;if(b.type==Type.DIRECTORY&&a.type!=Type.DIRECTORY)return 1;int cmp=a.name.compareToIgnoreCase(b.name);return cmp==0?a.name.compareTo(b.name):cmp;});
        return new Listing(path,values,truncated[0],skipped[0]);
    }
    TextDocument.Candidate readText(String parent,String name)throws Exception{
        ensure();if(!TextDocument.supported(name))throw new Failure(Kind.PATH);
        String literal=SftpPath.literal(SftpPath.join(parent,name));SftpATTRS before=channel.lstat(literal);
        if(!before.isReg()||before.isLink())throw new Failure(Kind.PATH);
        long size=before.getSize();if(size<0)throw new TextDocument.Failure(TextDocument.Kind.CHANGED);
        if(size>TextDocument.MAX_BYTES)throw new TextDocument.Failure(TextDocument.Kind.TOO_LARGE);
        byte[] data=null;
        // JSch InputStream has fixed-size read requests; bulkRequests=1 bounds read-ahead to one request.
        // TextDocument bounds bytes delivered to the application to MAX_BYTES+1 and wipes its staging buffer.
        try{
            try(InputStream stream=channel.get(literal,null,0L)){
                data=TextDocument.read((buffer,offset,destination,count)->stream.read(buffer,destination,count),cancellation::cancelled);
            }
            ensure();SftpATTRS after=channel.lstat(literal);
            if(after.getSize()>TextDocument.MAX_BYTES)throw new TextDocument.Failure(TextDocument.Kind.TOO_LARGE);
            if(!after.isReg()||after.isLink()||data.length!=size||after.getSize()!=size||after.getMTime()!=before.getMTime())throw new TextDocument.Failure(TextDocument.Kind.CHANGED);
            return TextDocument.decode(data);
        }finally{if(data!=null)Arrays.fill(data,(byte)0);}
    }
    @Override public void close(){cancellation.closeSocket();try{channel.disconnect();}finally{session.disconnect();}}
}
