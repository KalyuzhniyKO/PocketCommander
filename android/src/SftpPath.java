package com.pocketcommander.mobile;

import java.nio.charset.StandardCharsets;

final class SftpPath {
    private static final int MAX_PATH=4096;
    static boolean name(String value){
        return value!=null&&!value.isEmpty()&&value.length()<=255&&!value.equals(".")&&!value.equals("..")&&!value.contains("/")&&
            value.chars().noneMatch(c->Character.isISOControl(c)||c==0xfffd||Character.getType(c)==Character.FORMAT)&&
            new String(value.getBytes(StandardCharsets.UTF_8),StandardCharsets.UTF_8).equals(value);
    }
    static String checked(String path){
        if(path==null||!path.startsWith("/")||path.length()>MAX_PATH||path.getBytes(StandardCharsets.UTF_8).length>MAX_PATH)throw new IllegalArgumentException("Invalid remote path");
        if(path.equals("/"))return path;
        for(String entry:path.substring(1).split("/",-1))if(!name(entry))throw new IllegalArgumentException("Invalid remote path");
        return path;
    }
    static String join(String parent,String child){checked(parent);if(!name(child))throw new IllegalArgumentException("Invalid remote name");return checked(parent+(parent.equals("/")?"":"/")+child);}
    static String parent(String path){checked(path);if(path.equals("/"))return path;int i=path.lastIndexOf('/');return i==0?"/":path.substring(0,i);}
    // JSch glob_remote and ls unquote literals. Do not pass untreated server names as glob patterns.
    static String literal(String path){return checked(path).replace("\\","\\\\").replace("*","\\*").replace("?","\\?");}
}
