package com.pocketcommander.mobile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Content-addressed, version-specific APK staging. Never serve an in-progress download. */
final class UpdateStage {
    private static final String V="(?:0|[1-9][0-9]{0,5})\\.(?:0|[1-9][0-9]{0,5})\\.(?:0|[1-9][0-9]{0,5})";
    private static final Pattern NAME=Pattern.compile("update-("+V+")-([a-f0-9]{64})\\.apk");
    static final int MAX_STAGED=4;
    private UpdateStage(){}
    static String name(String version,String sha){String n="update-"+version+"-"+sha+".apk";if(!NAME.matcher(n).matches())throw new IllegalArgumentException("invalid staged identity");return n;}
    static String path(String version,String sha){return "/"+name(version,sha);}
    static String nameFromPath(String encodedPath){if(encodedPath==null||!encodedPath.startsWith("/"))return null;String n=encodedPath.substring(1);return NAME.matcher(n).matches()?n:null;}
    static File dir(File appFiles)throws IOException{
        File d=new File(appFiles,"verified-updates");if(!d.exists()&&!d.mkdirs()&&!d.isDirectory())throw new IOException("cannot create APK stage");
        File canonical=d.getCanonicalFile();if(!canonical.isDirectory()||!appFiles.getCanonicalFile().equals(canonical.getParentFile())||!canonical.getName().equals("verified-updates"))throw new IOException("invalid stage directory");return canonical;
    }
    static File file(File dir,String n)throws IOException{
        if(n==null||!NAME.matcher(n).matches())throw new IOException("invalid staged file");File f=new File(dir,n);
        File canonical=f.getCanonicalFile();if(!dir.getCanonicalFile().equals(canonical.getParentFile())||!canonical.getName().equals(n))throw new IOException("invalid staged path");return canonical;
    }
    static void pruneOrphans(File dir)throws IOException{File[] entries=dir.listFiles();if(entries==null)throw new IOException("APK stage unavailable");for(File f:entries)if(f.getName().matches("update-part-[0-9]+\\.apk")&&f.isFile()&&f.getCanonicalFile().equals(f.getAbsoluteFile()))Files.deleteIfExists(f.toPath());}
    static void pruneInstalled(File dir,String installed)throws IOException{
        File[] entries=dir.listFiles();if(entries==null)throw new IOException("APK stage unavailable");
        for(File f:entries){Matcher m=NAME.matcher(f.getName());if(m.matches()&&f.isFile()&&f.getCanonicalFile().equals(f.getAbsoluteFile())&&ReleasePolicy.compare(m.group(1),installed)<=0)Files.deleteIfExists(f.toPath());}
    }
    static void checkCapacity(File dir,File dest)throws IOException{
        File[] entries=dir.listFiles();if(entries==null)throw new IOException("APK stage unavailable");int count=0;
        for(File f:entries)if(NAME.matcher(f.getName()).matches())count++;
        if(!dest.exists()&&count>=MAX_STAGED)throw new IOException("APK stage full");
    }
    /** Caller must have checked content hash and APK signer, and hold the process-wide staging lock. */
    static void publish(File temporary,File target)throws IOException{Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
}
