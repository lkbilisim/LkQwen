package com.lodoskent.lkqwen;

import java.util.*;

/** Friendly aliases to supported installed inboxes; no arbitrary package execution. */
final class InboxSources {
    static final class App {
        final String pkg,label,provider; final boolean mail;
        App(String p,String l,String a,boolean m){pkg=p;label=l;provider=a;mail=m;}
    }
    static final List<App> APPS=Collections.unmodifiableList(Arrays.asList(
        new App("com.google.android.gm","Gmail","gmail",true),
        new App("com.microsoft.office.outlook","Outlook","outlook",true),
        new App("com.yahoo.mobile.client.android.mail","Yahoo Mail","yahoo",true),
        new App("ch.protonmail.android","Proton Mail","protonmail",true),
        new App("com.samsung.android.email.provider","Samsung E-posta","samsung",true),
        new App("com.android.email","E-posta","email",true),
        new App("com.fsck.k9","K-9 Mail","thunderbird",true),
        new App("net.thunderbird.android","Thunderbird","thunderbird",true),
        new App("eu.faircode.email","FairEmail","fairemail",true),
        new App("com.my.mail","myMail","mymail",true),
        new App("com.whatsapp","WhatsApp","whatsapp",false),
        new App("com.whatsapp.w4b","WhatsApp Business","whatsapp",false),
        new App("com.facebook.orca","Messenger","facebook",false),
        new App("com.facebook.mlite","Messenger Lite","facebook",false),
        new App("com.facebook.katana","Facebook","facebook",false),
        new App("com.instagram.android","Instagram","instagram",false),
        new App("org.telegram.messenger","Telegram","telegram",false),
        new App("org.telegram.messenger.web","Telegram","telegram",false),
        new App("com.twitter.android","X / Twitter","twitter",false),
        new App("org.thoughtcrime.securesms","Signal","signal",false),
        new App("com.viber.voip","Viber","viber",false),
        new App("com.google.android.apps.messaging","Google Mesajlar","sms",false),
        new App("com.samsung.android.messaging","Samsung Mesajlar","sms",false),
        new App("com.android.mms","Mesajlar","sms",false),
        new App("com.discord","Discord","discord",false)
    ));
    static App byPackage(String p){for(App a:APPS)if(a.pkg.equals(p))return a;return null;}
    static String provider(String input){
        String s=VoiceText.normalized(input);
        String[] names={"gmail","outlook","yahoo","protonmail","thunderbird","fairemail","mymail","whatsapp","facebook","messenger","instagram","telegram","twitter","signal","viber","discord","sms"};
        Set<String> found=new LinkedHashSet<>();
        for(String name:names)if(s.matches(".*\\b"+name+"[a-z]*\\b.*"))found.add(name.equals("messenger")?"facebook":name);
        if(s.matches(".*\\bx (?:teki |deki |mesaj[a-z]*).*"))found.add("twitter");
        return String.join(",",found);
    }
    static boolean isMailProvider(String provider){for(App a:APPS)if(Arrays.asList(provider.split(",")).contains(a.provider)&&a.mail)return true;return false;}
    static boolean isMessageProvider(String provider){for(App a:APPS)if(Arrays.asList(provider.split(",")).contains(a.provider)&&!a.mail)return true;return false;}
}
