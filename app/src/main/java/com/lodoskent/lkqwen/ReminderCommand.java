package com.lodoskent.lkqwen;

import java.util.regex.*;
/** Selection is always an exact title or explicit list number; no fuzzy destructive action. */
final class ReminderCommand {
    final String target;
    final boolean all,clarify;
    private ReminderCommand(String t,boolean a){this(t,a,false);}
    private ReminderCommand(String t,boolean a,boolean q){target=t;all=a;clarify=q;}
    static ReminderCommand cancel(String command){
        String n=VoiceText.normalized(command);
        if(!n.matches(".*\\b(?:hatirlatici[a-z]*|gorev[a-z]*|plan(?:i|lar|lari|larimi)?)\\b.*")||n.matches(".*\\b(?:iptal etme|silme|kapatma|nasil|neden|ornek|degil)\\b.*"))return null;
        String verb="(?:iptal(?: et| eder misin| edebilir misin)?|kaldir(?:ir misin|abilir misin)?|sil(?:er misin|ebilir misin)?|kapat(?:ir misin|abilir misin)?)";
        if(!n.matches(".*\\b"+verb+"(?:\\s+lutfen)?$"))
            return n.matches(".*\\b(?:iptal|kaldir[a-z]*|sil[a-z]*|kapat[a-z]*)\\b.*")?new ReminderCommand("",false,true):null;
        if(n.matches("^(?:lutfen )?(?:(?:tum|butun) (?:hatirlatici[a-z]*|gorev[a-z]*|plan(?:i|lar|lari|larimi)?)|(?:hatirlatici[a-z]*|gorev[a-z]*|plan(?:i|lar|lari|larimi)?) hepsini) "+verb+"(?: lutfen)?$"))return new ReminderCommand("",true);
        Matcher m=Pattern.compile("^(?:lutfen )?(.+?) (?:hatirlatici[a-z]*|gorev[a-z]*|plan(?:i|lar|lari|larimi)?) "+verb+"(?: lutfen)?$").matcher(n);
        if(m.matches())return new ReminderCommand(indexTarget(m.group(1).trim()),false);
        m=Pattern.compile("^(?:hatirlatici[a-z]*|gorev[a-z]*|plan(?:i|lar|lari|larimi)?) (.+?) "+verb+"(?: lutfen)?$").matcher(n);
        if(m.matches())return new ReminderCommand(indexTarget(m.group(1).trim()),false);
        if(n.matches("^(?:lutfen )?(?:hatirlatici[a-z]*|gorev[a-z]*|plan(?:i|lar|lari|larimi)?) "+verb+"(?: lutfen)?$"))return new ReminderCommand("",false);
        return new ReminderCommand("",false,true);
    }
    private static String indexTarget(String s){
        if(!s.endsWith(" numarali"))return s;
        String number=s.substring(0,s.length()-9).trim();
        if(number.matches("[0-9]{1,3}"))return number;
        String[] names={"bir","iki","uc","dort","bes","alti","yedi","sekiz","dokuz","on"};
        for(int i=0;i<names.length;i++)if(number.equals(names[i]))return Integer.toString(i+1);
        return s;
    }
    static boolean matches(String target,String title){return !target.isEmpty()&&target.equals(VoiceText.normalized(title));}
}
