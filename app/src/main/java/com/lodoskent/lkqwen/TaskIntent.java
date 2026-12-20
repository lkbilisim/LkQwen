package com.lodoskent.lkqwen;

import java.util.regex.Pattern;

/** Separate conversation from real device requests. Mail-reading intent is classified before free chat. */
final class TaskIntent {
    enum Kind { CHAT, DEVICE, MAIL, GMAIL_BOX, MESSAGES, INBOX_ALL, NOTIFICATIONS, CLARIFY_MAIL }
    final Kind kind;
    final boolean important,openGmail;
    final String provider;
    private TaskIntent(Kind kind,boolean important,boolean openGmail,String provider){this.kind=kind;this.important=important;this.openGmail=openGmail;this.provider=provider;}
    private static final Pattern MAIL=Pattern.compile("\\b(?:e\\s*posta[a-z]*|posta (?:kutu[a-z]*|hesab[a-z]*|uygulama[a-z]*)|mail[a-z]*|gmail[a-z]*|outlook[a-z]*|protonmail[a-z]*|thunderbird[a-z]*|yahoo mail[a-z]*)\\b");
    private static final Pattern READING=Pattern.compile("\\b(?:oku(?:r musun|yabilir misin|yup)?|okul ve (?:bana )?anlat|okuyup|raporla(?:r misin)?|ozetle(?:r misin)?|goster(?:ir misin)?|kontrol et|bak(?:ar misin)?|bana anlat|anlat(?:ir misin)?|bilgi ver|ne geldi|var mi|hangi[a-z]* geldi|nelere bakmaliyim)\\b");
    private static final Pattern EXPLANATION=Pattern.compile("\\b(?:nasil|neden|nicin|nedir|ne demek|ne ise|hakkinda genel|ornek|dedigimde|deyince|dersem|diyelim|okuma|okumamani|okumasin|arama|gosterme|raporlama|raporlama yapma|ozetleme|istemiyorum|kontrol etme|acma|yapma|acmasin|etmesin|yapmasin|degil)\\b");
    private static final Pattern DEVICE=Pattern.compile("\\b(?:telefon[a-z]*|rehber[a-z]*|uygulama[a-z]*|oyun[a-z]*|alarm[a-z]*|takvim[a-z]*|bildirim[a-z]*|bluetooth|wifi|wi fi|fener[a-z]*|kamera[a-z]*|mesaj[a-z]*|notlar[a-z]*|dosya[a-z]*|parlaklik[a-z]*|ses seviyesi|pil[a-z]*)\\b");
    private static final Pattern DEVICE_VERB=Pattern.compile("\\b(?:oku|okur musun|bak|bakar misin|kontrol et|bana anlat|goster|listele|bul|getir|baslat|ac|kapat|kur|ayarla|calistir|ara|baglan|gonder|yaz|hatirlat|raporla|ozetle|sil|degistir)\\b");
    static TaskIntent classify(String input){
        if(input==null||input.trim().isEmpty())return result(Kind.CHAT);
        String s=VoiceText.normalized(input);
        if(input.indexOf('\n')>=0||input.indexOf('\r')>=0||s.startsWith("asagidaki metni")||s.startsWith("su metni"))return result(Kind.CHAT);
        if(s.startsWith("hatirla ")||input.matches("(?isu)^\\s*(?:hatırla|not al|web ara|haritada ara|sms yaz|etkinlik ekle|yol tarifi|uygulama aç|ara):.+"))return result(Kind.DEVICE);
        if(EXPLANATION.matcher(s).find())return result(Kind.CHAT);
        boolean mail=MAIL.matcher(s).find(),read=READING.matcher(s).find();
        boolean important=s.matches(".*\\b(?:onemli|acil|oncelikli)\\b.*");
        String provider=InboxSources.provider(s);
        // One known composite request: open Gmail and report its real contents, not an arbitrary compound tool chain.
        boolean openGmail="gmail".equals(provider)&&onlyOpenMailReport(s);
        boolean message=s.matches(".*\\b(?:mesaj[a-z]*|sohbet[a-z]*|dm[a-z]*|ileti[a-z]*)\\b.*")||InboxSources.isMessageProvider(provider);
        mail|=InboxSources.isMailProvider(provider);
        boolean unread=s.matches(".*\\b(?:okunmamis|okunmadi|yeni)\\b.*");
        if(read&&s.matches(".*\\bbildirim[a-z]*\\b.*"))return new TaskIntent(Kind.NOTIFICATIONS,important,false,provider);
        if(read&&mail&&message)return new TaskIntent(Kind.INBOX_ALL,important,false,provider);
        if(read&&message&&!mail)return new TaskIntent(Kind.MESSAGES,important,false,provider);
        if(read&&unread&&!mail&&!message&&s.matches(".*\\b(?:tum|butun|hepsi|okunmamis[a-z]*)\\b.*"))return new TaskIntent(Kind.INBOX_ALL,important,false,"");
        if(mail&&read){
            Kind kind="gmail".equals(provider)&&s.contains("posta kutu")?Kind.GMAIL_BOX:Kind.MAIL;
            return new TaskIntent(kind,important,openGmail,provider);
        }
        if(mail&&s.matches(".*\\b(?:bildirim[a-z]*|posta kutu[a-z]*|maillerim[a-z]*|epostalarim[a-z]*|e postal[eai][a-z]*)\\b.*")&&!s.matches(".*\\bac\\b.*"))return result(Kind.CLARIFY_MAIL);
        if(s.matches(".*\\bbildirim[a-z]*\\b.*")&&read)return new TaskIntent(Kind.NOTIFICATIONS,important,false,"");
        if(ReminderTime.requested(input))return result(Kind.DEVICE);
        if(ActionRouter.isInstruction(input)||(DEVICE.matcher(s).find()&&DEVICE_VERB.matcher(s).find()))return result(Kind.DEVICE);
        return result(Kind.CHAT);
    }
    private static boolean onlyOpenMailReport(String s){
        return s.matches("^(?:lutfen )?gmail(?: i)? ac(?:ar misin|abilir misin)?(?: ve| sonra| ardindan)? (?:bana )?(?:onemli |acil |oncelikli )?(?:e\\s*posta[a-z]*|mail[a-z]*|posta kutu[a-z]*)(?: bana)? (?:oku|raporla|ozetle|goster|kontrol et|bana anlat)(?: ve bana anlat)?$");
    }
    boolean acceptsProvider(String selected){return provider.isEmpty()||java.util.Arrays.asList(provider.split(",")).contains(selected);}
    private static TaskIntent result(Kind kind){return new TaskIntent(kind,false,false,"");}
}
