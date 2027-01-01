package com.pocketcommander.mobile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import javax.xml.XMLConstants;
import java.io.StringReader;

final class LanProtocol {
    static final String WSA="http://schemas.xmlsoap.org/ws/2004/08/addressing", WSD="http://schemas.xmlsoap.org/ws/2005/04/discovery";
    static String probe(String id){return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:a=\""+WSA+"\" xmlns:d=\""+WSD+"\" xmlns:pub=\"http://schemas.microsoft.com/windows/pub/2005/07\"><s:Header><a:Action>"+WSD+"/Probe</a:Action><a:MessageID>"+id+"</a:MessageID><a:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</a:To></s:Header><s:Body><d:Probe><d:Types>pub:Computer</d:Types></d:Probe></s:Body></s:Envelope>";}
    static boolean computerResponse(byte[] data,int length,String id){
        if(length<=0||length>16384||length>data.length)return false;
        try{
            String xml=new String(data,0,length,StandardCharsets.UTF_8);String upper=xml.toUpperCase(Locale.ROOT);
            if(upper.contains("<!DOCTYPE")||upper.contains("<!ENTITY"))return false;
            DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);
            try{f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);}catch(Exception ignored){}
            try{f.setFeature("http://xml.org/sax/features/external-general-entities",false);}catch(Exception ignored){}
            try{f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);}catch(Exception ignored){}
            try{f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");}catch(Exception ignored){}
            try{f.setXIncludeAware(false);}catch(Exception ignored){}
            javax.xml.parsers.DocumentBuilder builder=f.newDocumentBuilder();builder.setEntityResolver((publicId,systemId)->{throw new SAXException("External entity disabled");});builder.setErrorHandler(new DefaultHandler());
            Document doc=builder.parse(new InputSource(new StringReader(xml)));if(!boundedTree(doc))return false;
            NodeList ids=doc.getElementsByTagNameNS(WSA,"RelatesTo"),actions=doc.getElementsByTagNameNS(WSA,"Action"),matches=doc.getElementsByTagNameNS(WSD,"ProbeMatch");
            if(ids.getLength()!=1||actions.getLength()!=1||!id.equals(ids.item(0).getTextContent().trim())||!(WSD+"/ProbeMatches").equals(actions.item(0).getTextContent().trim())||matches.getLength()<1||matches.getLength()>32)return false;
            for(int i=0;i<matches.getLength();i++){
                Element m=(Element)matches.item(i);NodeList types=m.getElementsByTagNameNS(WSD,"Types");
                for(int j=0;j<types.getLength();j++){
                    Element el=(Element)types.item(j);for(String type:el.getTextContent().trim().split("\\s+")){
                        int k=type.indexOf(':');if(k>0&&"Computer".equals(type.substring(k+1))&&"http://schemas.microsoft.com/windows/pub/2005/07".equals(el.lookupNamespaceURI(type.substring(0,k))))return true;
                    }
                }
            }
        }catch(Exception|StackOverflowError ignored){}
        return false;
    }
    private static boolean boundedTree(Node root){
        ArrayDeque<Node> nodes=new ArrayDeque<>();ArrayDeque<Integer> depths=new ArrayDeque<>();nodes.add(root);depths.add(0);int count=0;
        while(!nodes.isEmpty()){Node n=nodes.remove();int depth=depths.remove();if(depth>32||++count>1024)return false;NodeList children=n.getChildNodes();if(children.getLength()>1024-count-nodes.size())return false;for(int i=0;i<children.getLength();i++){nodes.add(children.item(i));depths.add(depth+1);}}return true;
    }
    static byte[] nbQuery(int id){
        byte[] q=new byte[50];q[0]=(byte)(id>>8);q[1]=(byte)id;q[5]=1;q[12]=32;
        byte[] name=new byte[16];name[0]=42;
        for(int i=0;i<16;i++){q[13+i*2]=(byte)('A'+((name[i]&255)>>4));q[14+i*2]=(byte)('A'+(name[i]&15));}
        q[45]=0;q[46]=0;q[47]=0x21;q[48]=0;q[49]=1;return q;
    }
    static int u16(byte[] p,int i){return ((p[i]&255)<<8)|(p[i+1]&255);}
    static int skipName(byte[] p,int at,int end){int labels=0;while(at<end&&labels++<128){int len=p[at++]&255;if(len==0)return at;if((len&0xc0)==0xc0)return at<end?at+1:-1;if(len>63||at+len>end)return -1;at+=len;}return -1;}
    static String nbName(byte[] p,int end,int id){
        if(end<12||end>p.length||u16(p,0)!=id||(u16(p,2)&0x800f)!=0x8000)return null;
        int qd=u16(p,4),an=u16(p,6);if(qd>1||an>16)return null;int at=12;
        for(int i=0;i<qd;i++){at=skipName(p,at,end);if(at<0||at+4>end)return null;at+=4;}
        for(int i=0;i<an;i++){at=skipName(p,at,end);if(at<0||at+10>end)return null;int type=u16(p,at),cls=u16(p,at+2),len=u16(p,at+8);at+=10;if(at+len>end)return null;
            if(type==0x21&&cls==1&&len>=1){int n=p[at]&255;if(n>100||1+n*18>len)return null;String fallback=null;
                for(int j=0;j<n;j++){int k=at+1+j*18,suffix=p[k+15]&255,flags=u16(p,k+16);if((flags&0x8000)!=0)continue;
                    String name=new String(p,k,15,StandardCharsets.US_ASCII).trim();if(!name.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,14}"))continue;
                    if(suffix==0x20)return name;if(suffix==0x00)fallback=name;
                }return fallback;}
            at+=len;
        }return null;
    }
    static boolean onLink(byte[] src,byte[] dst,int prefix){
        if(src==null||dst==null||src.length!=4||dst.length!=4||prefix<1||prefix>30)return false;
        long s=0,d=0;for(int i=0;i<4;i++){s=(s<<8)|(src[i]&255);d=(d<<8)|(dst[i]&255);}
        long mask=(0xffffffffL<<(32-prefix))&0xffffffffL;long base=s&mask;
        return (d&mask)==base&&d!=s&&d!=base&&d!=(base|(~mask&0xffffffffL));
    }
}
