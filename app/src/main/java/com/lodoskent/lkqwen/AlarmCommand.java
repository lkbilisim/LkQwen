package com.lodoskent.lkqwen;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse actual Turkish imperative verbs and their target, not arbitrary word prefixes. */
final class AlarmCommand {
    enum Kind { NONE, SET, SHOW, DISMISS, DISMISS_ALL, SNOOZE, CHANGE, CLARIFY, NEGATED, RECURRING_OFF }
    final Kind kind;
    final int[] time;
    final LocalDate date;
    private AlarmCommand(Kind k,int[] t,LocalDate d){kind=k;time=t;date=d;}
    private static AlarmCommand of(Kind k){return new AlarmCommand(k,null,null);}
    // Restricted finite imperatives. Relative clauses such as "kurduğun", "ayarladığın"
    // and "kapatılmış" describe an alarm; they are not instructions.
    private static final String OFF="(?:kapat(?:ir misin|abilir misin)?|iptal(?: et| eder misin| edebilir misin)?|durdur(?:ur musun|abilir misin)?|sustur(?:ur musun|abilir misin)?|sil(?:er misin|ebilir misin)?|devre disi birak(?:ir misin|abilir misin)?)";
    private static final String SET="(?:kur(?:ar misin|abilir misin)?|ayarla(?:r misin|yabilir misin)?|uyandir(?:ir misin|abilir misin)?)";
    private static final String SNOOZE="(?:ertele(?:r misin|yebilir misin)?)";
    private static final String CHANGE="(?:degistir(?:ir misin|ebilir misin)?|tasi(?:r misin|yabilir misin)?)";
    private static final String SHOW="(?:goster(?:ir misin|ebilir misin)?|listele(?:r misin|yebilir misin)?|alarm ac)";
    private static boolean verb(String s,String p){return Pattern.compile("(?:^| )"+p+"(?:$| )").matcher(s).find();}
    private static String trimTarget(String s){
        return s.replaceAll("(?iuU)\\b(?:benim için|bana|senin|daha önce|az önce|kurduğun|kurduğum|kurmuş olduğun|ayarladığın|ayarladığım|ayarlamış olduğun|oluşturduğun|oluşturmuş olduğun|kurulan|ayarlanan|oluşturulan)\\b"," ")
            .replaceAll("(?iuU)\\b(?:alarmını|alarmı|alarmın|alarm|alarmlarımı|alarmları|alarmlarım|alarmlar)\\b"," ").replaceAll("\\s+"," ").trim();
    }
    static AlarmCommand parse(String input){return parse(input,LocalDateTime.now());}
    static AlarmCommand parse(String input,LocalDateTime now){
        String raw=input==null?"":input.trim().toLowerCase(Locale.forLanguageTag("tr-TR")).replace('’','\'').replaceFirst("[.!?]+$","");
        String n=VoiceText.normalized(raw);
        if(!n.matches(".*\\b(?:alarm[a-z]*|uyandir[a-z]*)\\b.*")||n.matches(".*\\balarm sesi[a-z]*\\b.*"))return of(Kind.NONE);
        // Informational questions must not mutate an alarm even if a verb is quoted.
        if(n.matches(".*\\b(?:nasil|neden|nedir|ornek|diyelim|dersem|deyince)\\b.*"))return of(Kind.NONE);
        if(n.matches(".*\\b(?:kurma|kapatma|ayarlama|silme|iptal etme|uyandirma|istemiyorum|degil|durdurma|susturma|erteleme)\\b.*"))return of(Kind.NEGATED);
        if(ActionRouter.isInformational(input))return of(Kind.NONE);
        boolean off=verb(n,OFF),set=verb(n,SET),change=verb(n,CHANGE),snooze=verb(n,SNOOZE);
        if((off&&set)||(snooze&&(off||set))||(change&&(off||snooze||set)))return of(Kind.CLARIFY);
        if(change)return of(Kind.CHANGE);
        if(snooze)return of(Kind.SNOOZE);
        if(off){
            if(n.matches(".*\\b(?:her gun|hafta ici|hafta sonu|tekrarlayan|kalici|tamamen)\\b.*"))return of(Kind.RECURRING_OFF);
            if(n.matches("^(?:lutfen )?(?:(?:tum|butun) alarm[a-z]*|alarm[a-z]* hepsini) "+OFF+"(?: lutfen)?$"))return of(Kind.DISMISS_ALL);
            // Strip only the operation from the raw command, preserving punctuation in date/clock.
            String target=raw.replaceFirst("(?iuU)^(?:lütfen\\s+)?","")
                .replaceFirst("(?iuU)\\s+(?:kapat(?:ır mısın|abilir misin)?|iptal(?: et| eder misin| edebilir misin)?|durdur(?:ur musun|abilir misin)?|sustur(?:ur musun|abilir misin)?|sil(?:er misin|ebilir misin)?|devre dışı bırak(?:ır mısın|abilir misin)?)(?:\\s+lütfen)?$","")
                .replaceFirst("(?iuU)^(?:kapat|iptal et|durdur|sustur|sil|devre dışı bırak)\\s+","");
            target=trimTarget(target);
            String tn=VoiceText.normalized(target);
            if(n.matches(".*\\balarmlari\\b.*")&&!n.matches(".*\\b(?:calan|siradaki)\\b.*"))return of(Kind.CLARIFY);
            if(tn.isEmpty()||tn.matches("calan|su an calan|mevcut|siradaki|bir sonraki|sonraki"))return of(Kind.DISMISS);
            // Date parser strips explicit dates first; time-only fall-back covers "altı alarmı".
            ReminderTime.Result r=ReminderTime.parse(target,now);
            if(r.error==null&&r.time!=null&&r.title.isEmpty())return new AlarmCommand(Kind.DISMISS,new int[]{r.time.getHour(),r.time.getMinute()},r.date);
            if(r.error!=null&&(target.matches(".*[0-9]{1,4}[./-][0-9]{1,2}[./-][0-9]{2,4}.*")||tn.matches(".*\\b(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)\\b.*")))return of(Kind.CLARIFY);
            int[] tm=AlarmTime.parse(target);
            if(tm!=null){
                LocalDate day=null;
                if(tn.matches(".*\\byarin\\b.*"))day=now.toLocalDate().plusDays(1);
                else if(tn.matches(".*\\bbugun\\b.*"))day=now.toLocalDate();
                else if(tn.matches(".*\\bobur gun\\b.*"))day=now.toLocalDate().plusDays(2);
                if(tn.matches(".*\\b(?:yarinki|bugunku|pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar)\\b.*"))return of(Kind.CLARIFY);
                return new AlarmCommand(Kind.DISMISS,tm,day);
            }
            return of(Kind.CLARIFY);
        }
        if(verb(n,SHOW))return of(Kind.SHOW);
        if(set)return of(Kind.SET);
        return of(Kind.CLARIFY);
    }
    /** Android time search may match the closest alarm. Only dismiss an exact reported next one. */
    boolean matchesNext(LocalDateTime next){
        return time!=null&&next!=null&&next.getHour()==time[0]&&next.getMinute()==time[1]&&(date==null||date.equals(next.toLocalDate()));
    }
}
