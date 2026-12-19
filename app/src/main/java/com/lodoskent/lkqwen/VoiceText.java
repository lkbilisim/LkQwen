package com.lodoskent.lkqwen;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class VoiceText {
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    static String normalized(String value){
        return Normalizer.normalize(value.toLowerCase(TR),Normalizer.Form.NFD).replaceAll("\\p{M}+","").replace('ı','i').replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");
    }
    static String afterWake(String value,String phrase){
        String normalized=normalized(value),wake=normalized(phrase);
        if(wake.isEmpty()||normalized.isEmpty())return null;
        if(normalized.equals(wake))return "";
        if(!normalized.startsWith(wake+" "))return null;
        // Preserve spelling and accents of the actual utterance.
        String[] words=value.trim().split("\\s+");int count=wake.split(" ").length;
        if(words.length<=count)return "";
        StringBuilder out=new StringBuilder();for(int i=count;i<words.length;i++){if(i>count)out.append(' ');out.append(words[i]);}
        return out.toString().replaceFirst("^[,.:;!\\s]+","").trim();
    }
    static boolean usable(String s){
        if(s==null||s.trim().isEmpty()||s.length()>1000)return false;
        String t=normalized(s);return !t.isEmpty()&&!t.equals("altyazi")&&!t.matches("(?:abone olmayi unutmayin|izlediginiz icin tesekkurler|tesekkur ederim)");
    }
}
