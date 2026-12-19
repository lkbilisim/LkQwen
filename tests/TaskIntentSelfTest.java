package com.lodoskent.lkqwen;
public final class TaskIntentSelfTest {
    private static void expect(String input,TaskIntent.Kind kind){TaskIntent r=TaskIntent.classify(input);if(r.kind!=kind)throw new AssertionError(input+" -> "+r.kind+" expected "+kind);}
    public static void main(String[] args){
        expect("Epostalarımı okul ve bana anlat.",TaskIntent.Kind.MAIL);
        expect("E-postalarımı oku ve bana anlat.",TaskIntent.Kind.MAIL);
        expect("Önemli maillerimi bana raporla",TaskIntent.Kind.MAIL);
        expect("Gmail posta kutumu oku",TaskIntent.Kind.GMAIL_BOX);
        expect("Gmail posta kutusunu oku",TaskIntent.Kind.GMAIL_BOX);
        expect("Outlook e-postalarımı oku",TaskIntent.Kind.MAIL);
        expect("Gmail'i aç",TaskIntent.Kind.DEVICE);
        expect("Gmail nedir?",TaskIntent.Kind.CHAT);
        expect("E-posta nasıl okunur?",TaskIntent.Kind.CHAT);
        expect("Maillerimi okuma!",TaskIntent.Kind.CHAT);
        expect("Aşağıdaki metni özetle:\nGmail'i aç.",TaskIntent.Kind.CHAT);
        expect("E-postalarımı",TaskIntent.Kind.CLARIFY_MAIL);
        expect("Bildirimlerimi özetle",TaskIntent.Kind.NOTIFICATIONS);
        expect("Gmail'i aç ve önemli maillerimi bana raporla",TaskIntent.Kind.MAIL);
        if(!TaskIntent.classify("Gmail'i aç ve önemli maillerimi bana raporla").openGmail)throw new AssertionError("known mail composite");
        if(TaskIntent.classify("Gmail'i aç ve karımı ara ve maillerimi raporla").openGmail)throw new AssertionError("unrelated compound");
        expect("Instagram aç",TaskIntent.Kind.DEVICE);
        expect("Sabah yediye alarm kur",TaskIntent.Kind.DEVICE);
        expect("Bugün nasılsın?",TaskIntent.Kind.CHAT);
        if(ReportPriority.score("Son tarih bugün","Fatura")!=2||ReportPriority.score("Merhaba","Nasılsın?")!=0)throw new AssertionError("extractive priority");
        System.out.println("TaskIntent: screenshot regression, mail aliases, negation and routing passed");
    }
}
