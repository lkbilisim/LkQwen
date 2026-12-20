package com.lodoskent.lkqwen;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Distinguish opposite clock operations before any generative planner sees them. */
final class AlarmCommand {
    enum Kind { NONE, SET, SHOW, DISMISS, DISMISS_ALL, SNOOZE, CHANGE, CLARIFY, NEGATED, RECURRING_OFF }
    final Kind kind;
    final int[] time;
    private AlarmCommand(Kind k,int[] t){kind=k;time=t;}
    private static AlarmCommand of(Kind k){return new AlarmCommand(k,null);}
    static AlarmCommand parse(String input){
        String raw=input==null?"":input.trim().toLowerCase(Locale.forLanguageTag("tr-TR")).replace('’','\'').replaceFirst("[.!?]+$","");
        String n=VoiceText.normalized(raw);
        if(!n.matches(".*\\b(?:alarm[a-z]*|uyandir[a-z]*)\\b.*")||n.matches(".*\\balarm sesi[a-z]*\\b.*"))return of(Kind.NONE);
        if(n.matches(".*\\b(?:kurma|kapatma|ayarlama|silme|iptal etme|uyandirma|istemiyorum|degil)\\b.*"))return of(Kind.NEGATED);
        if(ActionRouter.isInformational(input))return of(Kind.NONE);
        boolean off=n.matches(".*\\b(?:kapat[a-z]*|iptal et[a-z]*|durdur[a-z]*|sustur[a-z]*|sil[a-z]*|devre disi birak[a-z]*)\\b.*");
        boolean set=n.matches(".*\\b(?:kur[a-z]*|ayarla[a-z]*|uyandir[a-z]*)\\b.*");
        boolean change=n.matches(".*\\b(?:degistir[a-z]*|tas[iı][a-z]*)\\b.*");
        boolean snooze=n.matches(".*\\b(?:ertele[a-z]*|erteleyebilir)\\b.*");
        if((off&&set)||(snooze&&(off||set))||change&&(off||snooze))return of(Kind.CLARIFY);
        if(change)return of(Kind.CHANGE);
        if(snooze)return of(Kind.SNOOZE);
        if(off){
            if(n.matches(".*\\b(?:her gun|hafta ici|hafta sonu|tekrarlayan|kalici|tamamen)\\b.*"))return of(Kind.RECURRING_OFF);
            if(n.matches(".*\\b(?:tum|butun|hepsini)\\b.*"))return of(Kind.DISMISS_ALL);
            Matcher m=Pattern.compile("(?iu)^(?:lütfen\\s+)?(.+?)\\s+alarm[\\p{L}]*\\s+(?:kapat[\\p{L}]*|iptal et[\\p{L}]*|durdur[\\p{L}]*|sustur[\\p{L}]*|sil[\\p{L}]*|devre dışı bırak[\\p{L}]*)(?:\\s+(?:mısın|misin))?$").matcher(raw);
            if(m.matches()){
                String target=m.group(1).replaceFirst("(?iu)^(?:sabah\\s+)?(?:saat\\s+)?", "").trim();
                if(!VoiceText.normalized(target).matches("calan|su an calan|mevcut|siradaki|bir sonraki|bugunku|yarinki")){
                    int[] time=AlarmTime.parse(m.group(1));return time==null?of(Kind.CLARIFY):new AlarmCommand(Kind.DISMISS,time);
                }
            }
            if(n.matches(".*\\b(?:yarin|yarinki|bugun|bugunku|obur gun)\\b.*"))return of(Kind.CLARIFY);
            if(n.matches(".*\\balarmlari\\b.*")&&!n.matches(".*\\b(?:calan|siradaki)\\b.*"))return of(Kind.CLARIFY);
            return of(Kind.DISMISS);
        }
        if(n.matches(".*\\b(?:goster[a-z]*|listele[a-z]*|alarm ac)\\b.*"))return of(Kind.SHOW);
        if(set)return of(Kind.SET);
        return of(Kind.CLARIFY);
    }
}
