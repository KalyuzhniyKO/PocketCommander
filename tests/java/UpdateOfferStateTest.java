package com.pocketcommander.mobile;
final class UpdateOfferStateTest {
    static int count;
    static void ok(boolean b){if(!b)throw new AssertionError("check "+count);count++;}
    public static void main(String[] args){
        UpdateOfferState s=new UpdateOfferState();ok(!s.wasShown("0.1.15","a"));ok(s.resume()==null);
        s.defer("0.1.15","a");ok(!s.wasShown("0.1.15","a"));UpdateOfferState.Ready r=s.resume();ok(r!=null&&r.version.equals("0.1.15")&&r.sha.equals("a"));ok(s.resume()==null);
        s.shown(r.version,r.sha);ok(s.wasShown("0.1.15","a"));s.defer("0.1.15","a");ok(s.resume()==null);ok(!s.wasShown("0.1.15","b"));
        s.defer("0.1.16","b");r=s.resume();ok(r!=null&&r.version.equals("0.1.16"));s.shown(r.version,r.sha);ok(!s.wasShown("0.1.15","a"));ok(s.wasShown("0.1.16","b"));ok(!new UpdateOfferState().wasShown("0.1.16","b"));
        System.out.println("PASS "+count+" update offer checks");
    }
}
