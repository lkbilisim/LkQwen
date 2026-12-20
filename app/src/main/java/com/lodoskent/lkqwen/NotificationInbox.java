package com.lodoskent.lkqwen;

import android.app.Notification;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.provider.Settings;
import java.text.DateFormat;
import java.util.*;

/** Only explicitly selected apps are captured. Bounded in-memory notification previews, not mailbox contents. */
final class NotificationInbox {
    private static final Set<String> DEFAULT_MAIL=new HashSet<>(Arrays.asList("com.google.android.gm","com.microsoft.office.outlook","com.yahoo.mobile.client.android.mail","ch.protonmail.android","com.samsung.android.email.provider","com.android.email","com.fsck.k9","net.thunderbird.android","eu.faircode.email","com.my.mail","com.ninefolders.hd3","com.mail.mobile.android.mail"));
    private static final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private static final int MAX=100;
    private static class Entry{String app,pkg,title,body;long time;boolean mail;}
    static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("mehir_notification_choices",Context.MODE_PRIVATE);}
    static Set<String> selected(Context c,boolean mail){return new HashSet<>(prefs(c).getStringSet(mail?"mail_apps":"general_apps",mail?DEFAULT_MAIL:Collections.emptySet()));}
    static synchronized void configure(Context c,boolean mail,Set<String> apps){
        prefs(c).edit().putStringSet(mail?"mail_apps":"general_apps",new HashSet<>(apps)).apply();
        Set<String> allowed=selected(c,true);allowed.addAll(selected(c,false));entries.entrySet().removeIf(e->!allowed.contains(e.getValue().pkg));
    }
    static boolean granted(Context c){
        String enabled=Settings.Secure.getString(c.getContentResolver(),"enabled_notification_listeners");if(enabled==null)return false;
        ComponentName own=new ComponentName(c,MehirNotificationListener.class);
        for(String value:enabled.split(":")){ComponentName n=ComponentName.unflattenFromString(value);if(own.equals(n))return true;}return false;
    }
    private static String clip(CharSequence value,int limit){
        if(value==null)return "";String s=value.toString().replaceAll("[\\p{Cntrl}&&[^\\n\\t]]"," ").replaceAll("\\s+"," ").trim();
        return s.length()>limit?s.substring(0,limit)+"…":s;
    }
    static synchronized void accept(Context c,StatusBarNotification sbn){
        if(sbn==null||sbn.getNotification()==null)return;
        String pkg=sbn.getPackageName();Set<String> mail=selected(c,true);boolean isMail=mail.contains(pkg);
        if(!isMail&&!selected(c,false).contains(pkg))return;
        Notification notification=sbn.getNotification();
        if((notification.flags&Notification.FLAG_GROUP_SUMMARY)!=0||notification.extras==null)return;
        Bundle e=notification.extras;
        String title=clip(e.getCharSequence(Notification.EXTRA_TITLE),140),body=clip(e.getCharSequence(Notification.EXTRA_BIG_TEXT),360);
        if(body.isEmpty())body=clip(e.getCharSequence(Notification.EXTRA_TEXT),360);
        long arrival=sbn.getPostTime();
        if(android.os.Build.VERSION.SDK_INT>=30){
            android.os.Parcelable[] bundles=android.os.Build.VERSION.SDK_INT>=33?e.getParcelableArray(Notification.EXTRA_MESSAGES,android.os.Parcelable.class):e.getParcelableArray(Notification.EXTRA_MESSAGES);
            java.util.List<Notification.MessagingStyle.Message> messages=bundles==null?Collections.emptyList():Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles);
            if(!messages.isEmpty()){
                Notification.MessagingStyle.Message message=messages.get(messages.size()-1);
                android.app.Person sender=message.getSenderPerson();
                if(sender!=null&&sender.getName()!=null)title=clip(sender.getName(),140);
                String content=clip(message.getText(),360);if(!content.isEmpty())body=content;
                if(message.getTimestamp()>0)arrival=message.getTimestamp();
            }
        }
        if(title.isEmpty()&&body.isEmpty())return;
        // Never capture password or verification-code notifications in reports.
        String hay=(title+" "+body).toLowerCase(TR);
        if(hay.matches("(?s).*(?:doğrulama|onay kod|güvenlik kod|giriş kod|verification|security code|login code|one[- ]time|tek kullanımlık|\\botp\\b|\\b2fa\\b|\\bpin kod|şifreniz|parolanız|passcode).*"))return;
        Entry v=new Entry();v.pkg=pkg;v.title=title;v.body=body;v.time=arrival;v.mail=isMail;
        try{PackageManager pm=c.getPackageManager();v.app=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();}catch(Exception ex){v.app=pkg;}
        entries.remove(sbn.getKey());entries.put(sbn.getKey(),v);
        while(entries.size()>MAX)entries.remove(entries.keySet().iterator().next());
    }
    static synchronized void remove(String key){entries.remove(key);}
    static synchronized void clear(){entries.clear();}
    static final class Report{
        final String display;Report(String display){this.display=display;}
    }
    private static boolean providerMatches(String pkg,String provider){
        if(provider==null||provider.isEmpty())return true;
        InboxSources.App app=InboxSources.byPackage(pkg);return app!=null&&Arrays.asList(provider.split(",")).contains(app.provider);
    }
    static synchronized Report report(Context c,boolean mail,boolean important,String provider){
        if(!granted(c))return new Report("Önce Android bildirim erişimini aç ve raporlanacak uygulamaları seç.");
        ArrayList<Entry> list=new ArrayList<>();
        Set<String> selection=selected(c,mail);if(!mail)selection.addAll(selected(c,true));
        long since=System.currentTimeMillis()-7L*86400000;
        entries.entrySet().removeIf(e->e.getValue().time<since);
        for(Entry x:entries.values())if(selection.contains(x.pkg)&&x.time>=since&&providerMatches(x.pkg,provider))list.add(x);
        list.sort((x,y)->{
            if(important){int priority=Integer.compare(ReportPriority.score(y.title,y.body),ReportPriority.score(x.title,x.body));if(priority!=0)return priority;}
            return Long.compare(y.time,x.time);
        });
        String title=mail?"E-posta bildirimleri":"Telefon bildirimleri";
        StringBuilder display=new StringBuilder(title+"\n");
        display.append("Etkin seçili bildirimlerin önizlemeleri; gerçek okunmamış durumu veya tam gelen kutusu değildir.\n");
        if(important)display.append("Öncelik sırası, bildirimdeki açık aciliyet ve işlem ifadelerine göre belirlenir; önem garantisi değildir.\n");
        if(list.isEmpty())return new Report(display+"Etkin raporlanabilir bildirim yok. Bu, okunmamış ileti olmadığı anlamına gelmez.");
        int count=Math.min(8,list.size());display.append(count).append(" bildirim gösteriliyor.\n");
        for(int i=0;i<count;i++){
            Entry x=list.get(i);String date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,TR).format(new Date(x.time));
            display.append("\n").append(i+1).append(". ").append(x.app).append(" • ").append(date).append("\n").append(x.title);
            if(important){String hint=ReportPriority.label(ReportPriority.score(x.title,x.body));if(!hint.isEmpty())display.append(" [").append(hint).append(']');}
            if(!x.body.isEmpty())display.append("\n").append(x.body);
        }
        return new Report(display.toString());
    }
}
