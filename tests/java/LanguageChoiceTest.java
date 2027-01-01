package com.pocketcommander.mobile;
import java.util.Locale;
final class LanguageChoiceTest {
    static int count;
    static void ok(boolean v){if(!v)throw new AssertionError("check "+count);count++;}
    public static void main(String[] args){
        ok(LanguageChoice.normalize(null).equals("ru"));ok(LanguageChoice.normalize("fr").equals("ru"));ok(LanguageChoice.index("bad")==1);
        Locale[] phone={Locale.forLanguageTag("de-DE"),Locale.forLanguageTag("en-US")};
        for(String code:new String[]{"ru","uk","en","de"}){ok(LanguageChoice.resolve(code,phone).equals(code));ok(LanguageChoice.CODES[LanguageChoice.index(code)].equals(code));}
        ok(LanguageChoice.resolve("system",phone).equals("de"));ok(LanguageChoice.resolve("system",new Locale[]{Locale.forLanguageTag("fr-FR"),Locale.forLanguageTag("uk-UA")}).equals("uk"));
        ok(LanguageChoice.resolve("system",new Locale[]{Locale.forLanguageTag("es-ES")}).equals("ru"));ok(LanguageChoice.resolve("system",new Locale[]{null,Locale.ENGLISH}).equals("en"));ok(LanguageChoice.resolve("system",new Locale[0]).equals("ru"));ok(LanguageChoice.resolve("system",null).equals("ru"));ok(LanguageChoice.index("system")==0);
        System.out.println("PASS "+count+" language policy checks");
    }
}
