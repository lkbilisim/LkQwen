package com.lodoskent.lkqwen;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

final class VoiceText {
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    static String normalized(String value){
        return Normalizer.normalize(value.toLowerCase(TR),Normalizer.Form.NFD).replaceAll("\\p{M}+","").replace('ı','i').replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");
    }
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{N}]+");
    static String afterWake(String value,String phrase){
        String wake=normalized(phrase);
        if(wake.isEmpty()||value==null)return null;
        String[] expected=wake.split(" ");
        Matcher words=WORD.matcher(value);
        int end=0;
        for(int i=0;i<expected.length;i++){
            if(!words.find())return null;
            String actual=normalized(words.group());
            // Turkish speech recognizers can spell the English greeting as "ey".
            if(!actual.equals(expected[i])&&!(i==0&&expected[i].equals("hey")&&actual.equals("ey")))return null;
            end=words.end();
        }
        return value.substring(end).replaceFirst("^[\\p{P}\\s]+","").trim();
    }
    /** A candidate may trigger a second local recognition pass, never a phone action. */
    static boolean maybeWake(String value,String phrase){
        if(value==null||phrase==null)return false;
        String wake=normalized(phrase),heard=normalized(value);
        if(wake.isEmpty()||heard.isEmpty())return false;
        String first=wake.split(" ")[0],actual=heard.split(" ")[0];
        return first.equals(actual)||(first.equals("hey")&&(actual.equals("ey")||actual.equals("hay")||actual.equals("he")));
    }
    static boolean usable(String s){
        if(s==null||s.trim().isEmpty()||s.length()>1000)return false;
        String t=normalized(s);return !t.isEmpty()&&!t.equals("altyazi")&&!t.matches("(?:abone olmayi unutmayin|izlediginiz icin tesekkurler|tesekkur ederim)");
    }
}
