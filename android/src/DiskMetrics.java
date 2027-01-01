package com.pocketcommander.mobile;
import java.util.*;
import org.json.*;

/** Validates optional mounted-volume status from a newer agent. */
final class DiskMetrics {
    static final int LIMIT=32;
    static final class Volume {
        final String mount;
        final long used, total;
        Volume(String mount,long used,long total){this.mount=mount;this.used=used;this.total=total;}
    }
    final boolean legacy, partial;
    final List<Volume> volumes;
    private DiskMetrics(boolean legacy,boolean partial,List<Volume> volumes){
        this.legacy=legacy;this.partial=partial;this.volumes=Collections.unmodifiableList(volumes);
    }
    static DiskMetrics parse(JSONObject data){
        List<Volume> rows=new ArrayList<>();Set<String> seen=new HashSet<>();
        if(!data.has("disks"))return new DiskMetrics(true,false,rows);
        JSONArray disks=data.optJSONArray("disks");
        boolean partial=!Boolean.FALSE.equals(data.opt("disks_partial"));
        if(disks==null)return new DiskMetrics(false,true,rows);
        if(disks.length()>LIMIT)partial=true;
        for(int i=0;i<Math.min(disks.length(),LIMIT);i++){
            JSONObject row=disks.optJSONObject(i);
            if(row==null){partial=true;continue;}
            Object raw=row.opt("mount");String name=raw instanceof String?(String)raw:"";
            long used=whole(row.opt("used")),total=whole(row.opt("total"));
            if(name.length()==0||name.length()>256||name.chars().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)||
                    used<0||total<=0||used>total||!seen.add(name)){partial=true;continue;}
            rows.add(new Volume(name,used,total));
        }
        return new DiskMetrics(false,partial,rows);
    }
    static Integer windowsDiskCount(JSONObject data){
        if(!"Windows".equalsIgnoreCase(data.optString("os")))return null;
        long n=whole(data.opt("windows_disk_count"));
        return n>=0&&n<=256?(int)n:null;
    }
    private static long whole(Object n){
        return n instanceof Integer||n instanceof Long?((Number)n).longValue():-1;
    }
}
