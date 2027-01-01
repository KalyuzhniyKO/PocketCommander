package com.pocketcommander.mobile;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import org.json.JSONObject;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

/** Synthetic data only. Tests the exact parser and decoder used by Android. */
public final class PairingCodeTest {
    static int count;
    static final String PIN=String.join("",Collections.nCopies(64,"b")),TOKEN=String.join("",Collections.nCopies(43,"x"));
    static final String JSON="{\"name\":\"QA Synthetic PC\",\"address\":\"192.168.0.201\",\"port\":8765,\"pin\":\""+PIN+"\",\"token\":\""+TOKEN+"\"}";
    static String encode(String s){return Base64.getUrlEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    interface Check{void run()throws Exception;}
    static void reject(Check c)throws Exception{try{c.run();throw new AssertionError("accepted invalid input "+count);}catch(Exception expected){count++;}}
    static void ok(boolean s){if(!s)throw new AssertionError("check "+count);count++;}
    static void assertCode(String text)throws Exception{
        JSONObject result=PairingCode.parse(text,"192.168.0.201",8765);
        ok(result.getString("name").equals("QA Synthetic PC"));ok(result.getString("pin").equals(PIN));ok(result.getString("token").equals(TOKEN));ok(result.getInt("port")==8765);
    }
    public static void main(String[] args)throws Exception {
        String code=encode(JSON);assertCode(code);assertCode(code.replaceAll("=+$",""));assertCode("\n"+code+"\t");
        assertCode(encode(" \n "+JSON+"\r\t "));
        assertCode(encode(JSON.replace("QA Synthetic PC","QA Synthetic \\u0050C")));
        ok(PairingCode.parse(encode(JSON.replace("QA Synthetic PC","PC \\uD83D\\uDE00")),null,0).getString("name").equals("PC \uD83D\uDE00"));
        ok(PairingCode.parse(encode(JSON.replace(PIN,PIN.toUpperCase(Locale.ROOT))),null,0).getString("pin").equals(PIN));
        reject(()->PairingCode.parse(code,"192.168.0.202",8765));
        reject(()->PairingCode.parse(code,"192.168.0.201",8766));
        for(String bad:new String[]{"","http://example.org","WIFI:T:WPA;P:abc",code+"===",code.substring(0,5)+" "+code.substring(5),code+"!",String.join("",Collections.nCopies(4097,"a")),Base64.getUrlEncoder().encodeToString(new byte[]{(byte)0xff})})reject(()->PairingCode.parse(bad,null,0));
        for(String bad:new String[]{
            JSON.replace("192.168.0.201","8.8.8.8"),JSON.replace("192.168.0.201","192.168.00.201"),JSON.replace("192.168.0.201","host.local"),
            JSON.replace("8765","1"),JSON.replace("8765","65536"),JSON.replace("8765","8765.0"),JSON.replace("8765","08765"),JSON.replace("8765","\"8765\""),JSON.replace("8765","-1"),
            JSON.replace(TOKEN,"short"),JSON.replace(PIN,"g"+PIN.substring(1)),JSON.replace("QA Synthetic PC","\\u000Aevil"),JSON.replace("QA Synthetic PC","\\u202Eevil"),JSON.replace("QA Synthetic PC","\\uD800"),JSON.replace("QA Synthetic PC"," "),
            JSON.replace("\"name\"","name"),JSON.replace("\"name\"","'name'"),JSON.replace("\"name\":\"QA Synthetic PC\",",""),JSON.substring(0,JSON.length()-1)+",\"extra\":\"x\"}",
            JSON.substring(0,JSON.length()-1)+",\"name\":\"duplicate\"}",JSON.substring(0,JSON.length()-1)+",\"\\u006Eame\":\"duplicate\"}",JSON+"{}",JSON.substring(0,JSON.length()-1)+",}",JSON.replace("QA Synthetic PC","\\q")})reject(()->PairingCode.parse(encode(bad),null,0));
        // Render and decode synthetic QR luminance via the actual production QRFrame.
        BitMatrix matrix=new QRCodeWriter().encode(code,BarcodeFormat.QR_CODE,512,512);
        byte[] frame=new byte[512*512],rotate=new byte[frame.length];Arrays.fill(frame,(byte)255);
        for(int y=0;y<512;y++)for(int x=0;x<512;x++)if(matrix.get(x,y))frame[y*512+x]=0;
        for(int y=0;y<512;y++)for(int x=0;x<512;x++)rotate[x*512+511-y]=frame[y*512+x];
        assertCode(QrFrame.decode(frame,512,512));assertCode(QrFrame.decode(rotate,512,512));
        byte[] padded=new byte[520*516];for(int y=0;y<512;y++)System.arraycopy(frame,y*512,padded,(y+2)*520+3,512);
        byte[] cropped=QrFrame.luminance(ByteBuffer.wrap(padded),520,1,3,2,512,512);ok(Arrays.equals(cropped,frame));assertCode(QrFrame.decode(cropped,512,512));
        byte[] stepped=new byte[]{99,1,99,2,99,3,99,4,99};
        ByteBuffer position=ByteBuffer.wrap(stepped);position.position(1);
        ok(Arrays.equals(QrFrame.luminance(position,4,2,0,0,2,2),new byte[]{1,2,3,4}));
        reject(()->QrFrame.luminance(ByteBuffer.wrap(new byte[8]),4,2,1,0,3,1));
        reject(()->QrFrame.luminance(ByteBuffer.wrap(new byte[8]),4,1,0,1,4,2));
        reject(()->QrFrame.luminance(ByteBuffer.wrap(new byte[8]),4,1,0,0,3000,2));
        ok(QrFrame.decode(new byte[512*512],512,512)==null);ok(QrFrame.decode(new byte[1],512,512)==null);
        if(args.length>0){
            // Independent Python qrcode generator's frame (synthetic, not a real secret).
            byte[] independent=Files.readAllBytes(Paths.get(args[0]));int side=(int)Math.sqrt(independent.length);ok(side*side==independent.length);
            assertCode(QrFrame.decode(independent,side,side));
        }
        System.out.println("PASS "+count+" QR parser, luminance and interoperability checks");
    }
}
