package com.lodoskent.lkqwen;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure Turkish clock parser, independently testable from Android. */
final class AlarmTime {
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    static int[] parse(String input){
        String s=input.toLowerCase(TR).replace('’','\'');
        Matcher m=Pattern.compile("(?<!\\d)(\\d{1,2})(?:(?:[:.]|\\s+)(\\d{2})|\\s+(buçuk|çeyrek))?(?!\\d)").matcher(s);
        int h=-1,t=0;
        if(m.find()){
            h=Integer.parseInt(m.group(1));if(m.group(2)!=null)t=Integer.parseInt(m.group(2));
            else if("buçuk".equals(m.group(3)))t=30;else if("çeyrek".equals(m.group(3)))t=15;
        }else{
            String[] words={"sıfır","bir","iki","üç","dört","beş","altı","yedi","sekiz","dokuz","on","on bir","on iki","on üç","on dört","on beş","on altı","on yedi","on sekiz","on dokuz","yirmi","yirmi bir","yirmi iki","yirmi üç"};
            for(int i=words.length-1;i>=0;i--){
                Matcher w=Pattern.compile("(?<![\\p{L}])"+(i==4?"(?:dört|dörd)":Pattern.quote(words[i]))+"(?:[' ]?(?:ya|ye|da|de|ta|te|a|e))?(?![\\p{L}])").matcher(s);
                if(w.find()){h=i;if(s.contains("buçuk"))t=30;else if(s.contains("çeyrek"))t=15;break;}
            }
        }
        if(h<0||h>23||t<0||t>59)return null;
        if((s.contains("akşam")||s.contains("öğleden sonra"))&&h>=1&&h<=11)h+=12;
        if(s.contains("sabah")&&h==12)h=0;
        return new int[]{h,t};
    }
}
