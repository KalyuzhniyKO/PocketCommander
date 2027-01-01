package com.pocketcommander.mobile;
import org.json.*;
public class ReleasePolicyTest{
 static int count=0;
 static void ok(boolean v){if(!v)throw new AssertionError();count++;}
 static void bad(JSONObject fixture){try{ReleasePolicy.choose(fixture,"0.1.1");throw new AssertionError("expected rejection");}catch(IllegalArgumentException e){count++;}catch(Exception e){count++;}}
 static JSONObject fixture(String version)throws Exception{
  String tag="v"+version,name="PocketCommander-"+version+".apk";
  return new JSONObject().put("draft",false).put("prerelease",false).put("tag_name",tag).put("assets",new JSONArray().put(new JSONObject().put("name",name).put("state","uploaded").put("size",2507151).put("digest","sha256:"+"a".repeat(64)).put("browser_download_url","https://github.com/"+ReleasePolicy.REPO+"/releases/download/"+tag+"/"+name)));
 }
 static JSONObject asset(JSONObject f){return f.getJSONArray("assets").getJSONObject(0);}
 public static void main(String[] args)throws Exception{
  ok(ReleasePolicy.compare("0.1.10","0.1.2")>0);
  ok(ReleasePolicy.compare("1.0.0","0.99.99")>0);
  ok(ReleasePolicy.choose(fixture("0.1.2"),"0.1.1").version.equals("0.1.2"));
  ok(ReleasePolicy.choose(fixture("0.1.1"),"0.1.1")==null);
  ok(ReleasePolicy.choose(fixture("0.1.0"),"0.1.1")==null);
  ok(ReleasePolicy.choose(fixture("0.1.2").put("draft",true),"0.1.1")==null);
  ok(ReleasePolicy.choose(fixture("0.1.2").put("prerelease",true),"0.1.1")==null);
  bad(fixture("0.1.2").put("tag_name","v0.1.2-beta"));
  JSONObject f=fixture("0.1.2");asset(f).put("digest","sha256:wrong");bad(f);
  f=fixture("0.1.2");asset(f).remove("digest");bad(f);
  f=fixture("0.1.2");asset(f).put("size",ReleasePolicy.MAX_APK+1);bad(f);
  f=fixture("0.1.2");asset(f).put("browser_download_url","https://evil.example/test.apk");bad(f);
  f=fixture("0.1.2");f.getJSONArray("assets").put(asset(f));bad(f);
  ok(ReleasePolicy.allowedRedirect("https://release-assets.githubusercontent.com/example"));
  ok(ReleasePolicy.allowedRedirect("https://objects.githubusercontent.com/example"));
  ok(!ReleasePolicy.allowedRedirect("http://release-assets.githubusercontent.com/example"));
  ok(!ReleasePolicy.allowedRedirect("https://release-assets.githubusercontent.com.evil.test/example"));
  ok(!ReleasePolicy.allowedRedirect("https://user@release-assets.githubusercontent.com/example"));
  ok(!ReleasePolicy.allowedRedirect("https://release-assets.githubusercontent.com:444/example"));
  System.out.println("PASS "+count+" release policy checks");
 }
}
