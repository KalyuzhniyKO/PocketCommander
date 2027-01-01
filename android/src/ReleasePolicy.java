package com.pocketcommander.mobile;
import org.json.*;
import java.net.URI;
final class ReleasePolicy {
    static final String REPO="KalyuzhniyKO/PocketCommander";
    static final long MAX_APK=64L*1024*1024;
    static final class Release {
        final String version,tag,name,sha256; final long size;
        Release(String version,String tag,String name,String sha256,long size){this.version=version;this.tag=tag;this.name=name;this.sha256=sha256;this.size=size;}
        String download(){return "https://github.com/"+REPO+"/releases/download/"+tag+"/"+name;}
    }
    static int[] semver(String value){
        if(value==null||!value.matches("(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})"))throw new IllegalArgumentException("invalid version");
        String[] p=value.split("\\.");return new int[]{Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2])};
    }
    static int compare(String a,String b){int[] x=semver(a),y=semver(b);for(int i=0;i<3;i++){if(x[i]!=y[i])return Integer.compare(x[i],y[i]);}return 0;}
    static Release choose(JSONObject root,String installed)throws Exception{
        if(root.optBoolean("draft",true)||root.optBoolean("prerelease",true))return null;
        String tag=root.getString("tag_name");if(!tag.startsWith("v"))throw new IllegalArgumentException("invalid release tag");
        String version=tag.substring(1);if(compare(version,installed)<=0)return null;
        String name="PocketCommander-"+version+".apk";JSONArray assets=root.getJSONArray("assets");Release r=null;
        for(int i=0;i<assets.length();i++){
            JSONObject a=assets.getJSONObject(i);if(!name.equals(a.optString("name")))continue;
            if(r!=null)throw new IllegalArgumentException("duplicate APK asset");
            long size=a.getLong("size");String digest=a.getString("digest");
            String url=a.getString("browser_download_url");
            if(!"uploaded".equals(a.optString("state"))||size<=0||size>MAX_APK||!digest.matches("sha256:[0-9a-f]{64}")||
               !url.equalsIgnoreCase("https://github.com/"+REPO+"/releases/download/"+tag+"/"+name))throw new IllegalArgumentException("invalid release asset");
            r=new Release(version,tag,name,digest.substring(7),size);
        }
        if(r==null)throw new IllegalArgumentException("missing signed-release APK");
        return r;
    }
    static boolean allowedRedirect(String address){
        try {URI u=new URI(address);String h=u.getHost();return "https".equals(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&("release-assets.githubusercontent.com".equals(h)||"objects.githubusercontent.com".equals(h));}
        catch(Exception e){return false;}
    }
}
