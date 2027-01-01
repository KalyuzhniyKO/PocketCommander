package com.pocketcommander.mobile;

import java.util.Locale;

/** Pure locale policy: preserve the previous Russian UI unless explicitly changed. */
final class LanguageChoice {
    static final String DEFAULT="ru",SYSTEM="system";
    static final String[] CODES={SYSTEM,"ru","uk","en","de"};
    static boolean supported(String code){for(String v:CODES)if(v.equals(code))return true;return false;}
    static String normalize(String code){return supported(code)?code:DEFAULT;}
    static String resolve(String selected,Locale[] device){
        String choice=normalize(selected);if(!SYSTEM.equals(choice))return choice;
        if(device!=null)for(Locale locale:device)if(locale!=null){String lang=locale.getLanguage();if(supported(lang)&&!SYSTEM.equals(lang))return lang;}
        return DEFAULT;
    }
    static int index(String code){for(int i=0;i<CODES.length;i++)if(CODES[i].equals(normalize(code)))return i;return 1;}
    private LanguageChoice(){}
}
