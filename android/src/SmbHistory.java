package com.pocketcommander.mobile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Local SMB bookmarks. The model intentionally has no credentials or remote path fields. */
final class SmbHistory {
    static final int LIMIT=12;
    static final class Target {
        final String host, share;
        Target(String host,String share) {
            if(!validHost(host)||!validShare(share)||!share.equals(share.trim())) throw new IllegalArgumentException("Invalid SMB target");
            this.host=host;this.share=share;
        }
        boolean same(Target other){return other!=null&&host.equals(other.host)&&share.toLowerCase(Locale.ROOT).equals(other.share.toLowerCase(Locale.ROOT));}
        String title(){return "//"+host+"/"+share;}
    }
    private final ArrayList<Target> favorites=new ArrayList<>(), recent=new ArrayList<>();
    static boolean validHost(String raw){
        if(raw==null||!raw.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return false;
        String[] s=raw.split("\\.");int[] a=new int[4];
        for(int i=0;i<4;i++){a[i]=Integer.parseInt(s[i]);if(a[i]>255||!Integer.toString(a[i]).equals(s[i]))return false;}
        return a[0]==127||a[0]==10||a[0]==192&&a[1]==168||a[0]==172&&a[1]>=16&&a[1]<=31||a[0]==100&&a[1]>=64&&a[1]<=127;
    }
    static boolean validShare(String s){return s!=null&&!s.trim().isEmpty()&&s.length()<=255&&!s.equals(".")&&!s.equals("..")&&!s.contains("/")&&!s.contains("\\")&&!s.contains(":")&&s.chars().noneMatch(Character::isISOControl);}
    List<Target> favorites(){return Collections.unmodifiableList(new ArrayList<>(favorites));}
    List<Target> recent(){return Collections.unmodifiableList(new ArrayList<>(recent));}
    boolean isFavorite(Target t){return contains(favorites,t);}
    static boolean contains(List<Target> list,Target t){for(Target x:list)if(x.same(t))return true;return false;}
    void recordSuccess(Target t){recent.removeIf(x->x.same(t));recent.add(0,t);while(recent.size()>LIMIT)recent.remove(recent.size()-1);}
    boolean setFavorite(Target t,boolean enabled){
        if(!enabled){favorites.removeIf(x->x.same(t));return true;}
        if(contains(favorites,t))return true;
        if(favorites.size()>=LIMIT)return false;
        favorites.add(0,t);return true;
    }
    void remove(Target t){favorites.removeIf(x->x.same(t));recent.removeIf(x->x.same(t));}
    static SmbHistory decode(String stored){
        SmbHistory h=new SmbHistory();
        if(stored==null||stored.length()>50000)return h;
        for(String line:stored.split("\n")){
            String[] parts=line.split("\t",-1);
            if(parts.length!=3||(!parts[0].equals("F")&&!parts[0].equals("R")))continue;
            List<Target> dest=parts[0].equals("F")?h.favorites:h.recent;
            if(dest.size()>=LIMIT||parts[2].length()>2048)continue;
            try{Target t=new Target(parts[1],new String(Base64.getDecoder().decode(parts[2]),StandardCharsets.UTF_8));if(!contains(dest,t))dest.add(t);}catch(IllegalArgumentException ignored){}
        }
        return h;
    }
    String encode(){StringBuilder out=new StringBuilder();append(out,"F",favorites);append(out,"R",recent);return out.toString();}
    private static void append(StringBuilder out,String kind,List<Target> targets){for(Target t:targets)out.append(kind).append('\t').append(t.host).append('\t').append(Base64.getEncoder().encodeToString(t.share.getBytes(StandardCharsets.UTF_8))).append('\n');}
}
