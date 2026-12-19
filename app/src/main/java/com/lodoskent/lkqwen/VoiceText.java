package com.lodoskent.lkqwen;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

final class VoiceText {
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    static String normalized(String value){
        if(value==null)return "";
        return Normalizer.normalize(value.toLowerCase(TR),Normalizer.Form.NFD).replaceAll("\\p{M}+","").replace('ı','i').replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll("\\s+"," ");
    }
    private static String compact(String value){return normalized(value).replace(" ","");}
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{N}]+");
    /** Accept exact wake phrase regardless of ASR token boundaries, never from the middle of speech. */
    static String afterWake(String value,String phrase){
        String wake=normalized(phrase);
        if(wake.isEmpty()||value==null)return null;
        String expected=wake.replace(" ",""),alternate=wake.startsWith("hey ")?expected.substring(1):expected;
        Matcher words=WORD.matcher(value);
        StringBuilder heard=new StringBuilder();
        while(words.find()){
            heard.append(normalized(words.group()));String prefix=heard.toString();
            if(prefix.equals(expected)||prefix.equals(alternate))return value.substring(words.end()).replaceFirst("^[\\p{P}\\s]+","").trim();
            if(!expected.startsWith(prefix)&&!alternate.startsWith(prefix))return null;
        }
        return null;
    }
    /** A candidate may trigger verification, but is not itself authorization to run a command. */
    static boolean maybeWake(String value,String phrase){
        String wake=normalized(phrase),heard=normalized(value);
        if(wake.isEmpty()||heard.isEmpty())return false;
        if(afterWake(value,phrase)!=null)return true;
        String first=wake.split(" ")[0],actual=heard.split(" ")[0];
        return first.equals(actual)||(first.equals("hey")&&(actual.startsWith("hey")||actual.startsWith("ey")||actual.equals("hay")||actual.equals("he")));
    }
    private static final Pattern LABEL=Pattern.compile("\\([^()]{1,100}\\)|\\[[^\\[\\]]{1,100}\\]|<[^<>]{1,100}>");
    private static boolean noiseLabel(String label){
        String n=normalized(label);
        return n.matches(".*(?:\\bmuzik\\b|\\bmuzigi\\b|\\bmusic\\b|\\bgurultu\\b|\\bnoise\\b|\\bsessizlik\\b|\\bsilence\\b|blank audio|\\balkis\\b|\\bapplause\\b|\\bkahkaha\\b|\\blaughter\\b|\\bnefes\\b|\\bbackground\\b|\\baltyazi\\b|\\bmelodi\\b|\\bses efekti\\b).*");
    }
    static String cleanTranscript(String value){
        if(value==null||value.length()>1000)return "";
        String x=value.trim();Matcher m=LABEL.matcher(x);StringBuffer b=new StringBuffer();
        while(m.find())m.appendReplacement(b,Matcher.quoteReplacement(noiseLabel(m.group())?" ":m.group()));
        m.appendTail(b);x=b.toString().replaceAll("\\s+"," ").trim();
        String n=normalized(x);
        if(n.isEmpty()||n.matches("(?:altyazi(?: m k)?|abone olmayi unutmayin|izlediginiz icin tesekkurler|izlediginiz icin tesekkur ederim|gerilim muzigi|arka plan muzigi|muzik|muzigi|gurultu|sessizlik|alkis|kahkaha|blank audio|music|silence|noise|applause|laughter)"))return "";
        // Whole bracketed acoustic annotation, not an actual spoken utterance.
        if(LABEL.matcher(x).matches()&&noiseLabel(x))return "";
        return x;
    }
    static boolean usable(String s){return !cleanTranscript(s).isEmpty();}
    static String chooseTranscript(String whisper,String vosk){
        String w=cleanTranscript(whisper),v=cleanTranscript(vosk);
        // Explicit acoustic labels are not speech. Do not turn a non-speech result into a command.
        if(w.isEmpty()&&whisper!=null&&!whisper.trim().isEmpty()&&noiseLabel(whisper))return "";
        if(w.isEmpty())return v;
        if(!v.isEmpty()&&compact(w).equals(compact(v))&&normalized(v).split(" ").length>normalized(w).split(" ").length)
            return v;
        return w;
    }
    /** Extract a possible glued call target for exact-contact review only, not blind dialing. */
    static String joinedCallTarget(String value){
        if(value==null)return null;String s=value.trim().replaceFirst("[.!?]+$","");
        Matcher m=Pattern.compile("(?iu)^([\\p{L}][\\p{L} '\u2019.-]{1,70}?)ara$").matcher(s);
        if(!m.matches()||m.group(1).endsWith(" ")||normalized(s).equals("ankara"))return null;
        String name=m.group(1).trim();
        return name.length()>=3?name:null;
    }
}
