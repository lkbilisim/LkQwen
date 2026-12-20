package com.lodoskent.lkqwen;
import java.time.*;
import java.util.*;
public final class ReminderInboxSelfTest {
    static final LocalDateTime NOW=LocalDateTime.of(2026,12,20,3,18);
    static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    static void date(String text, LocalDate d, LocalTime t){ReminderTime.Result r=ReminderTime.parse(text,NOW);if(r.error!=null)throw new AssertionError(text+": "+r.error);eq(r.date,d);eq(r.time,t);if(r.title.isEmpty())throw new AssertionError("title missing for "+text);}
    static void route(String text,TaskIntent.Kind kind,String provider){TaskIntent i=TaskIntent.classify(text);eq(i.kind,kind);eq(i.provider,provider);}
    public static void main(String[] args){
        date("otuz aralık iki bin yirmi altıya hatırlatıcı o gün doğum günüm var",LocalDate.of(2026,12,30),null);
        date("otuz on iki iki bin yirmi altı doğum günü hatırlatıcısı ekle",LocalDate.of(2026,12,30),null);
        date("30.12.2026 saat 09:30 doğum günü hatırlatıcısı ekle",LocalDate.of(2026,12,30),LocalTime.of(9,30));
        date("yarın sabah saat altıya ilaç hatırlatıcısı kur",LocalDate.of(2026,12,21),LocalTime.of(6,0));
        date("10 dakika sonra su içmeyi hatırlat",NOW.toLocalDate(),LocalTime.of(3,28));
        date("cumartesi saat 12:00 toplantı hatırlat",LocalDate.of(2026,12,26),LocalTime.NOON);
        eq(ReminderTime.followUpTime("sabah dokuz"),LocalTime.of(9,0));
        if(ReminderTime.parse("31 Şubat 2027 09:00 hatırlatıcı ekle",NOW).error==null)throw new AssertionError("invalid day");
        if(ReminderTime.parse("28 Şubat 2026 hatırlatıcı ekle",NOW).error==null)throw new AssertionError("past date");
        if(ReminderTime.parse("bugün saat 02:00 ilaç hatırlat",NOW).error==null)throw new AssertionError("past time");
        String plan="31.12.2026 için plan kur";
        if(!ReminderTime.requested(plan))throw new AssertionError("plan alias");
        ReminderTime.Result draft=ReminderTime.parse(plan,NOW);eq(draft.date,LocalDate.of(2026,12,31));eq(draft.time,null);eq(draft.title,"");eq(draft.error,null);
        date("otuz bir aralık iki bin yirmi altı saat 09:00 yılbaşı hazırlığı plan kur",LocalDate.of(2026,12,31),LocalTime.of(9,0));
        date("3 gün sonra saat 09:00 toplantı planla",LocalDate.of(2026,12,23),LocalTime.of(9,0));
        if(!ReminderTime.listRequested("Tüm hatırlatıcılarımı listele"))throw new AssertionError("list all alias");
        if(!ReminderTime.listRequested("Bütün planlarımı göster"))throw new AssertionError("list plans alias");
        if(!ReminderTime.requested("saat on iki toplantıyı hatırlatı"))throw new AssertionError("time-qualified clipped imperative");
        eq(ReminderTime.parse("saat on iki toplantıyı hatırlatı",NOW).title,"toplantıyı");
        if(!ReminderTime.requested("saat on iki toplantıyı hatırla"))throw new AssertionError("time-qualified remind/remember inflection");
        date("saat on iki toplantıyı hatırla",NOW.toLocalDate(),LocalTime.NOON);
        eq(ReminderTime.parse("saat on iki toplantıyı hatırla",NOW).title,"toplantıyı");
        if(ReminderTime.requested("hatırla telefon numaram"))throw new AssertionError("ordinary memory is not scheduling");
        if(ReminderTime.requested("bana tatil planla"))throw new AssertionError("general planning is not scheduling");
        if(ReminderTime.parse("yarın 31.12.2026 saat 09:00 plan kur",NOW).error==null)throw new AssertionError("conflicting date");
        route("WhatsApp'taki okunmamış mesajlarımı oku",TaskIntent.Kind.MESSAGES,"whatsapp");
        route("Instagram mesajlarımı özetle",TaskIntent.Kind.MESSAGES,"instagram");
        route("Telegram yeni mesajlarımı oku",TaskIntent.Kind.MESSAGES,"telegram");
        route("Twitter mesajlarımı oku",TaskIntent.Kind.MESSAGES,"twitter");
        route("Facebook mesajlarımı oku",TaskIntent.Kind.MESSAGES,"facebook");
        route("Outlook okunmamış maillerimi oku",TaskIntent.Kind.MAIL,"outlook");
        route("E-postalarımı ve mesajlarımı oku",TaskIntent.Kind.INBOX_ALL,"");
        route("Gmail ve Outlook maillerimi oku",TaskIntent.Kind.MAIL,"gmail,outlook");
        route("WhatsApp ve Instagram mesajlarımı oku",TaskIntent.Kind.MESSAGES,"whatsapp,instagram");
        route("Gmail ve WhatsApp mesajlarımı oku",TaskIntent.Kind.INBOX_ALL,"gmail,whatsapp");
        route("WhatsApp aç",TaskIntent.Kind.DEVICE,"");
        route("WhatsApp mesajlarımı okuma",TaskIntent.Kind.CHAT,"");
        List<InboxEvidence.Field> f=Arrays.asList(new InboxEvidence.Field("row","Okunmamış"),new InboxEvidence.Field("sender_name","Ayşe"),new InboxEvidence.Field("timestamp","09:30"),new InboxEvidence.Field("message_text","Toplantı yarın."));
        String row=InboxEvidence.reportRow(f);
        if(!row.contains("Ayşe")||!row.contains("09:30")||!row.contains("Toplantı"))throw new AssertionError(row);
        eq(InboxEvidence.reportRow(Arrays.asList(new InboxEvidence.Field("sender_name","Ayşe"),new InboxEvidence.Field("message_text","Toplantı"))),"");
        eq(InboxEvidence.reportRow(Arrays.asList(new InboxEvidence.Field("row","Okunmamış"),new InboxEvidence.Field("message_text","Doğrulama kodunuz 123456"))),"");
        System.out.println("ReminderInbox: both screenshot dates, numeric/relative/weekday dates, strict rejection, routing and unread evidence passed");
    }
}
