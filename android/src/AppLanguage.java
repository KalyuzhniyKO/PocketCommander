package com.pocketcommander.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.LocaleList;
import android.widget.Toast;
import java.util.Locale;

/** Application-only language preference. Never changes the phone's global locale. */
final class AppLanguage {
    private static final String PREFS="app_language_v1",KEY="choice";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    static String selected(Context c){return LanguageChoice.normalize(prefs(c).getString(KEY,LanguageChoice.DEFAULT));}
    static Context wrap(Context c){
        LocaleList system=Resources.getSystem().getConfiguration().getLocales();Locale[] available=new Locale[system.size()];
        for(int i=0;i<available.length;i++)available[i]=system.get(i);
        Locale locale=Locale.forLanguageTag(LanguageChoice.resolve(selected(c),available));
        Configuration config=new Configuration(c.getResources().getConfiguration());config.setLocales(new LocaleList(locale));config.setLayoutDirection(locale);
        return c.createConfigurationContext(config);
    }
    static void show(Activity a){
        int checked=LanguageChoice.index(selected(a));
        int[] labels={R.string.system_choice,R.string.language_ru,R.string.language_uk,R.string.language_en,R.string.language_de};
        String[] options=new String[labels.length];for(int i=0;i<labels.length;i++)options[i]=a.getString(labels[i]);
        new AlertDialog.Builder(a).setTitle(R.string.language).setSingleChoiceItems(options,checked,(dialog,which)->{
            String next=LanguageChoice.CODES[which];dialog.dismiss();if(next.equals(selected(a)))return;
            if(prefs(a).edit().putString(KEY,next).commit())a.recreate();else Toast.makeText(a,R.string.settings_save_failed,Toast.LENGTH_LONG).show();
        }).setNegativeButton(R.string.close,null).show();
    }
    private AppLanguage(){}
}
