package tw.stickerheart.verification;

import java.util.*;

/** Fail closed: only an installed Taiwan Mandarin model, never a remote recognizer or fabricated text. */
final class CreativeDictationPolicy {
    static final String LANGUAGE="zh-TW";
    private CreativeDictationPolicy(){}
    static boolean installedTaiwanModel(List<String> installed,List<String> online){
        if(installed==null||online==null||!online.isEmpty())return false;
        for(String value:installed){
            if(value==null)continue;
            Locale locale=Locale.forLanguageTag(value.replace('_','-'));
            String language=locale.getLanguage(),script=locale.getScript();
            if(("zh".equals(language)||"cmn".equals(language))&&"TW".equals(locale.getCountry())&&
                (script.isEmpty()||"Hant".equals(script)))return true;
        }
        return false;
    }
    static String appendPrimary(String existing,List<String> hypotheses){
        if(existing==null||hypotheses==null||hypotheses.isEmpty()||hypotheses.get(0)==null)
            throw new IllegalArgumentException("no final recognition");
        String primary=hypotheses.get(0);
        if(primary.trim().isEmpty())throw new IllegalArgumentException("empty recognition");
        return CreativeTextDraft.merge(existing,primary);
    }
}
