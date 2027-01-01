package com.pocketcommander.mobile;
import java.util.*;
final class SmbDirectoryLimitTest{
 static int n;static void ok(boolean v){if(!v)throw new AssertionError("check "+n);n++;}
 static class Endless implements Iterator<Integer>{int next;public boolean hasNext(){return true;}public Integer next(){return ++next;}}
 public static void main(String[] args)throws Exception{
  Endless a=new Endless();SmbDirectoryLimit.Result<Integer> x=SmbDirectoryLimit.collect(a,v->true);ok(x.truncated);ok(x.items.size()==500);ok(a.next==500);
  Endless b=new Endless();x=SmbDirectoryLimit.collect(b,v->false);ok(x.truncated);ok(x.items.isEmpty());ok(b.next==2048);
  x=SmbDirectoryLimit.collect(Arrays.asList(1,2,3).iterator(),v->v>1);ok(!x.truncated);ok(x.items.equals(Arrays.asList(2,3)));
  System.out.println("PASS "+n+" directory-limit checks");
 }
}
