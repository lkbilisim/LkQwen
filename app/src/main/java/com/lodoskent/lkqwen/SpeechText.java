package com.lodoskent.lkqwen;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Keep visual chat intact; only speech text is normalized. */
final class SpeechText {
    static String clean(String text){
        if(text==null)return "";
        String s=text.replaceAll("(?iu)[\\[(](?:el sallama|gülümseme|gülen yüz|kahkaha|kalp|başparmak)[\\s-]+emojisi[\\])]", " ")
            .replaceAll("(?s)```.*?```"," ")
            .replaceAll("!\\[([^\\]]*)\\]\\([^)]*\\)","$1")
            .replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)","$1")
            .replaceAll("(?i)https?://\\S+|www\\.\\S+"," ")
            .replaceAll("(?m)^\\s{0,4}(?:#{1,6}|>|[-*+•])\\s*","")
            .replaceAll("(?m)^\\s*\\d+[.)]\\s+","")
            .replaceAll("[`*_~|]"," ");
        // Drop pictographic clusters, variation selectors, joiners and emoji skin tones,
        // including national flags and keycap sequences, without touching Turkish letters.
        StringBuilder b=new StringBuilder();
        s=s.replaceAll("[0-9#*]\\uFE0F?\\u20E3"," ");
        for(int i=0;i<s.length();){
            int c=s.codePointAt(i);i+=Character.charCount(c);
            if((c>=0x1F000&&c<=0x1FAFF)||(c>=0x2600&&c<=0x27BF)||
               (c>=0x2300&&c<=0x23FF)||c==0x200D||c==0xFE0F||c==0xFE0E||c==0x20E3||
               c==0x00A9||c==0x00AE||c==0x2122){b.append(' ');continue;}
            b.appendCodePoint(c);
        }
        return numbers(b.toString().replaceAll("\\s*\\n+\\s*",". ").replaceAll("\\s+"," ")
            .replaceAll("([.!?])\\s*\\.","$1").replaceAll("\\s+([,.;!?])","$1").trim());
    }
    private static final String[] ONES={"sıfır","bir","iki","üç","dört","beş","altı","yedi","sekiz","dokuz"};
    private static final String[] TENS={"","on","yirmi","otuz","kırk","elli","altmış","yetmiş","seksen","doksan"};
    private static String sayNumber(String x){
        if(x.length()>6||(x.length()>1&&x.startsWith("0"))){
            StringBuilder b=new StringBuilder();for(char ch:x.toCharArray()){if(b.length()>0)b.append(' ');b.append(ONES[ch-'0']);}return b.toString();
        }
        int n=Integer.parseInt(x);if(n==0)return ONES[0];StringBuilder b=new StringBuilder();
        if(n>=1000){int k=n/1000;if(k>1)b.append(sayNumber(Integer.toString(k))).append(' ');b.append("bin ");n%=1000;}
        if(n>=100){int k=n/100;if(k>1)b.append(ONES[k]).append(' ');b.append("yüz ");n%=100;}
        if(n>=10){b.append(TENS[n/10]).append(' ');n%=10;}if(n>0)b.append(ONES[n]);
        return b.toString().trim();
    }
    private static String numbers(String text){
        // Dates first, then clock times, percentages and plain numbers.
        String[] months={"","Ocak","Şubat","Mart","Nisan","Mayıs","Haziran","Temmuz","Ağustos","Eylül","Ekim","Kasım","Aralık"};
        Matcher d=Pattern.compile("(?<!\\d)([0-3]?\\d)[./]([01]?\\d)[./](\\d{4})(?!\\d)").matcher(text);
        StringBuffer b=new StringBuffer();
        while(d.find()){int day=Integer.parseInt(d.group(1)),month=Integer.parseInt(d.group(2));String v=d.group();if(day>=1&&day<=31&&month>=1&&month<=12)v=sayNumber(Integer.toString(day))+" "+months[month]+" "+sayNumber(d.group(3));d.appendReplacement(b,Matcher.quoteReplacement(v));}d.appendTail(b);
        Matcher t=Pattern.compile("(?<!\\d)([01]?\\d|2[0-3]):([0-5]\\d)(?!\\d)").matcher(b.toString());b.setLength(0);
        while(t.find()){int hour=Integer.parseInt(t.group(1)),min=Integer.parseInt(t.group(2));String v=sayNumber(Integer.toString(hour))+(min==0?"":(min<10?" sıfır ":" ")+sayNumber(Integer.toString(min)));t.appendReplacement(b,Matcher.quoteReplacement(v));}t.appendTail(b);
        Matcher n=Pattern.compile("(?<![\\p{L}\\d])(%\\s*)?(\\d+)(?:([,.])(\\d+))?(?![\\p{L}\\d])").matcher(b.toString());b.setLength(0);
        while(n.find()){String v=(n.group(1)!=null?"yüzde ":"")+sayNumber(n.group(2));if(n.group(4)!=null)v+=" virgül "+sayNumber(n.group(4));n.appendReplacement(b,Matcher.quoteReplacement(v));}n.appendTail(b);return b.toString();
    }
    /** Bound each generation chunk, preferring sentence boundaries and word boundaries. */
    static List<String> chunks(String raw){
        String s=clean(raw);List<String> out=new ArrayList<>();
        if(s.isEmpty())return out;
        for(String part:s.split("(?<=[.!?;])\\s+")){
            String rest=part.trim();
            while(rest.length()>180){
                int cut=rest.lastIndexOf(' ',180);if(cut<40)cut=rest.offsetByCodePoints(0,Math.min(150,rest.codePointCount(0,rest.length())));
                out.add(rest.substring(0,cut).trim());rest=rest.substring(cut).trim();
            }
            if(!rest.isEmpty())out.add(rest);
        }return out;
    }
    static boolean interruption(String text){
        String s=VoiceText.normalized(text==null?"":text);
        return s.matches("(?:dur|sus|bekle|bir dakika|bi dakika|bir saniye|dur bir dakika|bir dakika bekle|sesi durdur|konusmayi durdur|cevabi durdur)");
    }
    static boolean endSession(String text){
        String s=VoiceText.normalized(text==null?"":text);
        return s.matches("(?:gorusuruz|hosca kal|hoscakal|sohbeti bitir|konusmayi bitir|dinlemeyi birak|uykuya gec|oturumu kapat)");
    }
    /** Remove a complete leading assistant greeting only, preserving the user's following words. */
    static String withoutLeadingEcho(String heard,String spoken){
        if(heard==null||spoken==null)return heard;
        String[] expected=VoiceText.normalized(spoken).split(" ");
        if(expected.length<2)return heard;
        java.util.regex.Matcher words=java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+").matcher(heard);
        int end=0;
        for(String word:expected){
            if(!words.find()||!VoiceText.normalized(words.group()).equals(word))return heard;
            end=words.end();
        }
        return heard.substring(end).replaceFirst("^[\\p{P}\\s]+","").trim();
    }
    /** Reject likely loudspeaker echoes; no comparison of raw audio is persisted. */
    static boolean resemblesEcho(String heard,String spoken){
        if(heard==null||spoken==null)return false;
        String h=VoiceText.normalized(heard),s=VoiceText.normalized(spoken);
        if(h.isEmpty()||s.isEmpty())return false;
        if((" "+s+" ").contains(" "+h+" "))return true;
        String[] words=h.split(" ");Set<String> known=new HashSet<>(Arrays.asList(s.split(" ")));
        int matches=0;for(String w:words)if(known.contains(w))matches++;
        return words.length>=2&&matches*4>=words.length*3;
    }
}
