package com.pocketcommander.mobile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Read-only MS-SRVS NetrShareEnum (opnum 15, level 1), NDR32 over authenticated SMB IPC$. */
final class Srvsvc {
    private static final int MAX_PAGES=16,MAX_SHARES=512,MAX_STUB=262144,MAX_CHUNKS=128;
    private static final int PREF=32768;
    private static final byte[] SRVS={ (byte)0xc8,0x4f,0x32,0x4b,0x70,0x16,(byte)0xd3,0x01,0x12,0x78,0x5a,0x47,(byte)0xbf,0x6e,(byte)0xe1,(byte)0x88,3,0,0,0 };
    private static final byte[] NDR={ 0x04,0x5d,(byte)0x88,(byte)0x8a,(byte)0xeb,0x1c,(byte)0xc9,0x11,(byte)0x9f,(byte)0xe8,0x08,0x00,0x2b,0x10,0x48,0x60,2,0,0,0 };
    interface Pipe {byte[] exchange(byte[] request)throws IOException;byte[] read()throws IOException;}
    static final class ShareEntry {
        final String name;final int type;
        ShareEntry(String name,int type){this.name=name;this.type=type;}
        boolean disk(){return (type&0xff)==0&&!"IPC$".equalsIgnoreCase(name);}
        boolean hidden(){return (type&0x80000000)!=0||name.endsWith("$");}
    }
    static final class Page { final List<ShareEntry> entries;final long result,resume;Page(List<ShareEntry> entries,long result,long resume){this.entries=entries;this.result=result;this.resume=resume;} }
    static final class RpcError extends IOException {final long code;RpcError(long code){super("SRVSVC error "+code);this.code=code;}}
    private static ByteBuffer le(int size){return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);}
    private static IOException invalid(){return new IOException("Invalid SRVSVC response");}
    private static byte[] header(int type,int call,byte[] body){ByteBuffer b=le(16+body.length);b.put((byte)5).put((byte)0).put((byte)type).put((byte)3).putInt(0x10).putShort((short)b.capacity()).putShort((short)0).putInt(call).put(body);return b.array();}
    static byte[] bind(){ByteBuffer b=le(56);b.putShort((short)4280).putShort((short)4280).putInt(0).putInt(1).putShort((short)0).put((byte)1).put((byte)0).put(SRVS).put(NDR);return header(11,1,b.array());}
    static byte[] request(int call,long resume){ByteBuffer b=le(44);b.putInt(36).putShort((short)0).putShort((short)15);b.putInt(0).putInt(1).putInt(1).putInt(0x20000).putInt(0).putInt(0).putInt(PREF).putInt(0x20004).putInt((int)resume);return header(0,call,b.array());}
    static List<ShareEntry> enumerate(Pipe pipe)throws IOException {
        ChunkReader bindReader=new ChunkReader(pipe,pipe.exchange(bind()));validateBind(bindReader.pdu(1,12));if(bindReader.remaining()!=0)throw invalid();
        long resume=0;Set<Long> resumes=new HashSet<>();LinkedHashMap<String,ShareEntry> shares=new LinkedHashMap<>();int total=0;
        for(int i=0;i<MAX_PAGES;i++){
            int call=i+2;Page page=parsePage(response(pipe,call,request(call,resume)));
            if(page.result!=0&&page.result!=234)throw new RpcError(page.result);
            total+=page.entries.size();if(total>MAX_SHARES)throw new IOException("SRVSVC share limit");
            for(ShareEntry entry:page.entries)if(entry.disk()&&SmbHistory.validShare(entry.name)&&entry.name.equals(entry.name.trim()))shares.putIfAbsent(entry.name.toLowerCase(Locale.ROOT),entry);
            if(page.result==0)return new ArrayList<>(shares.values());
            if(page.resume==0||page.resume==resume||!resumes.add(page.resume))throw invalid();resume=page.resume;
        }
        throw new IOException("SRVSVC page limit");
    }
    static List<ShareEntry> sorted(List<ShareEntry> entries,String preferred){
        ArrayList<ShareEntry> list=new ArrayList<>(entries);list.sort((a,b)->{if(a.hidden()!=b.hidden())return a.hidden()?1:-1;boolean ap=a.name.equalsIgnoreCase(preferred),bp=b.name.equalsIgnoreCase(preferred);if(ap!=bp)return ap?-1:1;return a.name.compareToIgnoreCase(b.name);});return list;
    }
    private static void validateBind(Pdu p)throws IOException {
        if((p.flags&3)!=3)throw invalid();Reader r=new Reader(p.body);int tx=r.u16(),rx=r.u16();r.u32();int len=r.u16();if(tx<24||rx<24||len>512)throw invalid();r.skip(len);r.align();if(r.u8()!=1)throw invalid();r.skip(3);if(r.u16()!=0||r.u16()!=0||!Arrays.equals(r.take(20),NDR)||r.left()!=0)throw invalid();
    }
    static byte[] response(Pipe pipe,int call,byte[] request)throws IOException {
        ChunkReader reader=new ChunkReader(pipe,pipe.exchange(request));ByteArrayOutputStream stub=new ByteArrayOutputStream();
        for(int f=0;f<MAX_CHUNKS;f++){
            Pdu p=reader.pdu(call,2);if((f==0)!=((p.flags&1)!=0))throw invalid();Reader r=new Reader(p.body);if(r.u32()>MAX_STUB||r.u16()!=0)throw invalid();r.skip(2);byte[] part=r.take(r.left());if(stub.size()+part.length>MAX_STUB)throw invalid();stub.write(part,0,part.length);
            if((p.flags&2)!=0){if(reader.remaining()!=0)throw invalid();return stub.toByteArray();}
        }throw invalid();
    }
    private static final class Pdu {final int flags;final byte[] body;Pdu(int flags,byte[] body){this.flags=flags;this.body=body;}}
    private static final class ChunkReader {
        final Pipe pipe;byte[] chunk;int offset,reads=1,total;
        ChunkReader(Pipe pipe,byte[] first)throws IOException{this.pipe=pipe;chunk=checked(first);}
        byte[] checked(byte[] data)throws IOException{if(data==null||data.length==0||data.length>65536||total+data.length>MAX_STUB+16384)throw invalid();total+=data.length;return data;}
        int remaining(){return chunk.length-offset;}
        byte[] take(int n)throws IOException{byte[] out=new byte[n];int pos=0;while(pos<n){if(remaining()==0){if(++reads>MAX_CHUNKS||Thread.currentThread().isInterrupted())throw invalid();chunk=checked(pipe.read());offset=0;}int k=Math.min(n-pos,remaining());System.arraycopy(chunk,offset,out,pos,k);offset+=k;pos+=k;}return out;}
        Pdu pdu(int expectedCall,int type)throws IOException{Reader r=new Reader(take(16));if(r.u8()!=5||r.u8()!=0||r.u8()!=type)throw invalid();int flags=r.u8();if(r.u32()!=0x10)throw invalid();int n=r.u16();if(n<16||r.u16()!=0||r.u32()!=expectedCall)throw invalid();return new Pdu(flags,take(n-16));}
    }
    static Page parsePage(byte[] stub)throws IOException {
        if(stub.length>MAX_STUB)throw invalid();Reader r=new Reader(stub);if(r.u32()!=1||r.u32()!=1)throw invalid();long container=r.u32();ArrayList<ShareEntry> entries=new ArrayList<>();
        if(container!=0){long count=r.u32(),buffer=r.u32();if(count>MAX_SHARES||(count>0&&buffer==0))throw invalid();
            if(buffer!=0){if(r.u32()!=count)throw invalid();int n=(int)count;boolean[] names=new boolean[n],remarks=new boolean[n];int[] types=new int[n];
                for(int i=0;i<n;i++){names[i]=r.u32()!=0;types[i]=(int)r.u32();remarks[i]=r.u32()!=0;}
                for(int i=0;i<n;i++){String name=names[i]?r.str(256):null;if(remarks[i])r.str(16384);if(name!=null)entries.add(new ShareEntry(name,types[i]));}
            }
        }
        r.align();r.u32();long pointer=r.u32();long resume=pointer!=0?r.u32():0;long status=r.u32();if(r.left()!=0)throw invalid();return new Page(entries,status,resume);
    }
    private static final class Reader {
        final byte[] data;int pos;Reader(byte[] data){this.data=data;}int left(){return data.length-pos;}
        void need(int n)throws IOException{if(n<0||n>left())throw invalid();}int u8()throws IOException{need(1);return data[pos++]&255;}
        int u16()throws IOException{return u8()|(u8()<<8);}long u32()throws IOException{return (u16()|((long)u16()<<16))&0xffffffffL;}
        void skip(int n)throws IOException{need(n);pos+=n;}void align()throws IOException{skip((4-pos%4)%4);}byte[] take(int n)throws IOException{need(n);byte[] result=Arrays.copyOfRange(data,pos,pos+n);pos+=n;return result;}
        String str(int limit)throws IOException{align();long max=u32(),offset=u32(),len=u32();if(offset!=0||len<1||len>limit||max<len||max>limit)throw invalid();byte[] raw=take((int)len*2);if(raw[raw.length-1]!=0||raw[raw.length-2]!=0)throw invalid();try{String result=StandardCharsets.UTF_16LE.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw,0,raw.length-2)).toString();if(result.indexOf('\0')>=0)throw invalid();return result;}catch(CharacterCodingException e){throw invalid();}}
    }
}
