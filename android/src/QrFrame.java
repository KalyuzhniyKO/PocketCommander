package com.pocketcommander.mobile;

import java.nio.ByteBuffer;
import java.util.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

/** Pure decoder; processes only a bounded luminance frame in memory. */
final class QrFrame {
    static byte[] luminance(ByteBuffer plane,int stride,int pixel,int left,int top,int width,int height){
        if(width<1||height<1||width>1920||height>1920||left<0||top<0||stride<1||pixel<1||pixel>4)throw new IllegalArgumentException();
        long last=(long)plane.position()+((long)top+height-1)*stride+((long)left+width-1)*pixel;
        if(last>=plane.limit()||((long)left+width-1)*pixel>=stride)throw new IllegalArgumentException();
        byte[] out=new byte[width*height];ByteBuffer source=plane.duplicate();
        int base=source.position();
        for(int y=0;y<height;y++){
            int at=base+(top+y)*stride+left*pixel;
            if(pixel==1){source.position(at);source.get(out,y*width,width);}
            else for(int x=0;x<width;x++)out[y*width+x]=source.get(at+x*pixel);
        }
        return out;
    }
    static String decode(byte[] y,int width,int height){
        if(width<1||height<1||width>1920||height>1920||y.length!=width*height)return null;
        try{
            PlanarYUVLuminanceSource source=new PlanarYUVLuminanceSource(y,width,height,0,0,width,height,false);
            Map<DecodeHintType,Object> hints=new EnumMap<>(DecodeHintType.class);hints.put(DecodeHintType.TRY_HARDER,Boolean.TRUE);
            Result result=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source)),hints);
            String text=result.getText();return text!=null&&text.length()<=PairingCode.MAX?text:null;
        }catch(ReaderException|RuntimeException e){return null;}
    }
}
