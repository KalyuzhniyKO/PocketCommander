package com.pocketcommander.mobile;
import org.json.*;
public final class DiskMetricsTest {
    private static int count;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+count);count++;}
    static JSONObject vol(String name,long used,long total)throws Exception{
        return new JSONObject().put("mount",name).put("used",used).put("total",total);
    }
    static JSONObject data(JSONArray rows,boolean partial)throws Exception{return new JSONObject().put("disks",rows).put("disks_partial",partial);}
    public static void main(String[] args)throws Exception{
        DiskMetrics legacy=DiskMetrics.parse(new JSONObject().put("disk_total",100));
        check(legacy.legacy);check(legacy.volumes.isEmpty());
        JSONArray all=new JSONArray();for(char c='C';c<='F';c++)all.put(vol(c+":",20,50));
        DiskMetrics good=DiskMetrics.parse(data(all,false));check(!good.legacy);check(!good.partial);check(good.volumes.size()==4);check(good.volumes.get(0).mount.equals("C:"));check(good.volumes.get(3).total==50);
        JSONArray bad=new JSONArray().put(vol("C:",20,50)).put(vol("C:",21,50)).put(vol("bad\u202e",20,50)).put(vol("bad\n",20,50)).put(vol("D:",51,50)).put(new JSONObject().put("mount","E:").put("used","20").put("total",50));
        DiskMetrics invalid=DiskMetrics.parse(data(bad,false));check(invalid.partial);check(invalid.volumes.size()==1);
        DiskMetrics missing=DiskMetrics.parse(new JSONObject().put("disks",new JSONObject()));check(missing.partial);check(!missing.legacy);
        JSONArray many=new JSONArray();for(int i=0;i<40;i++)many.put(vol("/mnt/"+i,1,50));
        DiskMetrics limited=DiskMetrics.parse(data(many,false));check(limited.partial);check(limited.volumes.size()==32);
        check(DiskMetrics.parse(data(new JSONArray().put(vol("C:",1,50)),true)).partial);
        JSONObject windows=new JSONObject().put("os","Windows").put("windows_disk_count",4);
        check(DiskMetrics.windowsDiskCount(windows)==4);
        check(DiskMetrics.windowsDiskCount(new JSONObject().put("os","Linux").put("windows_disk_count",4))==null);
        check(DiskMetrics.windowsDiskCount(new JSONObject().put("os","Windows").put("windows_disk_count","4"))==null);
        check(DiskMetrics.windowsDiskCount(new JSONObject().put("os","Windows").put("windows_disk_count",257))==null);
        check(DiskMetrics.windowsDiskCount(new JSONObject().put("os","Windows"))==null);
        System.out.println(count+" disk metrics checks passed");
    }
}
