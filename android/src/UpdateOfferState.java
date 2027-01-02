package com.pocketcommander.mobile;
/** UI-thread state: only a displayed dialog suppresses another automatic offer. */
final class UpdateOfferState {
    static final class Ready { final String version,sha; Ready(String v,String h){version=v;sha=h;} }
    private Ready pending,shown;
    private static boolean matches(Ready r,String version,String sha){return r!=null&&r.version.equals(version)&&r.sha.equals(sha);}
    boolean wasShown(String version,String sha){return matches(shown,version,sha);}
    void shown(String version,String sha){shown=new Ready(version,sha);if(matches(pending,version,sha))pending=null;}
    void defer(String version,String sha){if(!wasShown(version,sha))pending=new Ready(version,sha);}
    Ready resume(){Ready r=pending;pending=null;return r!=null&&!wasShown(r.version,r.sha)?r:null;}
}
