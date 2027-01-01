package com.pocketcommander.mobile;
import java.io.*;import java.nio.file.*;import java.util.Arrays;
final class UpdateStageTest{
    static int count;static void ok(boolean v){if(!v)throw new AssertionError("check "+count);count++;}
    static String sha(char c){char[] x=new char[64];Arrays.fill(x,c);return new String(x);}
    public static void main(String[] args)throws Exception{
        String a=sha('a'),b=sha('b');String n=UpdateStage.name("0.1.8",a);ok(UpdateStage.nameFromPath("/"+n).equals(n));
        for(String path:new String[]{null,"/update.apk","/../"+n,"/%2e%2e/"+n,"/%75pdate-0.1.8-"+a+".apk","/"+n+"/","/update-part-x.apk","/update-0.1.8-"+a+".apk?x","//"+n,"/update-01.1.8-"+a+".apk"})ok(UpdateStage.nameFromPath(path)==null);
        File root=Files.createTempDirectory("pocket-stage-fixture").toFile();File dir=UpdateStage.dir(root);File orphan=File.createTempFile("update-part-",".apk",dir);UpdateStage.pruneOrphans(dir);ok(!orphan.exists());File f1=UpdateStage.file(dir,UpdateStage.name("0.1.8",a)),f2=UpdateStage.file(dir,UpdateStage.name("0.1.9",b));File tmp1=File.createTempFile("update-part-",".apk",dir),tmp2=File.createTempFile("update-part-",".apk",dir);Files.write(tmp1.toPath(),new byte[]{1});Files.write(tmp2.toPath(),new byte[]{2});
        UpdateStage.publish(tmp1,f1);UpdateStage.publish(tmp2,f2);ok(Files.readAllBytes(f1.toPath())[0]==1);ok(Files.readAllBytes(f2.toPath())[0]==2);ok(!f1.equals(f2));
        for(int i=10;i<12;i++)Files.write(UpdateStage.file(dir,UpdateStage.name("0.1."+i,a)).toPath(),new byte[]{3});
        try{UpdateStage.checkCapacity(dir,UpdateStage.file(dir,UpdateStage.name("0.1.12",a)));throw new AssertionError();}catch(IOException e){count++;}UpdateStage.checkCapacity(dir,f1);ok(true);
        UpdateStage.pruneInstalled(dir,"0.1.8");ok(!f1.exists()&&f2.exists());UpdateStage.checkCapacity(dir,UpdateStage.file(dir,UpdateStage.name("0.1.12",a)));ok(true);
        for(File f:dir.listFiles())Files.delete(f.toPath());Files.delete(dir.toPath());Files.delete(root.toPath());
        System.out.println("PASS "+count+" immutable update-stage checks");
    }
}
