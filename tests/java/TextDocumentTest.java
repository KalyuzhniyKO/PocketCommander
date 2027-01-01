package com.pocketcommander.mobile;

import java.nio.charset.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class TextDocumentTest {
    static int count;
    static void ok(boolean pass){if(!pass)throw new AssertionError("check "+count);count++;}
    interface Task{void run()throws Exception;}
    static void failure(TextDocument.Kind kind,Task task)throws Exception{
        try{task.run();throw new AssertionError("expected "+kind);}
        catch(TextDocument.Failure e){ok(e.kind==kind);}
    }
    static byte[] read(byte[] input,int partial)throws Exception{
        int[] returned={0};long[] last={0};
        byte[] result=TextDocument.read((buf,offset,start,n)->{
            ok(offset==last[0]);ok(offset+n<=TextDocument.MAX_BYTES+1);ok(start==offset);ok(n<=TextDocument.CHUNK);
            if(offset>=input.length)return -1;
            int k=Math.min(Math.min(n,partial),input.length-(int)offset);System.arraycopy(input,(int)offset,buf,start,k);returned[0]+=k;last[0]+=k;return k;
        },()->false);
        ok(returned[0]==input.length);return result;
    }
    static void reassemble(String text)throws Exception{
        TextDocument.Decoded d=TextDocument.decode(text.getBytes(StandardCharsets.UTF_8)).auto;StringBuilder all=new StringBuilder();
        for(int i=0;i<d.pages();i++){
            String page=d.page(i);ok(page.length()<=TextDocument.PAGE_CHARS);
            if(!page.isEmpty()){ok(!Character.isLowSurrogate(page.charAt(0)));ok(!Character.isHighSurrogate(page.charAt(page.length()-1)));}
            if(i+1<d.pages())ok(!(page.endsWith("\r")&&d.page(i+1).startsWith("\n")));
            all.append(page);
        }
        ok(all.toString().equals(text));
    }
    static byte[] bom(byte[] prefix,byte[] raw){byte[] result=Arrays.copyOf(prefix,prefix.length+raw.length);System.arraycopy(raw,0,result,prefix.length,raw.length);return result;}
    public static void main(String[] args)throws Exception{
        for(String name:new String[]{"file.txt","file.TXT","file.log","f.csv","file.xlsx.txt","file.json","file.yaml","README","LICENSE","CHANGELOG.md","test.py","test.sql","page.html","a.ps1"})ok(TextDocument.supported(name));
        for(String name:new String[]{"file.doc","file.docx","file.rtf","file.odt","file.xlsx","file.pdf","file.bin","file.exe","file.txt.exe","file",null})ok(!TextDocument.supported(name));
        String unicode="QA text \u041a\u0438\u0457\u0432 \uD83D\uDE00\r\n";
        TextDocument.Candidate utf8=TextDocument.decode(unicode.getBytes(StandardCharsets.UTF_8));ok(utf8.auto.text.equals(unicode));ok(utf8.auto.encoding.equals("UTF-8"));ok(utf8.legacy==null);
        TextDocument.Candidate withBom=TextDocument.decode(bom(new byte[]{(byte)0xef,(byte)0xbb,(byte)0xbf},unicode.getBytes(StandardCharsets.UTF_8)));ok(withBom.auto.text.equals(unicode));
        for(boolean le:new boolean[]{true,false}){
            Charset charset=le?StandardCharsets.UTF_16LE:StandardCharsets.UTF_16BE;
            TextDocument.Candidate result=TextDocument.decode(bom(le?new byte[]{(byte)0xff,(byte)0xfe}:new byte[]{(byte)0xfe,(byte)0xff},unicode.getBytes(charset)));
            ok(result.auto.text.equals(unicode));ok(result.auto.encoding.equals(le?"UTF-16LE":"UTF-16BE"));
        }
        String cyrillic="\u041f\u0440\u0438\u0432\u0435\u0442, QA";
        TextDocument.Candidate legacy=TextDocument.decode(cyrillic.getBytes(Charset.forName("windows-1251")));ok(legacy.auto==null);ok(legacy.legacy.text.equals(cyrillic));ok(legacy.legacy.encoding.equals("Windows-1251"));
        TextDocument.Candidate empty=TextDocument.decode(new byte[0]);ok(empty.bytes==0&&empty.auto.pages()==1&&empty.auto.page(0).isEmpty());
        for(byte[] data:new byte[][]{{'P','K',3,4},{(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1},{'a',0,'b'},{'a',27,'b'}, "%PDF-1.5".getBytes(StandardCharsets.UTF_8),"{\\rtf1".getBytes(StandardCharsets.UTF_8),bom(new byte[]{(byte)0xef,(byte)0xbb,(byte)0xbf},"{\\rtf1".getBytes(StandardCharsets.UTF_8))})
            failure(TextDocument.Kind.BINARY,()->TextDocument.decode(data));
        for(byte[] data:new byte[][]{{(byte)0xff,(byte)0xfe,65},{(byte)0xfe,(byte)0xff,0,(byte)0xd8,0},{(byte)0xef,(byte)0xbb,(byte)0xbf,(byte)0xc0},{(byte)0xff,(byte)0xfe,0,0},{0,0,(byte)0xfe,(byte)0xff}})
            failure(TextDocument.Kind.ENCODING,()->TextDocument.decode(data));
        byte[] input=new byte[TextDocument.MAX_BYTES];Arrays.fill(input,(byte)'x');ok(Arrays.equals(input,read(input,100003)));
        ok(TextDocument.decode(input).auto.pages()==64);
        ok(read(new byte[0],7).length==0);ok(Arrays.equals(read(unicode.getBytes(StandardCharsets.UTF_8),3),unicode.getBytes(StandardCharsets.UTF_8)));
        byte[] over=new byte[TextDocument.MAX_BYTES+1];int[] bytes={0};
        failure(TextDocument.Kind.TOO_LARGE,()->TextDocument.read((buf,offset,start,n)->{ok(offset+n<=TextDocument.MAX_BYTES+1);bytes[0]+=n;return n;},()->false));
        ok(bytes[0]==TextDocument.MAX_BYTES+1);failure(TextDocument.Kind.TOO_LARGE,()->TextDocument.decode(over));
        AtomicBoolean cancelled=new AtomicBoolean(true);failure(TextDocument.Kind.CANCELLED,()->TextDocument.read((buf,offset,start,n)->{throw new AssertionError("read after cancel");},cancelled::get));
        cancelled.set(false);int[] reads={0};failure(TextDocument.Kind.CANCELLED,()->TextDocument.read((buf,offset,start,n)->{reads[0]++;cancelled.set(true);return 1;},cancelled::get));ok(reads[0]==1);
        for(int invalid:new int[]{0,-2,TextDocument.CHUNK+1})try{TextDocument.read((buf,offset,start,n)->invalid,()->false);throw new AssertionError();}catch(java.io.IOException expected){count++;}
        StringBuilder longText=new StringBuilder();for(int i=0;i<20000;i++)longText.append("x\r\n");
        reassemble(longText.toString());
        reassemble(String.join("",Collections.nCopies(TextDocument.PAGE_CHARS-1,"x"))+"\uD83D\uDE00"+"abc");
        reassemble(String.join("",Collections.nCopies(TextDocument.PAGE_CHARS-1,"x"))+"\r\n"+"abc");
        reassemble(new String(input,StandardCharsets.UTF_8));reassemble("");
        System.out.println("PASS "+count+" text reader bounds, encoding, cancellation and pagination checks");
    }
}
