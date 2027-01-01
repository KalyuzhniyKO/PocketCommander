package com.pocketcommander.mobile;
import com.hierynomus.smbj.*;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import java.util.*;
import java.util.concurrent.TimeUnit;
final class SmbShareCatalogLiveTest {
 public static void main(String[] args)throws Exception{
 SmbConfig config=SmbConfig.builder().withTimeout(8,TimeUnit.SECONDS).withSoTimeout(8,TimeUnit.SECONDS).withSigningRequired(true).withEncryptData(true).withDfsEnabled(false).build();
 try(SMBClient c=new SMBClient(config);Connection conn=c.connect("127.0.0.1",Integer.parseInt(args[0]));Session session=conn.authenticate(new AuthenticationContext("fixture",new char[]{'f','i','x','t','u','r','e','!'},""))){
  if(session.getSessionContext().isGuest()||session.getSessionContext().isAnonymous())throw new AssertionError("Fixture not authenticated");
  if(args.length>1&&args[1].equals("denied")){try{SmbShareCatalog.list(session);throw new AssertionError("Expected access denied");}catch(Srvsvc.RpcError e){if(e.code!=5)throw e;System.out.println("PASS enumeration denied on actual SMB wire");}
    try(DiskShare disk=(DiskShare)session.connectShare("DATA")){if(SmbDirectoryReader.list(disk,"").items.stream().noneMatch(f->f.getFileName().equals("fixture.txt")))throw new AssertionError("Saved share unavailable");}
    System.out.println("PASS direct favorite root even when enumeration is denied");return;}
  List<Srvsvc.ShareEntry> shares=SmbShareCatalog.list(session);Set<String> names=new HashSet<>();for(Srvsvc.ShareEntry e:shares){names.add(e.name);System.out.println(e.name+" hidden="+e.hidden());}
  if(!names.contains("DATA")||!names.contains("ARCHIVE$")||!names.contains("DENIED")||names.contains("IPC$"))throw new AssertionError(names);
  try(DiskShare disk=(DiskShare)session.connectShare("DATA")){if(SmbDirectoryReader.list(disk,"").items.stream().noneMatch(f->f.getFileName().equals("fixture.txt")))throw new AssertionError("marker missing");}
  try(DiskShare missing=(DiskShare)session.connectShare("MISSING")){throw new AssertionError("Unexpected share");}catch(com.hierynomus.mssmb2.SMBApiException expected){System.out.println("PASS absent share rejected by server");}
  try(DiskShare denied=(DiskShare)session.connectShare("DENIED")){throw new AssertionError("Unexpected access");}catch(com.hierynomus.mssmb2.SMBApiException expected){if(expected.getStatusCode()!=0xc0000022L)throw expected;System.out.println("PASS enumerated share denied on actual SMB wire");}
  System.out.println("PASS authenticated enumeration and root file listing");
 }
 }
}
