package com.pocketcommander.mobile;
import java.util.*;
import java.nio.charset.StandardCharsets;
public class LanProtocolTest {
 static int count;
 static void ok(boolean condition){if(!condition)throw new AssertionError("check "+count);count++;}
 static String repeat(String s,int n){StringBuilder b=new StringBuilder();for(int i=0;i<n;i++)b.append(s);return b.toString();}
 static boolean parse(String xml,String id){byte[] p=xml.getBytes(StandardCharsets.UTF_8);return LanProtocol.computerResponse(p,p.length,id);}
 static byte[] ip(int... n){byte[] b=new byte[n.length];for(int i=0;i<n.length;i++)b[i]=(byte)n[i];return b;}
 static void mainTest()throws Exception{
  String id="urn:uuid:abc",xml="<s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:a=\""+LanProtocol.WSA+"\" xmlns:d=\""+LanProtocol.WSD+"\" xmlns:pub=\"http://schemas.microsoft.com/windows/pub/2005/07\"><s:Header><a:RelatesTo>"+id+"</a:RelatesTo><a:Action>"+LanProtocol.WSD+"/ProbeMatches</a:Action></s:Header><s:Body><d:ProbeMatches><d:ProbeMatch><d:Types>pub:Computer</d:Types></d:ProbeMatch></d:ProbeMatches></s:Body></s:Envelope>";
  ok(parse(xml,id));ok(!parse(xml,"other"));ok(!parse(xml.replace("pub:Computer","pub:Printer"),id));ok(!parse(xml.replace("http://schemas.microsoft.com/windows/pub/2005/07","http://evil.test"),id));ok(!parse("<!DOCTYPE test [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"+xml,id));ok(!parse(xml.replace("/ProbeMatches","/Hello"),id));
  String deep=xml.replace("pub:Computer",repeat("<d:x>",40)+"pub:Computer"+repeat("</d:x>",40));ok(!parse(deep,id));
  String wide=xml.replace("</s:Body>",repeat("<d:x/>",1100)+"</s:Body>");ok(!parse(wide,id));
  ok(LanProtocol.probe(id).contains("pub:Computer"));ok(LanProtocol.onLink(ip(192,168,0,20),ip(192,168,0,201),24));ok(!LanProtocol.onLink(ip(192,168,0,20),ip(192,168,1,10),24));ok(!LanProtocol.onLink(ip(192,168,0,20),ip(192,168,0,20),24));ok(!LanProtocol.onLink(ip(192,168,0,20),ip(192,168,0,255),24));ok(!LanProtocol.onLink(ip(192,168,0,20),ip(192,168,0,0),24));ok(!LanProtocol.onLink(ip(10,1,1,8),ip(8,8,8,8),0));
  byte[] q=LanProtocol.nbQuery(0x1234);ok(q.length==50&&LanProtocol.u16(q,0)==0x1234&&LanProtocol.u16(q,46)==0x21);
  byte[] r=Arrays.copyOf(q,81);r[2]=(byte)0x84;r[7]=1;int at=50;r[at++]=(byte)0xc0;r[at++]=12;r[at++]=0;r[at++]=0x21;r[at++]=0;r[at++]=1;at+=4;r[at++]=0;r[at++]=19;r[at++]=1;byte[] name="LENOVO         ".getBytes(StandardCharsets.US_ASCII);System.arraycopy(name,0,r,at,15);r[at+15]=0x20;
  ok("LENOVO".equals(LanProtocol.nbName(r,r.length,0x1234)));ok(LanProtocol.nbName(r,r.length,0x1235)==null);ok(LanProtocol.nbName(r,70,0x1234)==null);r[at+16]=(byte)0x80;ok(LanProtocol.nbName(r,r.length,0x1234)==null);
  System.out.println("PASS "+count+" discovery protocol checks");
 }
 public static void main(String[] args)throws Exception{mainTest();}
}
