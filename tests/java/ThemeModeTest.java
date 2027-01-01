package com.pocketcommander.mobile;
final class ThemeModeTest {
    static int checks;
    static void ok(boolean v){if(!v)throw new AssertionError("check "+checks);checks++;}
    public static void main(String[] args){
        for(boolean systemDark:new boolean[]{false,true}){
            ok(ThemeMode.dark(ThemeMode.SYSTEM,systemDark)==systemDark);
            ok(!ThemeMode.dark(ThemeMode.LIGHT,systemDark));
            ok(ThemeMode.dark(ThemeMode.DARK,systemDark));
            ok(ThemeMode.dark("invalid",systemDark)==systemDark);
            ok(ThemeMode.dark(null,systemDark)==systemDark);
        }
        for(int i=0;i<3;i++)ok(ThemeMode.index(ThemeMode.modeAt(i))==i);
        ok(ThemeMode.SYSTEM.equals(ThemeMode.modeAt(-1)));
        ok(ThemeMode.SYSTEM.equals(ThemeMode.modeAt(3)));
        ok(ThemeMode.SYSTEM.equals(ThemeMode.normalize("LIGHT")));
        ok(PocketPalette.forDark(true)==PocketPalette.DARK);
        ok(PocketPalette.forDark(false)==PocketPalette.LIGHT);
        ok(PocketPalette.DARK.BG!=PocketPalette.LIGHT.BG);
        ok(PocketPalette.DARK.FG!=PocketPalette.LIGHT.FG);
        System.out.println("PASS "+checks+" theme choice and palette checks");
    }
}
