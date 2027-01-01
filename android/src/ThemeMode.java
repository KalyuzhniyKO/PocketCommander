package com.pocketcommander.mobile;

/** Stable, non-localized preference values; defaults to Android's current appearance. */
final class ThemeMode {
    static final String SYSTEM="system", LIGHT="light", DARK="dark";
    private ThemeMode(){}
    static String normalize(String mode){return LIGHT.equals(mode)?LIGHT:DARK.equals(mode)?DARK:SYSTEM;}
    static boolean dark(String mode,boolean systemDark){
        String value=normalize(mode);
        return DARK.equals(value)||(SYSTEM.equals(value)&&systemDark);
    }
    static int index(String mode){return LIGHT.equals(mode)?1:DARK.equals(mode)?2:0;}
    static String modeAt(int index){return index==1?LIGHT:index==2?DARK:SYSTEM;}
}
