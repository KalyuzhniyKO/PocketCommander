package com.pocketcommander.mobile;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
/** Never eagerly materialize an untrusted server's entire directory. */
final class SmbDirectoryLimit{
    static final int ITEMS=500,RAW=2048;
    static final class Result<T>{final List<T> items;final boolean truncated;Result(List<T> items,boolean truncated){this.items=items;this.truncated=truncated;}}
    static <T>Result<T> collect(Iterator<T> it,Predicate<T> valid)throws IOException{
        ArrayList<T> items=new ArrayList<>();long started=System.nanoTime();
        for(int n=0;n<RAW&&items.size()<ITEMS;n++){if(Thread.currentThread().isInterrupted()||System.nanoTime()-started>TimeUnit.SECONDS.toNanos(30))throw new InterruptedIOException();if(!it.hasNext())return new Result<>(items,false);T entry=it.next();if(valid.test(entry))items.add(entry);}
        return new Result<>(items,true);
    }
}
