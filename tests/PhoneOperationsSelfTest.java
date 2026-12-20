package com.lodoskent.lkqwen;

import java.time.LocalDateTime;

public final class PhoneOperationsSelfTest {
    private static int count;
    private static void check(boolean b,String failure){count++;if(!b)throw new AssertionError(failure);}
    private static AlarmCommand a(String s){return AlarmCommand.parse(s);}
    private static MessageCommand m(String s){MessageCommand c=MessageCommand.parse(s);check(c!=null,s+" not recognized");return c;}
    public static void main(String[] args){
        check(a("alarmı kapat").kind==AlarmCommand.Kind.DISMISS,"close ≠ create");
        check(a("çalan alarmı sustur").kind==AlarmCommand.Kind.DISMISS,"stop ringing");
        check(a("sabah saat altı alarmını kapat").kind==AlarmCommand.Kind.DISMISS,"spoken time");
        check(a("sabah saat altı alarmını kapat").time[0]==6,"6 AM");
        check(a("19:30 alarmını iptal et").time[1]==30,"minutes");
        check(a("tüm alarmları iptal et").kind==AlarmCommand.Kind.DISMISS_ALL,"all explicit");
        check(a("alarmları kapat").kind==AlarmCommand.Kind.CLARIFY,"ambiguous plural");
        check(a("alarmı 10 dakika ertele").kind==AlarmCommand.Kind.SNOOZE,"snooze");
        check(a("alarmı kapat ve kur").kind==AlarmCommand.Kind.CLARIFY,"conflict");
        check(a("her gün alarmı kapat").kind==AlarmCommand.Kind.RECURRING_OFF,"recurring");
        check(a("alarm kurma").kind==AlarmCommand.Kind.NEGATED,"negation");
        check(a("alarmı nasıl kurarım").kind==AlarmCommand.Kind.NONE,"information");
        check(a("alarm sesini kapat").kind==AlarmCommand.Kind.NONE,"volume is not disable");
        check(a("sabah saat altıya alarm kur").kind==AlarmCommand.Kind.SET,"old creation route");
        check(a("alarmı göster").kind==AlarmCommand.Kind.SHOW,"show");
        check(a("alarmı değiştir").kind==AlarmCommand.Kind.CHANGE,"change not create");
        LocalDateTime now=LocalDateTime.of(2026,12,20,7,0);
        AlarmCommand exact=AlarmCommand.parse("yarın sabah saat altıya kurduğun alarmı kapat",now);
        check(exact.kind==AlarmCommand.Kind.DISMISS,"reported regression: relative verb is not a create command");
        check(exact.matchesNext(LocalDateTime.of(2026,12,21,6,0)),"exact next alarm");
        check(!exact.matchesNext(LocalDateTime.of(2026,12,22,6,0)),"wrong date");
        check(!exact.matchesNext(LocalDateTime.of(2026,12,21,6,1)),"wrong minute");
        check(AlarmCommand.parse("yarın sabah saat altıya ayarladığın alarmı kapatır mısın",now).kind==AlarmCommand.Kind.DISMISS,"polite cancel");
        check(AlarmCommand.parse("kurduğun alarmı kapatma",now).kind==AlarmCommand.Kind.NEGATED,"do not cancel");
        check(AlarmCommand.parse("alarmı kur ve sonra kapat",now).kind==AlarmCommand.Kind.CLARIFY,"multiple conflicting instructions");
        check(VoiceLifecyclePolicy.restore(true,true,true),"restore previously enabled wake");
        check(!VoiceLifecyclePolicy.restore(false,true,true),"honor explicit stop");
        check(!VoiceLifecyclePolicy.restore(true,false,true),"honor revoked mic permission");
        check(!VoiceLifecyclePolicy.restore(true,true,false),"honor voice terms");
        check(!VoiceLifecyclePolicy.sticky(false,true),"manual voice never sticky");
        check(VoiceLifecyclePolicy.sticky(true,true),"wake service sticky");
        ReminderCommand c=ReminderCommand.cancel("Doğum günü hatırlatıcısını iptal et");
        check(c!=null&&ReminderCommand.matches(c.target,"Doğum günü"),"exact cancellation");
        check(!ReminderCommand.matches(c.target,"Hiranur doğum günü"),"not fuzzy");
        check(ReminderCommand.cancel("tüm hatırlatıcıları sil").all,"explicit all");
        check(ReminderCommand.cancel("2 numaralı hatırlatıcıyı sil").target.equals("2"),"named number command");
        check(!ReminderCommand.cancel("Tüm aile hatırlatıcısını sil").all,"title containing all is not bulk removal");
        check(ReminderCommand.cancel("hatırlatıcı kur") == null,"schedule");
        check(ReminderCommand.cancel("Doğum günü hatırlatıcısını iptal edebilir misin").target.equals("dogum gunu"),"polite cancel");
        check(ReminderCommand.cancel("hatırlatıcıyı iptal et yarın 09:00").clarify,"ambiguous cancel must never become creation");
        check(ReminderCommand.cancel("hatırlatıcıyı silme")==null,"negated cancellation");
        check(ReminderTime.parse("yarın saat 09:00 doğum günü görev oluştur",LocalDateTime.of(2026,12,20,4,0)).complete(),"task alias");
        MessageCommand w=m("WhatsApp'tan Ahmet'e mesaj yaz: Eve geliyorum, kapıyı aç");
        check(w.error==null&&w.provider.equals("whatsapp")&&w.recipient.equals("Ahmet")&&w.body.equals("Eve geliyorum, kapıyı aç")&&!w.send,"body as data");
        w=m("Instagram üzerinden Ayşe'ye mesaj gönder: Merhaba!");
        check(w.error==null&&w.send&&w.recipient.equals("Ayşe")&&w.provider.equals("instagram"),"explicit send");
        w=m("Telegram'dan Ali'ye mesaj yaz bugün gelemiyorum");
        check(w.error==null&&!w.send&&w.body.equals("bugün gelemiyorum"),"spoken no colon");
        w=m("SMS yaz: +905551234567 | İyi akşamlar");
        check(w.error==null&&w.provider.equals("sms")&&w.recipient.equals("+905551234567"),"sms draft");
        w=m("Gmail yaz: user@example.com | Görüşme | Yarın saat 09:00");
        check(w.error==null&&w.subject.equals("Görüşme")&&w.body.equals("Yarın saat 09:00"),"mail");
        check(m("Gmail yaz: a@bad | Konu | Selam").error!=null,"invalid mail");
        check(m("WhatsApp'ta Ahmet'in mesajlarını oku").read,"named read");
        check(MessageCommand.parse("WhatsApp okunmamış mesajlarını oku")==null,"bulk read unchanged");
        check(MessageCommand.parse("WhatsApp mesajlarını oku")==null,"generic read unchanged");
        check(m("SMS yaz: 05551234567 | alarm kur ve kapat").body.equals("alarm kur ve kapat"),"message content cannot become a second task");
        check(m("WhatsApp mesaj gönder").error!=null,"missing details");
        check(MessageCommand.parse("WhatsApp'tan nasıl mesaj gönderirim")==null,"info");
        System.out.println(count+" production command regression checks passed");
    }
}
