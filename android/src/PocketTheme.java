package com.pocketcommander.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

/** A separate, non-secret preference; existing device, updater and SMB data are untouched. */
final class PocketTheme {
    private static final String PREFS="theme_settings_v1", KEY="mode";
    private PocketTheme(){}
    static String mode(Context context){
        try{return ThemeMode.normalize(context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(KEY,ThemeMode.SYSTEM));}
        catch(ClassCastException invalid){return ThemeMode.SYSTEM;}
    }
    static boolean save(Context context,String mode){
        return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString(KEY,ThemeMode.normalize(mode)).commit();
    }
    static boolean dark(Context context){
        boolean systemDark=(context.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        return ThemeMode.dark(mode(context),systemDark);
    }
    static void apply(Activity activity){
        boolean dark=dark(activity);
        // The direct aapt2 build does not generate an R.java before Java compilation.
        int style=activity.getResources().getIdentifier(dark?"PocketDarkTheme":"PocketLightTheme","style",activity.getPackageName());
        activity.setTheme(style!=0?style:(dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar));
    }
}
