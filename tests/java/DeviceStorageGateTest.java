package com.pocketcommander.mobile;
public final class DeviceStorageGateTest {
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("case "+checks);checks++;}
    public static void main(String[] args){
        DeviceStorageGate g=new DeviceStorageGate();
        check(!g.mayWrite("unreadable-ciphertext"));check(!g.mayCreateKey());
        g.block();check(!g.mayWrite("unreadable-ciphertext"));check(!g.mayWrite(null));
        g.loaded(null); check(g.mayWrite(null));check(g.mayCreateKey());check(!g.mayWrite("newer"));
        g.saved("encrypted-1");check(g.mayWrite("encrypted-1"));check(!g.mayWrite(null));check(!g.mayCreateKey());
        g.loaded("readable-old");check(g.mayWrite("readable-old"));check(!g.mayWrite("changed-by-other-activity"));
        g.block();check(!g.readable());check(!g.mayWrite("readable-old"));check(!g.mayCreateKey());
        System.out.println(checks+" device storage gate checks passed");
    }
}
