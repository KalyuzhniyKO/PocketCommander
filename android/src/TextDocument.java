package com.pocketcommander.mobile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Bounded, inert text document model. No Android, disk storage, logging or network. */
final class TextDocument {
    static final int MAX_BYTES=1024*1024, PAGE_CHARS=16*1024, CHUNK=32*1024;
    enum Kind { TOO_LARGE, BINARY, ENCODING, CANCELLED, CHANGED }
    static final class Failure extends IOException {
        private static final long serialVersionUID=1L;
        final Kind kind;
        Failure(Kind kind){super(kind.name());this.kind=kind;}
    }
    interface ReadAt {int read(byte[] buffer,long offset,int destination,int count)throws Exception;}
    static boolean supported(String name){
        if(name==null)return false;
        String lower=name.toLowerCase(Locale.ROOT);
        return lower.matches("(readme|license|changelog)(\\.(txt|md))?")||
            lower.matches(".*\\.(txt|text|log|csv|tsv|json|xml|md|ini|yaml|yml|conf|cfg|properties|html|htm|css|js|ts|py|sh|bat|cmd|ps1|sql|java|cs|cpp|c|h|hpp|toml)");
    }
    static byte[] read(ReadAt source,BooleanSupplier cancelled)throws Exception{
        byte[] staging=new byte[MAX_BYTES+1];int total=0;
        try{
            while(total<staging.length){
                if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new Failure(Kind.CANCELLED);
                int count=Math.min(CHUNK,staging.length-total);
                int n=source.read(staging,total,total,count);
                if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new Failure(Kind.CANCELLED);
                if(n==-1)return Arrays.copyOf(staging,total);
                if(n<=0||n>count)throw new IOException("Invalid read result");
                total+=n;
                if(total>MAX_BYTES)throw new Failure(Kind.TOO_LARGE);
            }
            throw new Failure(Kind.TOO_LARGE);
        }finally{Arrays.fill(staging,(byte)0);}
    }
    static final class Decoded {
        final String text,encoding;final int[] starts;
        Decoded(String text,String encoding){
            this.text=text;this.encoding=encoding;ArrayList<Integer> list=new ArrayList<>();list.add(0);
            int start=0;
            while(text.length()-start>PAGE_CHARS){
                int end=start+PAGE_CHARS;
                int line=text.lastIndexOf('\n',end-1);
                if(line>=start+PAGE_CHARS*3/4)end=line+1;
                if(Character.isHighSurrogate(text.charAt(end-1))&&Character.isLowSurrogate(text.charAt(end)))end--;
                if(text.charAt(end-1)=='\r'&&text.charAt(end)=='\n')end--;
                list.add(end);start=end;
            }
            starts=new int[list.size()];for(int i=0;i<starts.length;i++)starts[i]=list.get(i);
        }
        int pages(){return starts.length;}
        String page(int index){
            if(index<0||index>=starts.length)throw new IllegalArgumentException();
            return text.substring(starts[index],index+1<starts.length?starts[index+1]:text.length());
        }
    }
    /** legacy is displayed only after an explicit user choice, never guessed silently. */
    static final class Candidate {
        final Decoded auto,legacy;final int bytes;
        Candidate(Decoded auto,Decoded legacy,int bytes){this.auto=auto;this.legacy=legacy;this.bytes=bytes;}
    }
    static Candidate decode(byte[] bytes)throws Failure{
        if(bytes.length>MAX_BYTES)throw new Failure(Kind.TOO_LARGE);
        if(binaryMagic(bytes))throw new Failure(Kind.BINARY);
        if(starts(bytes,0xff,0xfe,0,0)||starts(bytes,0,0,0xfe,0xff))throw new Failure(Kind.ENCODING);
        String encoding="UTF-8";Charset charset=StandardCharsets.UTF_8;int offset=0;
        if(starts(bytes,0xef,0xbb,0xbf)){offset=3;}
        else if(starts(bytes,0xff,0xfe)){offset=2;encoding="UTF-16LE";charset=StandardCharsets.UTF_16LE;}
        else if(starts(bytes,0xfe,0xff)){offset=2;encoding="UTF-16BE";charset=StandardCharsets.UTF_16BE;}
        String decoded;
        try{decoded=decodeStrict(bytes,offset,charset);}
        catch(CharacterCodingException invalid){
            if(offset!=0)throw new Failure(Kind.ENCODING);
            try{
                String legacy=decodeStrict(bytes,0,Charset.forName("windows-1251"));
                if(!plain(legacy))throw new Failure(Kind.BINARY);
                return new Candidate(null,new Decoded(legacy,"Windows-1251"),bytes.length);
            }catch(CharacterCodingException invalidLegacy){throw new Failure(Kind.ENCODING);}
        }
        if(!plain(decoded)||decoded.startsWith("{\\rtf")||decoded.startsWith("%PDF-"))throw new Failure(Kind.BINARY);
        return new Candidate(new Decoded(decoded,encoding),null,bytes.length);
    }
    private static String decodeStrict(byte[] bytes,int offset,Charset charset)throws CharacterCodingException{
        return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes,offset,bytes.length-offset)).toString();
    }
    private static boolean plain(String text){
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'||c=='\ufffe'||c=='\uffff')return false;
        }
        return true;
    }
    private static boolean starts(byte[] bytes,int... signature){
        if(bytes.length<signature.length)return false;
        for(int i=0;i<signature.length;i++)if((bytes[i]&255)!=signature[i])return false;return true;
    }
    private static boolean binaryMagic(byte[] bytes){
        // Renamed common containers/documents/executables are not rendered as plain text.
        return starts(bytes,0x50,0x4b,3,4)||starts(bytes,0x50,0x4b,5,6)||starts(bytes,0x50,0x4b,7,8)||
            starts(bytes,0xd0,0xcf,0x11,0xe0,0xa1,0xb1,0x1a,0xe1)||starts(bytes,0x25,0x50,0x44,0x46,0x2d)||
            starts(bytes,0x7b,0x5c,0x72,0x74,0x66)||starts(bytes,0x89,0x50,0x4e,0x47)||starts(bytes,0xff,0xd8,0xff)||
            starts(bytes,0x47,0x49,0x46,0x38,0x37,0x61)||starts(bytes,0x47,0x49,0x46,0x38,0x39,0x61)||
            starts(bytes,0x1f,0x8b)||starts(bytes,0x7f,0x45,0x4c,0x46);
    }
}
