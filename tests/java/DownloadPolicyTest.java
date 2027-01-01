package com.pocketcommander.mobile;
import java.io.*;import java.nio.file.Files;
final class DownloadPolicyTest{
    static int count;static void ok(boolean v){if(!v)throw new AssertionError("check "+count);count++;}
    static void fail(InputStream in,long expected)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();try{DownloadPolicy.copy(in,out,expected);throw new AssertionError();}catch(IOException e){ok(out.size()<=Math.max(0,expected));}}
    public static void main(String[] args)throws Exception{
        ok(DownloadPolicy.allowed(0,DownloadPolicy.RESERVE_BYTES));ok(!DownloadPolicy.allowed(-1,Long.MAX_VALUE));ok(!DownloadPolicy.allowed(1,DownloadPolicy.RESERVE_BYTES));ok(!DownloadPolicy.allowed(DownloadPolicy.MAX_BYTES+1,Long.MAX_VALUE));ok(DownloadPolicy.allowed(DownloadPolicy.MAX_BYTES,Long.MAX_VALUE));ok(!DownloadPolicy.allowed(1,0));
        for(String s:new String[]{"../file","/file","a\\b",".","..","a:b"," name","end ","file\u202Etxt.exe","a\n",null})ok(!DownloadPolicy.safeName(s));ok(DownloadPolicy.safeName("Документ 1.txt"));
        ByteArrayOutputStream out=new ByteArrayOutputStream();ok(DownloadPolicy.copy(new ByteArrayInputStream(new byte[]{1,2,3}),out,3)==3);ok(out.size()==3);ok(DownloadPolicy.copy(new ByteArrayInputStream(new byte[0]),new ByteArrayOutputStream(),0)==0);
        fail(new ByteArrayInputStream(new byte[]{1,2,3}),2);fail(new ByteArrayInputStream(new byte[]{1,2}),3);fail(new ByteArrayInputStream(new byte[0]),-1);fail(new InputStream(){public int read(){return 0;}public int read(byte[] b){return 0;}},1);
        File folder=Files.createTempDirectory("pocket-download-test").toFile();ok(DownloadPolicy.localTarget(folder,"ok.txt").getParentFile().equals(folder));try{DownloadPolicy.localTarget(folder,"../escape");throw new AssertionError();}catch(IOException e){count++;}Files.delete(folder.toPath());System.out.println("PASS "+count+" SMB download protection checks");
    }
}
