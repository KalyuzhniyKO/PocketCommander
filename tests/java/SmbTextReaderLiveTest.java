package com.pocketcommander.mobile;

import com.hierynomus.smbj.*;
import com.hierynomus.mssmb2.SMBApiException;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import java.util.concurrent.TimeUnit;

final class SmbTextReaderLiveTest {
    static int checks;
    static void ok(boolean pass){if(!pass)throw new AssertionError("check "+checks);checks++;}
    interface Job{void run()throws Exception;}
    static void fail(TextDocument.Kind kind,Job j)throws Exception{try{j.run();throw new AssertionError("expected "+kind);}catch(TextDocument.Failure e){ok(e.kind==kind);}}
    public static void main(String[] args)throws Exception{
        SmbConfig config=SmbConfig.builder().withTimeout(8,TimeUnit.SECONDS).withSoTimeout(8,TimeUnit.SECONDS).withSigningRequired(true).withEncryptData(true).withDfsEnabled(false).build();
        try(SMBClient c=new SMBClient(config);Connection conn=c.connect("127.0.0.1",Integer.parseInt(args[0]));Session session=conn.authenticate(new AuthenticationContext("fixture",new char[]{'f','i','x','t','u','r','e','!'},""))){
            try(DiskShare share=(DiskShare)session.connectShare("DATA")){
                TextDocument.Candidate utf8=SmbTextReader.read(share,"text-fixtures\\utf8.txt",()->false);
                ok(utf8.auto.text.equals("synthetic line 1\nQA text \u041a\u0438\u0457\u0432\n"));
                TextDocument.Candidate utf16=SmbTextReader.read(share,"text-fixtures\\utf16.txt",()->false);ok(utf16.auto.text.equals("synthetic UTF16 \u0416"));
                ok(SmbTextReader.read(share,"text-fixtures\\empty.txt",()->false).auto.text.isEmpty());
                TextDocument.Candidate limit=SmbTextReader.read(share,"text-fixtures\\limit.txt",()->false);ok(limit.bytes==TextDocument.MAX_BYTES);ok(limit.auto.text.length()==TextDocument.MAX_BYTES);
                fail(TextDocument.Kind.TOO_LARGE,()->SmbTextReader.read(share,"text-fixtures\\oversize.txt",()->false));
                fail(TextDocument.Kind.BINARY,()->SmbTextReader.read(share,"text-fixtures\\binary.txt",()->false));
                fail(TextDocument.Kind.CANCELLED,()->SmbTextReader.read(share,"text-fixtures\\utf8.txt",()->true));
                try{SmbTextReader.read(share,"text-fixtures\\absent.txt",()->false);throw new AssertionError();}catch(SMBApiException expected){checks++;}
            }
            try(DiskShare share=(DiskShare)session.connectShare("DENIED")){SmbTextReader.read(share,"text-fixtures\\utf8.txt",()->false);throw new AssertionError();}catch(SMBApiException expected){ok(expected.getStatusCode()==0xc0000022L);}
        }
        System.out.println("PASS "+checks+" real SMB2 read-only document checks");
    }
}
