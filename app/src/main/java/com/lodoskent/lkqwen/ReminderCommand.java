package com.lodoskent.lkqwen;

import java.util.regex.*;
/** Selection is always an exact title or explicit list number; no fuzzy destructive action. */
final class ReminderCommand {
    final String target;
    final boolean all;
    private ReminderCommand(String t,boolean a){target=t;all=a;}
    static ReminderCommand cancel(String command){
        String n=VoiceText.normalized(command);
        if(!n.matches(".*\\b(?:hatirlatici[a-z]*|gorev[a-z]*)\\b.*")||n.matches(".*\\b(?:iptal etme|silme|kapatma|nasil|neden|ornek|degil)\\b.*"))return null;
        String verb="(?:iptal et|kaldir|sil|kapat)";
        if(!n.matches(".*\\b"+verb+"(?:\\s+lutfen)?$"))return null;
        if(n.matches("^(?:lutfen )?(?:(?:tum|butun) (?:hatirlatici[a-z]*|gorev[a-z]*)|(?:hatirlatici[a-z]*|gorev[a-z]*) hepsini) "+verb+"(?: lutfen)?$"))return new ReminderCommand("",true);
        Matcher m=Pattern.compile("^(?:lutfen )?(.+?) (?:hatirlatici[a-z]*|gorev[a-z]*) "+verb+"(?: lutfen)?$").matcher(n);
        if(m.matches())return new ReminderCommand(indexTarget(m.group(1).trim()),false);
        m=Pattern.compile("^(?:hatirlatici[a-z]*|gorev[a-z]*) (.+?) "+verb+"(?: lutfen)?$").matcher(n);
        if(m.matches())return new ReminderCommand(indexTarget(m.group(1).trim()),false);
        return new ReminderCommand("",false);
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
