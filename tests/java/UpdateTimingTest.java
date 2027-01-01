package com.pocketcommander.mobile;
final class UpdateTimingTest{
 static int count;
 static void ok(boolean v){if(!v)throw new AssertionError("check "+count);count++;}
 public static void main(String[] args){UpdateTiming t=new UpdateTiming();ok(t.due(0,true,false,false));ok(!t.due(0,true,false,true));t.mark(10_000);ok(!t.due(10_001,true,false,false));ok(!t.due(11_999,true,true,false));ok(t.due(12_000,true,true,false));ok(!t.due(69_999,true,false,false));ok(t.due(70_000,true,false,false));ok(!t.due(309_999,false,false,false));ok(t.due(310_000,false,false,false));ok(new UpdateTiming().due(230_000,true,false,false));ok(t.due(10,true,false,false));System.out.println("PASS "+count+" update timing checks");}
}
