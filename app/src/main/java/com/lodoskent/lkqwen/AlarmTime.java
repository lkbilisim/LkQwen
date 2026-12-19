package com.lodoskent.lkqwen;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Strict Turkish clock/duration parser. Unclear speech never silently becomes a different alarm. */
final class AlarmTime {
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private static final String[] ONES={"sıfır","bir","iki","üç","dört","beş","altı","yedi","sekiz","dokuz"};
    private static final String[] TENS={"","on","yirmi","otuz","kırk","elli","altmış","yetmiş","seksen","doksan"};
    private static String clean(String input){
        return input==null?"":input.toLowerCase(TR).replace('’','\'').replaceAll("[!?.,;]+$","").trim().replaceAll("\\s+"," ");
    }
    private static final String INFLECTION="(?:[' ]?(?:ya|ye|da|de|ta|te|a|e|ı|i|u|ü))?";
    static int number(String raw){
        String s=raw.trim().replaceFirst("[.!?]+$","");
        if(s.matches("\\d{1,4}"+INFLECTION)){
            Matcher n=Pattern.compile("^\\d+").matcher(s);if(n.find())return Integer.parseInt(n.group());
        }
        if(s.matches("yüz"+INFLECTION))return 100;
        for(int i=0;i<100;i++){
            String w=i<10?ONES[i]:TENS[i/10]+(i%10==0?"":" "+ONES[i%10]);
            String re=Pattern.quote(w);
            if(w.endsWith("dört"))re=Pattern.quote(w.substring(0,w.length()-4))+"(?:dört|dörd)";
            if(s.matches(re+INFLECTION))return i;
        }
        return -1;
    }
    private static String expression(String input){
        String s=clean(input);
        s=s.replaceFirst("^(?:(?:lütfen|bana|benim için)\\s+)+","");
        s=s.replaceFirst("^(?:alarm(?:ı)?\\s+(?:kur|ayarla)\\s*:?\\s*|beni\\s+uyandır\\s*:?\\s*)","");
        s=s.replaceFirst("\\s*(?:alarm(?:ı)?\\s+(?:kur|ayarla)(?:abilir misin|ar mısın)?|beni\\s+uyandır(?:abilir misin|ır mısın)?|uyandır(?:abilir misin|ır mısın)?|alarm(?:ı)?)\\s*(?:lütfen)?$","");
        return s.trim();
    }
    /** Number of minutes for an explicitly relative alarm/timer; null on ambiguity. */
    static Integer relativeMinutes(String input){
        String s=expression(input).replaceFirst("\\s+sonra$","").trim();
        if(!clean(input).matches(".*\\bsonra\\b.*"))return null;
        return durationMinutes(s);
    }
    static Integer durationMinutes(String raw){
        String s=clean(raw);
        Matcher m=Pattern.compile("^(.+?)\\s+saat(?:\\s+(.+?)\\s+dakika)?$").matcher(s);
        if(m.matches()){
            int h=number(m.group(1)),min=m.group(2)==null?0:number(m.group(2));
            if(h<0||min<0||min>=60)return null;
            return h*60+min;
        }
        m=Pattern.compile("^(.+?)\\s+dakika$").matcher(s);
        if(m.matches()){int n=number(m.group(1));return n<0?null:n;}
        return null;
    }
    static int[] parse(String input){
        String raw=clean(input),s=expression(raw);
        if(s.isEmpty()||raw.replace("öğleden sonra","").matches(".*\\b(?:sonra|dakika|önce)\\b.*"))return null;
        boolean evening=raw.contains("akşam")||raw.contains("öğleden sonra");
        boolean night=raw.matches(".*\\bgece\\b.*");
        boolean morning=raw.matches(".*\\bsabah\\b.*");
        s=s.replaceAll("(?<![\\p{L}])(?:her gün|hafta içi|hafta sonu|her hafta|öbür gün|bugün|yarın|pazartesi|salı|çarşamba|perşembe|cuma|cumartesi|pazar|sabah|akşam|gece|öğle|öğlen|öğleden sonra|saat)(?![\\p{L}])"," ").trim().replaceAll("\\s+"," ");
        int h=-1,t=0;
        Matcher clock=Pattern.compile("^(\\d{1,2})[:.](\\d{2})"+INFLECTION+"$").matcher(s);
        if(clock.matches()){h=Integer.parseInt(clock.group(1));t=Integer.parseInt(clock.group(2));}
        else{
            Matcher quarter=Pattern.compile("^(.+?)\\s+çeyrek\\s+kala$").matcher(s);
            Matcher half=Pattern.compile("^(.+?)\\s+(buçuk|çeyrek)"+INFLECTION+"$").matcher(s);
            if(quarter.matches()){
                int next=number(quarter.group(1));if(next<1||next>24)return null;h=next-1;t=45;
            }else if(half.matches()){h=number(half.group(1));t=half.group(2).equals("buçuk")?30:15;}
            else {
                h=number(s);
                if(h<0){
                    int count=0;
                    for(int k=1;k<s.length();k++)if(s.charAt(k)==' '){
                        int hour=number(s.substring(0,k)),minute=number(s.substring(k+1));
                        if(hour>=0&&hour<=23&&minute>=0&&minute<=59){h=hour;t=minute;count++;}
                    }
                    if(count!=1)return null;
                }
            }
        }
        if(h<0||h>23||t<0||t>59)return null;
        if(evening&&h>=1&&h<=11)h+=12;
        if(night&&h==12)h=0;else if(night&&h>=10&&h<=11)h+=12;
        if(morning&&h==12)return null; // "sabah 12" is ambiguous, ask for exact time.
        return new int[]{h,t};
    }
}
