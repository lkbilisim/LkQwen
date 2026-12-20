package com.lodoskent.lkqwen;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.provider.Telephony;
import java.util.*;
import java.util.function.Consumer;

/** Real native compose intents; third-party UI operator is explicit, scoped, and verified. */
final class MessageTools {
    private final Activity activity;
    private final PhoneTools phone;
    MessageTools(Activity a,PhoneTools p){activity=a;phone=p;}
    void run(MessageCommand m,Consumer<String> reply){
        if(m.error!=null){reply.accept(m.error);return;}
        if(m.read){
            if(m.provider.equals("email")){reply.accept("Hangi posta uygulamasındaki iletiyi okumamı istiyorsun? Gmail veya Outlook adını belirt.");return;}
            choose(m.provider,a->{
                if(!InboxReaderService.connected()||!InboxReaderService.selected(activity).contains(a.pkg)){reply.accept(a.label+" için gelen kutusu erişimini bir kez aç. İleti okunmadı.");return;}
                if(!InboxReaderService.write(a.pkg,m,reply))reply.accept("Okuma işlemi başlatılamadı. Telefon kilidini aç.");
            },reply,true);return;
        }
        if(m.provider.equals("sms")){
            phone.messageNumber(m.recipient,(name,number)->{
                Intent i=new Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",number,null)).putExtra("sms_body",m.body);
                String pkg=Telephony.Sms.getDefaultSmsPackage(activity);if(pkg!=null)i.setPackage(pkg);
                launch(i,reply,"SMS taslağı "+name+" için açıldı. Mesaj uygulamasındaki gönderme düğmesiyle tamamla.");
            },reply);return;
        }
        if(m.provider.equals("email")||InboxSources.isMailProvider(m.provider)){
            Intent i=new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:"+Uri.encode(m.recipient)+"?subject="+Uri.encode(m.subject)+"&body="+Uri.encode(m.body)));
            if(m.provider.equals("email")){launch(i,reply,"E-posta yazma ekranı açıldı. Alıcı, konu ve içerik posta uygulamasına iletildi; henüz gönderilmedi.");return;}
            choose(m.provider,a->{i.setPackage(a.pkg);launch(i,reply,a.label+" uygulamasında e-posta taslağı açıldı; henüz gönderilmedi.");},reply,false);return;
        }
        String target=VoiceText.normalized(m.recipient);
        if(m.provider.equals("whatsapp")&&(m.recipient.matches("[+0-9 ()-]{7,22}")||target.matches("esime|karima|hanimima"))){
            choose(m.provider,a->phone.messageNumber(m.recipient,(name,number)->{
                String digits=number.replaceAll("[^0-9]","");
                // A Turkish local mobile number is normalized only if its leading zero and length are unambiguous.
                if(digits.length()==11&&digits.startsWith("0"))digits="90"+digits.substring(1);
                if(digits.length()<10||digits.length()>15||(!number.startsWith("+")&&!digits.startsWith("90"))){reply.accept("WhatsApp için ülke kodlu telefon numarası belirt. Mesaj yazılmadı.");return;}
                Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/"+digits+"?text="+Uri.encode(m.body))).setPackage(a.pkg);
                launch(i,reply,"WhatsApp'ta "+name+" için yazma ekranı açıldı. Metni kontrol et; henüz gönderilmedi.");
            },reply),reply,true);return;
        }
        choose(m.provider,a->{
            if(!InboxReaderService.connected()||!InboxReaderService.selected(activity).contains(a.pkg)){
                reply.accept(a.label+" için Ayarlar > Gelen kutusu uygulamalarından erişimi bir kez aç. Mesaj yazılmadı.");return;
            }
            if(!InboxReaderService.write(a.pkg,m,reply))reply.accept("Mesaj işlemi başlatılamadı. Telefonun kilidini aç ve başka bir görev çalışmadığından emin ol.");
        },reply,true);
    }
    private void choose(String provider,Consumer<InboxSources.App> run,Consumer<String> reply,boolean selectedFirst){
        List<InboxSources.App> apps=new ArrayList<>();
        for(InboxSources.App a:InboxSources.APPS)if(a.provider.equals(provider)&&activity.getPackageManager().getLaunchIntentForPackage(a.pkg)!=null)apps.add(a);
        if(selectedFirst){
            Set<String> permitted=InboxReaderService.selected(activity);
            List<InboxSources.App> allowed=new ArrayList<>();
            for(InboxSources.App a:apps)if(permitted.contains(a.pkg))allowed.add(a);
            if(!allowed.isEmpty())apps=allowed;
        }
        if(apps.isEmpty()){reply.accept("İstenen uygulama kurulu veya açılabilir değil. Mesaj hazırlanmadı.");return;}
        if(apps.size()==1){run.accept(apps.get(0));return;}
        final List<InboxSources.App> choices=apps;
        String[] names=new String[choices.size()];for(int i=0;i<names.length;i++)names[i]=choices.get(i).label;
        AlertDialog d=new AlertDialog.Builder(activity).setTitle("Hangi uygulama?").setItems(names,(dialog,index)->run.accept(choices.get(index)))
            .setNegativeButton("Vazgeç",(dialog,w)->reply.accept("Mesaj işlemi iptal edildi.")).create();
        d.setOnCancelListener(dialog->reply.accept("Mesaj işlemi iptal edildi."));d.show();
    }
    private void launch(Intent i,Consumer<String> reply,String message){
        try{activity.startActivity(i);reply.accept(message);}
        catch(RuntimeException ex){reply.accept("Uygulama yazma ekranını açamadı. Mesaj gönderilmedi.");}
    }
}
