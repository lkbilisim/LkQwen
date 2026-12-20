package com.lodoskent.lkqwen;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.*;

/** Locale-aware, non-generative date/time parser. Never clamps invalid dates. */
final class ReminderTime {
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter DISPLAY=DateTimeFormatter.ofPattern("d MMMM uuuu EEEE HH:mm",TR);
    private static final String NUM="(?:\\d{1,4}|sıfır|bir|iki|üç|dört|dörd|beş|altı|yedi|sekiz|dokuz|on|yirmi|otuz|kırk|elli|altmış|yetmiş|seksen|doksan)";
    private static final String END="(?:['’]?(?:ya|ye|da|de|ta|te|a|e|ı|i|u|ü))?";
    private static final String YEAR="(?:\\d{4}|(?:iki|bir)?\\s*bin(?:\\s+"+NUM+"){0,2})"+END;
    private static final String MONTHS="ocak|şubat|mart|nisan|mayıs|haziran|temmuz|ağustos|eylül|ekim|kasım|aralık";
    private static final String DAY="(?:\\d{1,2}|(?:on|yirmi|otuz|kırk|elli|altmış|yetmiş|seksen|doksan)(?:\\s+(?:bir|iki|üç|dört|dörd|beş|altı|yedi|sekiz|dokuz))?|sıfır|bir|iki|üç|dört|dörd|beş|altı|yedi|sekiz|dokuz)";
    private static final Pattern YEAR_FIRST=Pattern.compile("(?<![\\p{L}\\d])(\\d{4})[./-](\\d{1,2})[./-](\\d{1,2})"+END+"(?![\\p{L}\\d])");
    private static final Pattern NUMERIC=Pattern.compile("(?<![\\p{L}\\d])(\\d{1,2})[./-](\\d{1,2})[./-](\\d{4})"+END+"(?![\\p{L}\\d])");
    private static final Pattern NAMED=Pattern.compile("(?<![\\p{L}\\d])("+DAY+")\\s+("+MONTHS+")(?:\\s+("+YEAR+"))?"+END+"(?![\\p{L}\\d])");
    private static final Pattern SPOKEN=Pattern.compile("(?<![\\p{L}\\d])("+DAY+")\\s+("+DAY+")\\s+("+YEAR+")(?![\\p{L}\\d])");
    private static final Pattern RELATIVE=Pattern.compile("(?<![\\p{L}])("+DAY+")\\s+(dakika|saat|gün)\\s+sonra(?![\\p{L}])");
    private static final Pattern DATEWORD=Pattern.compile("(?<![\\p{L}])(?:öbür gün|ertesi gün|bugün|yarın|pazartesi|salı|çarşamba|perşembe|cuma|cumartesi|pazar)"+END+"(?![\\p{L}])");
    private static final Pattern CLOCK=Pattern.compile("(?<![\\p{L}\\d])(?:(?:saat|sabah|akşam|gece|öğlen|öğle|öğleden sonra)\\s+)*(?:\\d{1,2}[:.]\\d{2})"+END+"(?![\\p{L}\\d])");
    private static final Pattern SPOKEN_CLOCK=Pattern.compile("(?<![\\p{L}])(?:(?:saat|sabah|akşam|gece|öğlen|öğle|öğleden sonra)\\s+){1,2}("+DAY+END+"(?:\\s+(?:buçuk|çeyrek|"+DAY+END+"))?)(?![\\p{L}\\d])");
    static class Result {
        final LocalDate date; final LocalTime time; final String title,error;
        Result(LocalDate d,LocalTime t,String subject,String e){date=d;time=t;title=subject;error=e;}
        boolean complete(){return error==null&&date!=null&&time!=null&&!title.isEmpty();}
        LocalDateTime when(){return LocalDateTime.of(date,time);}
        String display(){return when().format(DISPLAY);}
    }
    static boolean listRequested(String input){
        String s=VoiceText.normalized(input);
        return s.matches("(?:(?:tum|butun) )?(?:(?:hatirlatici[a-z]*|gorev[a-z]*|planlar[a-z]*) (?:goster|listele|oku)|hatirlaticilarim|gorevlerim|planlarim)");
    }
    static boolean requested(String input){
        if(input==null||input.trim().isEmpty())return false;
        String s=VoiceText.normalized(input);
        if(s.matches(".*\\b(?:nasil|nedir|neden|ornek|istemiyorum|hatirlatma|ekleme|kurma|silme)\\b.*"))return false;
        boolean temporal=DATEWORD.matcher(input.toLowerCase(TR)).find()||NUMERIC.matcher(input).find()||NAMED.matcher(input.toLowerCase(TR)).find()||SPOKEN.matcher(input.toLowerCase(TR)).find()||RELATIVE.matcher(input.toLowerCase(TR)).find()||CLOCK.matcher(input.toLowerCase(TR)).find()||SPOKEN_CLOCK.matcher(input.toLowerCase(TR)).find();
        return s.matches(".*\\b(?:hatirlatici[a-z]*|hatirlat(?:ir misin|abilir misin)?|hatirlatmayi|(?:gorev(?:i)?|plan(?:i)?|etkinlik) (?:kur|planla|olustur|ekle|yap|ayarla))\\b.*") || (temporal && s.matches(".*\\b(?:planla|hatirla|hatirlati)\\b$") && !s.startsWith("hatirla "));
    }
    private static Result error(String s){return new Result(null,null,"",s);}
    private static int year(String s){
        if(s==null)return -1;
        Matcher digits=Pattern.compile("^\\d{4}").matcher(s);
        if(digits.find())return Integer.parseInt(digits.group());
        Matcher words=Pattern.compile("^(?:(bir|iki)\\s+)?bin(?:\\s+(.+))?$").matcher(s.trim());
        if(!words.matches())return -1;
        int tail=words.group(2)==null?0:AlarmTime.number(words.group(2));
        return tail<0?-1:("iki".equals(words.group(1))?2000:1000)+tail;
    }
    private static class Span {int start,end;Span(int a,int b){start=a;end=b;}}
    static Result parse(String raw,LocalDateTime now){
        if(raw==null||raw.length()>500)return error("Hatırlatıcı isteğini kısa ve açık söyle.");
        String s=raw.toLowerCase(TR).replace('’','\'').trim();
        if(s.matches(".*\\b(?:her gün|her hafta|her ay|her yıl|her pazartesi|her sabah)\\b.*"))return error("Bu sürüm tek seferlik hatırlatıcı kurar. Tek bir tarih ve saat söyle.");
        LocalDate date=null;LocalTime time=null;Span dateSpan=null,timeSpan=null;
        try{
            Matcher r=RELATIVE.matcher(s);
            if(r.find()){
                int n=AlarmTime.number(r.group(1));if(n<=0||n>365)return error("Geçerli bir süre belirt.");
                LocalDateTime dt=r.group(2).equals("dakika")?now.plusMinutes(n):r.group(2).equals("saat")?now.plusHours(n):now.plusDays(n);
                date=dt.toLocalDate();time=r.group(2).equals("gün")?null:dt.toLocalTime().withSecond(0).withNano(0);dateSpan=new Span(r.start(),r.end());
            }else{
                Matcher iso=YEAR_FIRST.matcher(s);
                Matcher m=NUMERIC.matcher(s);
                if(iso.find()){
                    date=LocalDate.of(Integer.parseInt(iso.group(1)),Integer.parseInt(iso.group(2)),Integer.parseInt(iso.group(3)));dateSpan=new Span(iso.start(),iso.end());
                }else if(m.find()){
                    date=LocalDate.of(Integer.parseInt(m.group(3)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(1)));dateSpan=new Span(m.start(),m.end());
                }else{
                    m=NAMED.matcher(s);
                    if(m.find()){
                        int d=AlarmTime.number(m.group(1)),month=Arrays.asList(MONTHS.split("\\|")).indexOf(m.group(2))+1;
                        int y=m.group(3)==null?now.getYear():year(m.group(3));if(y<1)return error("Yılı tam söyle.");
                        date=LocalDate.of(y,month,d);if(m.group(3)==null&&date.isBefore(now.toLocalDate()))date=date.plusYears(1);
                        dateSpan=new Span(m.start(),m.end());
                    }else{
                        m=SPOKEN.matcher(s);
                        if(m.find()){
                            int y=year(m.group(3));if(y<1)return error("Yılı tam söyle.");
                            date=LocalDate.of(y,AlarmTime.number(m.group(2)),AlarmTime.number(m.group(1)));dateSpan=new Span(m.start(),m.end());
                        }else{
                            m=DATEWORD.matcher(s);
                            if(m.find()){
                                if(m.group().startsWith("bugün"))date=now.toLocalDate();
                                else if(m.group().startsWith("yarın")||m.group().startsWith("ertesi gün"))date=now.toLocalDate().plusDays(1);
                                else if(m.group().startsWith("öbür gün"))date=now.toLocalDate().plusDays(2);
                                else{
                                    String[] names={"pazartesi","salı","çarşamba","perşembe","cuma","cumartesi","pazar"};
                                    for(int i=0;i<names.length;i++)if(m.group().matches(Pattern.quote(names[i])+END)){date=now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.of(i+1)));break;}
                                }
                                if(date!=null)dateSpan=new Span(m.start(),m.end());
                            }
                        }
                    }
                }
            }
            String masked=dateSpan==null?s:s.substring(0,dateSpan.start)+spaces(dateSpan.end-dateSpan.start)+s.substring(dateSpan.end);
            if(NUMERIC.matcher(masked).find()||YEAR_FIRST.matcher(masked).find()||NAMED.matcher(masked).find()||SPOKEN.matcher(masked).find()||DATEWORD.matcher(masked).find()&&dateSpan!=null)return error("Birden fazla tarih söyledin. Tek bir tarih belirt.");
            Matcher t=CLOCK.matcher(masked);
            boolean found=t.find();if(!found){t=SPOKEN_CLOCK.matcher(masked);found=t.find();}
            if(found){
                if(time!=null)return error("İki farklı zaman söyledin. Tek bir tarih ve saat belirt.");
                int[] hm=AlarmTime.parse(t.group().trim());if(hm==null)return error("Saat anlaşılmadı. Örneğin 09:30 de.");
                time=LocalTime.of(hm[0],hm[1]);timeSpan=new Span(t.start(),t.end());
                if(t.find())return error("Birden fazla saat söyledin. Tek bir saat belirt.");
            }
            if(date==null&&time!=null){date=now.toLocalDate();if(!LocalDateTime.of(date,time).isAfter(now))date=date.plusDays(1);}
            if(date==null)return error("Tarihi belirt: örneğin 30 Aralık 2026 veya yarın.");
            if(date.isBefore(now.toLocalDate())||(time!=null&&!LocalDateTime.of(date,time).isAfter(now)))return error("Bu tarih veya saat geçmişte. Gelecekte bir zaman söyle.");
            // Preserve the original subject spelling, removing only recognized date/time spans.
            StringBuilder subject=new StringBuilder(raw.trim());
            ArrayList<Span> spans=new ArrayList<>();if(dateSpan!=null)spans.add(dateSpan);if(timeSpan!=null)spans.add(timeSpan);
            spans.sort((a,b)->Integer.compare(b.start,a.start));for(Span sp:spans)subject.replace(sp.start,sp.end," ");
            String title=subject.toString().replaceAll("(?iuU)\\b(?:lütfen|bana|o gün|tarihinde|tarihine)\\b"," ")
                .replaceAll("(?iuU)\\b(?:hatırlatıcı(?:sı|yı|mı)?(?:\\s+(?:ekle|kur|oluştur|ayarla))?|hatırlat(?:ır mısın|abilir misin)?|hatırlatmayı|hatırla|hatırlatı|(?:görev(?:i)?|plan(?:ı)?|etkinlik)\\s+(?:kur|planla|oluştur|ekle|yap|ayarla)|planla)\\b"," ")
                .replaceAll("\\s+"," ").replaceAll("^[ ,:;.-]+|[ ,:;.!?-]+$","").trim();
            if(title.matches("(?iuU)^(?:için|gününe|günü|tarihine)$"))title="";
            if(title.length()>140)return error("Hatırlatıcı başlığını 140 karakterden kısa söyle.");
            return new Result(date,time,title,null);
        }catch(DateTimeException|NumberFormatException ex){return error("Bu takvim tarihi veya saat geçerli değil. Tekrar söyle.");}
    }
    private static String spaces(int n){char[] out=new char[n];Arrays.fill(out,' ');return new String(out);}
    static LocalTime followUpTime(String raw){
        if(raw==null||raw.length()>80)return null;
        int[] hm=AlarmTime.parse(raw.trim());return hm==null?null:LocalTime.of(hm[0],hm[1]);
    }
}
