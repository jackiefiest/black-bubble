package app.blackbubble.reader;

import android.app.LocaleManager;
import android.content.Context;
import android.os.LocaleList;
import java.util.Locale;
import java.util.StringJoiner;

/** Localize the notice without changing Android's default locale for the speech request. */
final class SpeechText {
    private static final Locale FILIPINO=Locale.forLanguageTag("fil");
    private static int language(Context c){
        LocaleManager manager=c.getSystemService(LocaleManager.class);
        LocaleList preferred=manager==null?LocaleList.getDefault():manager.getApplicationLocales();
        if(preferred.isEmpty() && manager!=null)preferred=manager.getSystemLocales();
        for(int i=0;i<preferred.size();i++){
            String lang=preferred.get(i).getLanguage();
            if("en".equals(lang))return 0;
            if("fil".equals(lang) || "tl".equals(lang))return 1;
        }
        return -1;
    }
    static String get(Context c,int resource){return get(c,resource,Locale.getDefault().toLanguageTag());}
    static String get(Context c,int resource,String tag){
        return line(c,language(c)==1?1:0,tag,resource);
    }
    static String stopPart(Context c,int resource,boolean localized){
        return localized?get(c,resource):line(c,0,null,resource);
    }
    static String choice(Context c,String tag,int... resources){
        int lang=language(c);
        if(lang<0)return line(c,0,tag,resources)+(resources.length>1?"\n\n\n":"\n\n")+line(c,1,tag,resources);
        return line(c,lang,tag,resources);
    }
    private static String line(Context c,int lang,String tag,int... resources){
        Locale display=lang==1?FILIPINO:Locale.ENGLISH;
        StringJoiner words=new StringJoiner("\n\n");
        for(int id:resources)words.add(c.getResources().getStringArray(id)[lang]);
        Locale requested=tag==null?Locale.getDefault():Locale.forLanguageTag(tag);
        return words.toString().replace("%1$s",requested.getDisplayName(display));
    }
}
