package com.pocketcommander.mobile;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

final class SftpConnectionLiveTest {
    static int n;
    static void ok(boolean pass){if(!pass)throw new AssertionError("check "+n);n++;}
    interface Job{void run()throws Exception;}
    static void failure(SftpConnection.Kind kind,Job job)throws Exception{
        try{job.run();throw new AssertionError("expected "+kind);}catch(SftpConnection.Failure e){ok(e.kind==kind);}
    }
    static void textFailure(TextDocument.Kind kind,Job job)throws Exception{
        try{job.run();throw new AssertionError("expected "+kind);}catch(TextDocument.Failure e){ok(e.kind==kind);}
    }
    static char[] password(){return "fixture-only".toCharArray();}
    static JSONObject counters(String file)throws Exception{return new JSONObject(new String(Files.readAllBytes(Paths.get(file)),StandardCharsets.UTF_8));}
    public static void main(String[] args)throws Exception{
        SftpEndpoint endpoint=new SftpEndpoint("127.0.0.1",Integer.parseInt(args[0]),"fixture");String metadata=args[1];
        JSONObject baseline=counters(metadata);String independent=baseline.getString("pin");
        if(args.length>2&&args[2].equals("legacy")){
            failure(SftpConnection.Kind.CONNECTION,()->SftpConnection.inspect(endpoint,new SftpCancellation(endpoint)));
            ok(counters(metadata).getInt("password")==0);ok(counters(metadata).getInt("none")==0);
            System.out.println("PASS "+n+" strict key exchange required before authentication");return;
        }
        SftpHostPin observed=SftpConnection.inspect(endpoint,new SftpCancellation(endpoint));
        ok(observed.agrees(independent));ok(counters(metadata).getInt("none")==0);ok(counters(metadata).getInt("password")==0);
        char[] wrong=password();
        try{failure(SftpConnection.Kind.KEY_MISMATCH,()->SftpConnection.connect(endpoint,observed,"SHA256:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",wrong,new SftpCancellation(endpoint)));}finally{Arrays.fill(wrong,'\0');}
        ok(counters(metadata).getInt("password")==0);
        // Independent pin for another actual synthetic public key; live server must reject BEFORE password.
        SftpHostPin other=SftpHostPin.observed(endpoint,Base64.getDecoder().decode(baseline.getString("other")));
        char[] wrongKey=password();
        try{failure(SftpConnection.Kind.KEY_MISMATCH,()->SftpConnection.connect(endpoint,other,other.fingerprint,wrongKey,new SftpCancellation(endpoint)));}finally{Arrays.fill(wrongKey,'\0');}
        ok(counters(metadata).getInt("none")==0);ok(counters(metadata).getInt("password")==0);
        failure(SftpConnection.Kind.AUTHENTICATION,()->SftpConnection.connect(endpoint,observed,independent,"wrong".toCharArray(),new SftpCancellation(endpoint)));
        ok(counters(metadata).getInt("password")==1);
        SftpCancellation cancelled=new SftpCancellation(endpoint);cancelled.cancel();failure(SftpConnection.Kind.CANCELLED,()->SftpConnection.inspect(endpoint,cancelled));
        SftpCancellation token=new SftpCancellation(endpoint);
        try(SftpConnection connection=SftpConnection.connect(endpoint,observed,independent,password(),token)){
            ok(connection.alive());ok(counters(metadata).getInt("password")==2);
            String home=connection.home();ok(home.equals("/home"));
            SftpConnection.Listing list=connection.list(home);ok(!list.truncated);ok(list.entries.stream().anyMatch(e->e.name.equals("київ.txt")&&e.type==SftpConnection.Type.FILE));
            ok(list.entries.stream().anyMatch(e->e.name.equals("link.txt")&&e.type==SftpConnection.Type.LINK));
            ok(connection.readText(home,"readme.txt").auto.text.equals("Synthetic SFTP text\nQA Київ 😀\n"));
            ok(connection.readText(home,"utf16.txt").auto.text.equals("Synthetic UTF-16 Ж"));
            ok(connection.readText(home,"cp1251.txt").legacy.text.equals("Привіт"));
            ok(connection.readText(home,"empty.txt").auto.text.isEmpty());
            TextDocument.Candidate limit=connection.readText(home,"limit.txt");ok(limit.bytes==TextDocument.MAX_BYTES&&limit.auto.pages()==64);
            textFailure(TextDocument.Kind.TOO_LARGE,()->connection.readText(home,"oversize.txt"));
            textFailure(TextDocument.Kind.BINARY,()->connection.readText(home,"binary.txt"));
            failure(SftpConnection.Kind.PATH,()->connection.readText(home,"link.txt"));
            ok(connection.readText(home,"a*?.txt").auto.text.equals("literal wildcard file"));
            ok(connection.readText(home,"back\\slash.txt").auto.text.equals("literal backslash file"));
            ok(connection.readText("/home/sub*?","nested.txt").auto.text.equals("nested literal directory"));
            ok(connection.list("/home/sub*?").entries.size()==1);
            SftpConnection.Listing large=connection.list("/home/many");ok(large.truncated&&large.entries.size()==500);
            try{connection.list("/home/denied");throw new AssertionError();}catch(com.jcraft.jsch.SftpException denied){ok(denied.id==3);}
            try{connection.readText(home,"absent.txt");throw new AssertionError();}catch(com.jcraft.jsch.SftpException denied){n++;}
            ExecutorService background=Executors.newSingleThreadExecutor();
            try{
                Future<Boolean> slow=background.submit(()->{try{connection.list("/home/slow");return false;}catch(Exception e){return true;}});
                long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
                while(counters(metadata).getInt("slow")==0&&System.nanoTime()<until)Thread.sleep(20);
                ok(counters(metadata).getInt("slow")==1);
                token.cancel();ok(slow.get(2,TimeUnit.SECONDS));ok(!connection.alive());
            }finally{background.shutdownNow();}
            failure(SftpConnection.Kind.CANCELLED,()->connection.list(home));
        }
        JSONObject finalCounters=counters(metadata);ok(finalCounters.getInt("password")==2);ok(finalCounters.getInt("write")==0);ok(finalCounters.getInt("shell")==0);ok(finalCounters.getInt("oversize_open")==0);
        System.out.println("PASS "+n+" real SSH/SFTP host-key/auth, directory bounds, Unicode, text and cancellation checks ("+observed.keyType+")");
    }
}
