package com.pocketcommander.mobile;

/** Immutable per-screen tokens. Never mutate a global palette while another screen is alive. */
final class PocketPalette {
    static final PocketPalette DARK=new PocketPalette(
        0xff17181b,0xff222326,0xff2c2d30,0xff484b50,0xfff4f5f7,0xffb6b9c1,0xff91c8ff,0xff102438,0xffffd58a,0xffffb1b5);
    static final PocketPalette LIGHT=new PocketPalette(
        0xfff4f5f7,0xffffffff,0xffedeef1,0xffb5bcc7,0xff202124,0xff50555f,0xff125bb4,0xffffffff,0xff785000,0xffaa2630);
    final int BG,CARD,SURFACE,BORDER,FG,MUTED,ACCENT,INK,WARNING,DANGER;
    private PocketPalette(int bg,int card,int surface,int border,int fg,int muted,int accent,int ink,int warning,int danger){
        BG=bg;CARD=card;SURFACE=surface;BORDER=border;FG=fg;MUTED=muted;ACCENT=accent;INK=ink;WARNING=warning;DANGER=danger;
    }
    static PocketPalette forDark(boolean dark){return dark?DARK:LIGHT;}
}
