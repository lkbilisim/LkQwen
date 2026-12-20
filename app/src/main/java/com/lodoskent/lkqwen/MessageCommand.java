package com.lodoskent.lkqwen;

import java.util.Locale;
import java.util.regex.*;

/** Parse user-authored message bodies as data, never as further executable instructions. */
final class MessageCommand {
    final String provider,recipient,subject,body,error;
    final boolean send,read;
    private MessageCommand(String p,String r,String s,String b,boolean send,String e){provider=p;recipient=r;subject=s;body=b;this.send=send;read=false;error=e;}
    private MessageCommand(String p,String r){provider=p;recipient=r;subject="";body="";send=false;read=true;error=null;}
    private static final String PROVIDERS="whatsapp(?: business)?|instagram|telegram|facebook|messenger|twitter|x|signal|viber|discord|sms|gmail|outlook|e[- ]?posta|mail";
    private static String provider(String p){
        String n=VoiceText.normalized(p);
        if(n.equals("whatsapp business"))return "whatsapp";
        if(n.equals("messenger"))return "facebook";
        if(n.equals("x"))return "twitter";
        if(n.equals("e posta")||n.equals("eposta")||n.equals("mail"))return "email";
        return n;
    }
    private static MessageCommand invalid(String p){return new MessageCommand(p,"","","",false,"Alıcıyı ve mesajı belirt. Örneğin: WhatsApp'tan Ahmet'e mesaj yaz: Eve geliyorum. E-posta için adres | konu | mesaj kullan.");}
    private static MessageCommand make(String p,String r,String data,boolean send){
        p=provider(p);
        r=r.trim().replaceFirst("(?iu)['’](?:[yae]{1,2})$","").trim();
        String subject="",body=data.trim();
        if(InboxSources.isMailProvider(p)||p.equals("email")){
            int split=body.indexOf('|');
            if(split>=0){subject=body.substring(0,split).trim();body=body.substring(split+1).trim();}
            if(!r.matches("[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}"))return invalid(p);
        }
        if(VoiceText.normalized(r).matches("(?:"+PROVIDERS+")")||r.isEmpty()||r.length()>120||body.isEmpty()||body.length()>1800||subject.length()>160||r.matches(".*[\\r\\n\\p{Cntrl}].*"))return invalid(p);
        return new MessageCommand(p,r,subject,body,send,null);
    }
    static MessageCommand parse(String input){
        if(input==null||input.length()>2300)return null;
        String s=input.trim().replaceFirst("(?iu)^(?:lütfen\\s+)","");
        Matcher m=Pattern.compile("(?isu)^("+PROVIDERS+")\\s+(yaz|gönder)\\s*:\\s*([^|]+)\\|(.+)$").matcher(s);
        if(m.matches())return make(m.group(1),m.group(3),m.group(4),m.group(2).equalsIgnoreCase("gönder"));
        m=Pattern.compile("(?isu)^("+PROVIDERS+")\\s*(?:['’]?(?:tan|ten|dan|den|ta|te|da|de)|üzerinden|ile)?\\s+(.+?)\\s+(?:bir\\s+)?(?:mesaj|sms|e[- ]?posta|mail)\\s+(yaz|gönder)\\s*:\\s*(.+)$").matcher(s);
        if(m.matches())return make(m.group(1),m.group(2),m.group(4),m.group(3).equalsIgnoreCase("gönder"));
        m=Pattern.compile("(?isu)^("+PROVIDERS+")\\s*(?:['’]?(?:tan|ten|dan|den|ta|te|da|de)|üzerinden|ile)?\\s+(.+?)\\s+[“\"](.+?)[”\"]\\s+(?:diye\\s+)?(?:mesaj\\s+)?(yaz|gönder)$").matcher(s);
        if(m.matches())return make(m.group(1),m.group(2),m.group(3),m.group(4).equalsIgnoreCase("gönder"));
        m=Pattern.compile("(?isu)^("+PROVIDERS+")\\s*(?:['’]?(?:tan|ten|dan|den|ta|te|da|de)|üzerinden|ile)?\\s+(.+?)\\s+(?:bir\\s+)?(?:mesaj|sms|e[- ]?posta|mail)\\s+(yaz|gönder)\\s+(.+)$").matcher(s);
        if(m.matches())return make(m.group(1),m.group(2),m.group(4),m.group(3).equalsIgnoreCase("gönder"));
        // A named thread read is distinct from a bulk unread-inbox scan.
        m=Pattern.compile("(?isu)^("+PROVIDERS+")\\s*(?:['’]?(?:tan|ten|dan|den|ta|te|da|de)|üzerinden|ile)?\\s+[“\"]?(.+?)[”\"]?\\s+(?:mesaj(?:ını|larını)|sohbet(?:ini)?|e[- ]?posta(?:sını)?|mail(?:ini)?)\\s+oku$").matcher(s);
        if(m.matches()&&!ActionRouter.isInformational(s)){
            String recipient=m.group(2).trim().replaceFirst("(?iu)['’](?:[ıiuü]n|n[ıiuü]n)$","");
            String normalized=VoiceText.normalized(recipient);
            if(!normalized.matches("(?:yeni|onemli|okunmamis|tum|butun|gelen|acil|son|benim|bana)")&&recipient.length()<=120)
                return new MessageCommand(provider(m.group(1)),recipient);
        }
        m=Pattern.compile("(?isu)^(.+?)\\s+(?:sms|mesaj)\\s+(yaz|gönder)\\s*:\\s*(.+)$").matcher(s);
        if(m.matches()&&!ActionRouter.isInformational(m.group(1))){if(!InboxSources.provider(m.group(1)).isEmpty())return invalid(InboxSources.provider(m.group(1)));return make("sms",m.group(1),m.group(3),m.group(2).equalsIgnoreCase("gönder"));}
        m=Pattern.compile("(?isu)^(.+?)\\s+(?:sms|mesaj)\\s+(yaz|gönder)\\s+(.+)$").matcher(s);
        if(m.matches()&&!ActionRouter.isInformational(m.group(1))){if(!InboxSources.provider(m.group(1)).isEmpty())return invalid(InboxSources.provider(m.group(1)));return make("sms",m.group(1),m.group(3),m.group(2).equalsIgnoreCase("gönder"));}
        String n=VoiceText.normalized(s);
        if(n.matches(".*\\b(?:nasil|neden|ornek|yazma|gonderme|istemiyorum|degil)\\b.*"))return null;
        if(n.matches(".*\\b(?:mesaj[a-z]*|sms|e posta[a-z]*|mail[a-z]*)\\b.*")&&n.matches(".*\\b(?:yaz|gonder|hazirla)(?:\\s+.*)?$"))
            return invalid(InboxSources.provider(n));
        return null;
    }
}
