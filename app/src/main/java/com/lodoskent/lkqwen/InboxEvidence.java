package com.lodoskent.lkqwen;

import java.util.*;
import java.util.regex.*;

/** Only explicit evidence marks a row unread. Missing sender/time is never invented. */
final class InboxEvidence {
    private static final Pattern UNREAD=Pattern.compile("(?i)(?:^|[^a-z])(?:unread|okunmamis|okunmadi|new messages?|yeni mesaj(?:lar)?)(?:$|[^a-z])");
    private static final Pattern SENSITIVE=Pattern.compile("(?i)(?:dogrulama|onay kod|guvenlik kod|giris kod|verification|security code|login code|one time|tek kullanimlik|\\botp\\b|\\b2fa\\b|pin kod|sifreniz|parolaniz|passcode)");
    static boolean unread(String value){
        String normalized=VoiceText.normalized(value);
        if(normalized.matches(".*(?:^|[^a-z0-9])(?:0|no|hic|sifir) (?:unread|okunmamis|new messages?|yeni mesaj[a-z]*)(?:$|[^a-z]).*"))return false;
        return UNREAD.matcher(normalized).find();
    }
    private static boolean unreadField(String id,String value){
        if(id.matches(".*(?:message_text|message_body|body|snippet|preview|subject).*"))return false;
        String norm=VoiceText.normalized(value);
        if(id.matches(".*(?:unread|not_read|unseen).*")){
            if(norm.matches("[1-9][0-9]*"))return true;
            if(norm.matches("0|false|read|okundu|none|yok"))return false;
        }
        return unread(value);
    }
    static boolean sensitive(String value){return SENSITIVE.matcher(VoiceText.normalized(value)).find();}
    static String clean(CharSequence value){if(value==null)return "";String s=value.toString().replaceAll("[\\p{Cntrl}]"," ").replaceAll("\\s+"," ").trim();return s.length()>420?s.substring(0,420)+"…":s;}
    static final class Field {final String id,text;Field(String i,String t){id=i==null?"":i;text=t==null?"":t;}}
    static String reportRow(List<Field> fields){
        LinkedHashSet<String> values=new LinkedHashSet<>();String sender="",date="",body="";boolean unread=false;
        for(Field f:fields){
            String v=clean(f.text),id=f.id.toLowerCase(Locale.ROOT);
            if(sensitive(v))return "";
            unread|=unreadField(id,v);
            if(v.isEmpty()||unread(v)&&VoiceText.normalized(v).matches("(?:unread|okunmamis|okunmadi|[0-9]+ (?:unread|okunmamis|yeni mesaj[a-z]*))"))continue;
            values.add(v);
            if(sender.isEmpty()&&id.matches(".*(?:sender|from|conversation_name|contact_name|sender_name|person_name|chat_name|conversation_title|contact_title|row_contact).*"))sender=v;
            if(date.isEmpty()&&id.matches(".*(?:timestamp|date|time|sent_at|message_at).*"))date=v;
            if(body.isEmpty()&&id.matches(".*(?:snippet|preview|subject|message_text|message_body|body|row_message|last_message).*"))body=v;
        }
        if(!unread||values.isEmpty())return "";
        String raw=String.join(" | ",values);
        if(raw.length()<8||VoiceText.normalized(raw).matches("(?:unread|okunmamis|okunmadi|new messages|yeni mesajlar|[0-9]+ (?:unread|okunmamis|yeni mesaj[a-z]*))"))return "";
        if(date.isEmpty()){
            Matcher m=Pattern.compile("(?<!\\d)(?:[01]?\\d|2[0-3]):[0-5]\\d(?!\\d)|(?iu)\\b(?:bugün|dün|yesterday|today)\\b").matcher(raw);
            if(m.find())date=m.group();
        }
        StringBuilder b=new StringBuilder("Okunmamış işareti görüldü");
        b.append("\nGönderen: ").append(sender.isEmpty()?"ayrı alan olarak doğrulanamadı":sender);
        b.append("\nZaman: ").append(date.isEmpty()?"ekranda doğrulanamadı":date);
        if(!body.isEmpty())b.append("\nÖnizleme: ").append(body);
        b.append("\nEkrandaki satır: ").append(raw.length()>620?raw.substring(0,620)+"…":raw);
        return b.toString();
    }
}
