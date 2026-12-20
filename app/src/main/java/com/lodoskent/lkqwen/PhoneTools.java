package com.lodoskent.lkqwen;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Explicit user calls and wake-up alarms via Android's native apps. */
final class PhoneTools {
    static final int CONTACTS_REQUEST=43, CALL_REQUEST=44, SPOUSE_PICK=45;
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private final Activity activity;
    private Runnable afterContacts,afterCall;
    private Consumer<String> permissionReply,pickerReply;
    private boolean callAfterPicker;
    PhoneTools(Activity activity){this.activity=activity;}
    private String norm(String s){return s.trim().toLowerCase(TR).replace('’','\'').replaceAll("[.!?]+$","").trim();}
    private String baseName(String s){
        return norm(s).replaceAll("'(?:[ıiuü]|[ıiuü]n[ıiuü]|y[ıiuü]|[ye]?[ae])$","").trim();
    }
    private boolean spouse(String s){
        return s.matches("karım[ı]?|eşim[i]?|hanımım[ı]?|karımı|eşimi|hanımı|hanımımı|eş|karı");
    }
    private String safeNumber(String n){
        if(n==null||n.contains("*")||n.contains("#")||n.contains(";")||n.contains(","))return "";
        String out=n.replaceAll("[\\s().-]","");
        return out.matches("\\+?\\d{3,15}")?out:"";
    }
    private boolean permission(String permission,int request,Runnable task,Consumer<String> result){
        if(activity.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED){task.run();return true;}
        permissionReply=result;
        if(request==CONTACTS_REQUEST)afterContacts=task;else afterCall=task;
        activity.requestPermissions(new String[]{permission},request);return true;
    }
    boolean onPermissionResult(int request,int[] grants){
        if(request!=CONTACTS_REQUEST&&request!=CALL_REQUEST)return false;
        Runnable task=request==CONTACTS_REQUEST?afterContacts:afterCall;
        Consumer<String> result=permissionReply;
        if(request==CONTACTS_REQUEST)afterContacts=null;else afterCall=null;
        permissionReply=null;
        if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED&&task!=null)task.run();
        else if(result!=null)result.accept(request==CONTACTS_REQUEST?"Kişiler izni verilmedi.":"Arama izni verilmedi.");
        return true;
    }
    private void call(String label,String number,Consumer<String> result){
        String n=safeNumber(number);if(n.isEmpty()){result.accept("Telefon numarası geçersiz.");return;}
        // The phone's emergency-dialer path is separate; never infer an emergency call from a name.
        if(n.replace("+","").length()<7){result.accept("Kısa numaralar ve acil aramalar için Telefon uygulamasını kullan.");return;}
        permission(Manifest.permission.CALL_PHONE,CALL_REQUEST,()->{
            try{
                activity.startActivity(new Intent(Intent.ACTION_CALL,Uri.fromParts("tel",n,null)));
                result.accept(label+" aranıyor.");
            }catch(RuntimeException ex){result.accept("Arama başlatılamadı. Telefon uygulamasını kontrol et.");}
        },result);
    }
    boolean hasSpouse(){return !activity.getPreferences(0).getString("spouse_phone","").isEmpty();}
    String spouseName(){return activity.getPreferences(0).getString("spouse_name","Tanımlanmadı");}
    void configureSpouse(boolean thenCall,Consumer<String> result){
        permission(Manifest.permission.READ_CONTACTS,CONTACTS_REQUEST,()->{
            pickerReply=result;callAfterPicker=thenCall;
            try{
                Intent i=new Intent(Intent.ACTION_PICK,ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
                activity.startActivityForResult(i,SPOUSE_PICK);
            }catch(RuntimeException ex){pickerReply=null;result.accept("Kişi seçici bulunamadı.");}
        },result);
    }
    boolean onActivityResult(int request,int resultCode,Intent data){
        if(request!=SPOUSE_PICK)return false;
        Consumer<String> result=pickerReply;boolean thenCall=callAfterPicker;pickerReply=null;callAfterPicker=false;
        if(result==null)return true;
        if(resultCode!=Activity.RESULT_OK||data==null||data.getData()==null){result.accept("Kişi seçimi iptal edildi.");return true;}
        String name="",number="";
        try(Cursor c=activity.getContentResolver().query(data.getData(),new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){
            if(c!=null&&c.moveToFirst()){name=c.getString(0);number=safeNumber(c.getString(1));}
        }catch(RuntimeException ex){result.accept("Seçilen kişiye erişilemedi.");return true;}
        if(number.isEmpty()){result.accept("Seçilen kişinin kullanılabilir telefon numarası yok.");return true;}
        if(name==null||name.isEmpty())name="Eşim";
        activity.getPreferences(0).edit().putString("spouse_name",name).putString("spouse_phone",number).apply();
        if(thenCall)call(name,number,result);else result.accept("Eşim kısayolu kaydedildi: "+name+".");
        return true;
    }
    // A fused transcription can be a name plus "ara", or an unrelated word.
    // Only an existing contact permits this recovery, and user review is mandatory.
    boolean confirmJoinedCall(String raw,Consumer<String> result){
        String wanted=baseName(raw);
        boolean found=spouse(wanted)&&hasSpouse();
        if(!found&&activity.checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED){
            try(Cursor c=activity.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){
                if(c!=null)while(c.moveToNext()){
                    String name=c.getString(0);
                    if(name==null||safeNumber(c.getString(1)).isEmpty())continue;
                    String n=norm(name);
                    if(n.equals(wanted)||n.startsWith(wanted+" ")||n.endsWith(" "+wanted)){found=true;break;}
                }
            }catch(RuntimeException ignored){}
        }
        if(!found)return false;
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Sesli arama")
            .setMessage("Birleşik söylenişi '"+raw+" ara' olarak mı anlamalıyım?")
            .setPositiveButton("Ara",(d,w)->lookupContact(raw,result))
            .setNegativeButton("Vazgeç",(d,w)->result.accept("Arama iptal edildi.")).create();
        dialog.setOnCancelListener(d->result.accept("Arama iptal edildi."));dialog.show();return true;
    }
    private void lookupContact(String raw,Consumer<String> result){
        resolveNumber(raw,(name,number)->call(name,number,result),result,true);
    }
    void messageNumber(String raw,java.util.function.BiConsumer<String,String> found,Consumer<String> result){
        resolveNumber(raw,found,result,false);
    }
    private void resolveNumber(String raw,java.util.function.BiConsumer<String,String> found,Consumer<String> result,boolean calling){

        String needle=baseName(raw);
        if(needle.isEmpty()){result.accept("Hangi kişiyi seçmemi istersin?");return;}
        if(spouse(needle)||needle.matches("eşime|karıma|hanımıma")){
            String number=activity.getPreferences(0).getString("spouse_phone","");
            if(number.isEmpty()){if(calling)configureSpouse(true,result);else result.accept("Önce Ayarlar > Eşimi tanımla alanından eşini seç.");}
            else found.accept(spouseName(),number);
            return;
        }
        if(!safeNumber(raw).isEmpty()){found.accept("Belirtilen numara",safeNumber(raw));return;}
        // Common Turkish possessive forms; exact names always take precedence.
        String alias=needle;
        if(needle.equals("annemi"))alias="anne";
        if(needle.equals("babamı"))alias="baba";
        final String wanted=alias;
        permission(Manifest.permission.READ_CONTACTS,CONTACTS_REQUEST,()->{
            LinkedHashMap<String,String> exact=new LinkedHashMap<>(),inflected=new LinkedHashMap<>(),partial=new LinkedHashMap<>();
            String stem=wanted.replaceAll("(?:y?[ıiuüae])$","");
            try(Cursor c=activity.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){
                if(c!=null)while(c.moveToNext()){
                    String name=c.getString(0),number=safeNumber(c.getString(1));
                    if(name==null||number.isEmpty())continue;
                    String n=norm(name);
                    if(n.equals(wanted)||n.equals(needle))exact.putIfAbsent(number,name);
                    else if(stem.length()>=2&&n.equals(stem))inflected.putIfAbsent(number,name);
                    else if(wanted.length()>=2&&(n.startsWith(wanted+" ")||n.endsWith(" "+wanted)||n.equals(wanted+"m")))partial.putIfAbsent(number,name);
                }
            }catch(RuntimeException ex){result.accept("Rehber okunamadı.");return;}
            LinkedHashMap<String,String> matches=!exact.isEmpty()?exact:!inflected.isEmpty()?inflected:partial;
            if(matches.isEmpty()){result.accept("Rehberde '"+raw+"' bulunamadı. Tam kişi adını yaz.");return;}
            ArrayList<String> numbers=new ArrayList<>(matches.keySet());
            if(numbers.size()==1){found.accept(matches.get(numbers.get(0)),numbers.get(0));return;}
            String[] labels=new String[numbers.size()];
            for(int k=0;k<labels.length;k++){String n=numbers.get(k);labels[k]=matches.get(n)+"  •  "+n;}
            AlertDialog d=new AlertDialog.Builder(activity).setTitle("Hangi kişiyi veya numarayı seçeyim?")
                .setItems(labels,(dialog,k)->found.accept(matches.get(numbers.get(k)),numbers.get(k)))
                .setNegativeButton("Vazgeç",(dialog,w)->result.accept("Arama iptal edildi.")).create();
            d.setOnCancelListener(dialog->result.accept("Arama iptal edildi."));d.show();
        },result);
    }
    static int[] parseAlarm(String input){return AlarmTime.parse(input);}
    private void setAlarm(String user,Consumer<String> result){
        Calendar now=Calendar.getInstance();String s=norm(user);
        int[] hm;
        if(s.matches(".*\\bsonra\\b.*")&&!s.contains("öğleden sonra")){
            Integer minutes=AlarmTime.relativeMinutes(user);
            if(minutes==null||minutes<1||minutes>=1440){result.accept("Süreyi açık söyle: örneğin 'beş dakika sonra beni uyandır'.");return;}
            Calendar when=(Calendar)now.clone();when.add(Calendar.MINUTE,minutes);
            hm=new int[]{when.get(Calendar.HOUR_OF_DAY),when.get(Calendar.MINUTE)};
        }else{hm=parseAlarm(user);}
        if(hm==null){result.accept("Alarm saatini belirt: örneğin 'Sabah 07:30'da beni uyandır'.");return;}
        int current=now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE),requested=hm[0]*60+hm[1];
        ArrayList<Integer> days=new ArrayList<>();
        if(s.contains("her gün"))for(int day=Calendar.SUNDAY;day<=Calendar.SATURDAY;day++)days.add(day);
        else if(s.contains("hafta içi"))for(int day=Calendar.MONDAY;day<=Calendar.FRIDAY;day++)days.add(day);
        else if(s.contains("hafta sonu")){days.add(Calendar.SATURDAY);days.add(Calendar.SUNDAY);}
        if(days.isEmpty()&&((s.contains("yarın")&&requested>current)||(s.contains("bugün")&&requested<=current)||
            s.contains("öbür gün")||s.contains("pazartesi")||s.contains("salı")||s.contains("çarşamba")||s.contains("perşembe")||
            s.contains("cuma")||s.contains("cumartesi")||s.contains("pazar"))){
            result.accept("Belirtilen gün için tek seferlik alarmı yanlış güne kurmamak adına Saat uygulamasını açıyorum; günü oradan seç.");
            try{activity.startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS));}catch(RuntimeException ignored){}return;
        }
        if(days.isEmpty()&&s.contains("her hafta")){result.accept("Haftalık özel gün alarmı için Saat uygulamasını kullan.");return;}
        String time=String.format(TR,"%02d:%02d",hm[0],hm[1]);
        String assistantName=activity.getPreferences(0).getString("assistant_name","Mehir AI");
        try{
            Intent i=new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR,hm[0]).putExtra(AlarmClock.EXTRA_MINUTES,hm[1])
                .putExtra(AlarmClock.EXTRA_MESSAGE,s.contains("uyandır")?assistantName+" • Uyandırma":assistantName)
                .putExtra(AlarmClock.EXTRA_VIBRATE,true).putExtra(AlarmClock.EXTRA_SKIP_UI,true);
            if(!days.isEmpty())i.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS,days);
            activity.startActivity(i);
            result.accept(time+" için "+(!days.isEmpty()?"tekrarlayan ":"")+"alarm isteği Android Saat uygulamasına gönderildi"+(days.isEmpty()?" ("+(requested<=current?"bir sonraki gün":"bugün")+")":"")+".");
        }catch(RuntimeException ex){result.accept("Saat uygulaması alarm isteğini kabul etmedi.");}
    }
    private boolean handleAlarm(String input,Consumer<String> result){
        AlarmCommand command=AlarmCommand.parse(input);
        if(command.kind==AlarmCommand.Kind.NONE)return false;
        if(command.kind==AlarmCommand.Kind.NEGATED){result.accept("Alarm ayarlarını değiştirmedim.");return true;}
        if(command.kind==AlarmCommand.Kind.SET){setAlarm(input,result);return true;}
        if(command.kind==AlarmCommand.Kind.CLARIFY){result.accept("Hangi alarmı ve hangi işlemi istediğini açıkça söyle. Alarm ayarlarını değiştirmedim.");return true;}
        Intent i;
        String reply;
        switch(command.kind){
            case SHOW:
                i=new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                reply="Alarm listesi Saat uygulamasında açılıyor.";break;
            case SNOOZE:
                i=new Intent(AlarmClock.ACTION_SNOOZE_ALARM);
                Matcher delay=Pattern.compile("(?iu)([0-9]{1,3}|[\\p{L}]+(?:\\s+[\\p{L}]+)?)\\s+dakika").matcher(input);
                int minutes=-1;
                if(delay.find()){
                    String duration=delay.group(1).toLowerCase(TR).trim();minutes=AlarmTime.number(duration);
                    if(minutes<0&&duration.contains(" "))minutes=AlarmTime.number(duration.substring(duration.indexOf(' ')+1));
                    if(minutes<1||minutes>120){result.accept("Erteleme süresi anlaşılmadı; 1–120 dakika söyle.");return true;}
                    i.putExtra(AlarmClock.EXTRA_ALARM_SNOOZE_DURATION,minutes);
                }
                reply=(minutes>0?minutes+" dakika erteleme":"Erteleme")+" isteği Saat uygulamasına gönderildi. Yalnız çalan bir alarm varsa uygulanabilir.";break;
            case CHANGE: case RECURRING_OFF:
                i=new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                reply="Saat uygulaması açılıyor. Android'in ortak alarm arayüzü mevcut alarmı düzenleme veya tüm tekrarlarını kapatma garantisi vermez. İstenen alarmı burada düzenle; yeni alarm kurmadım.";break;
            case DISMISS_ALL:
                i=new Intent(AlarmClock.ACTION_DISMISS_ALARM).putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE,AlarmClock.ALARM_SEARCH_MODE_ALL);
                reply="Tüm aktif alarmları iptal etme isteği Saat uygulamasına gönderildi. Tekrarlayan alarmlarda yalnızca sıradaki çalışma iptal edilebilir.";break;
            case DISMISS:
                i=new Intent(AlarmClock.ACTION_DISMISS_ALARM);
                if(command.time==null&&VoiceText.normalized(input).matches(".*\\b(?:siradaki|sonraki)\\b.*"))i.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE,AlarmClock.ALARM_SEARCH_MODE_NEXT);
                if(command.time!=null){
                    // ACTION_DISMISS_ALARM/TIME may select the closest alarm, even if the requested
                    // hour is absent. Validate the actual next alarm instead of risking another one.
                    android.app.AlarmManager am=activity.getSystemService(android.app.AlarmManager.class);
                    android.app.AlarmManager.AlarmClockInfo next=am==null?null:am.getNextAlarmClock();
                    java.time.LocalDateTime dateTime=next==null?null:java.time.Instant.ofEpochMilli(next.getTriggerTime()).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
                    if(!command.matchesNext(dateTime)){
                        try{activity.startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS));result.accept("Belirttiğin alarm sıradaki etkin alarm olarak kesin doğrulanamadı. Yanlış alarmı kapatmamak için Saat listesini açtım; hiçbir iptal isteği göndermedim.");}
                        catch(RuntimeException ex){result.accept("Alarm doğrulanamadı. Saat uygulamasını kontrol et; hiçbir iptal isteği göndermedim.");}
                        return true;
                    }
                    i.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE,AlarmClock.ALARM_SEARCH_MODE_NEXT);
                }
                reply=(command.time==null?"Seçili alarm":String.format(TR,"%02d:%02d alarmı",command.time[0],command.time[1]))+" için iptal isteği Saat uygulamasına gönderildi. Saat uygulaması eşleşme veya seçim gösterebilir; tekrarlayan alarmın sonraki günleri açık kalabilir.";break;
            default:return false;
        }
        try{activity.startActivity(i);result.accept(reply);}
        catch(RuntimeException ex){result.accept("Saat uygulaması bu komutu desteklemiyor veya açılamadı. Alarmın değiştirildiğini doğrulamadım.");}
        return true;
    }
    boolean handle(String input,Consumer<String> result){
        String s=norm(input);
        if(handleAlarm(input,result))return true;
        if(ActionRouter.isInformational(s))return false;
        if(s.startsWith("ara:")){lookupContact(input.substring(input.indexOf(':')+1).trim(),result);return true;}
        if(s.startsWith("ara ")&&s.length()<100){lookupContact(input.substring(4).trim(),result);return true;}
        if(ActionRouter.isSearch(s)||s.contains("mail")||s.contains("dosya"))return false;
        Matcher m=Pattern.compile("^(.{1,100}?)\\s+(?:telefonla\\s+)?(?:ara|arar mısın|arayabilir misin|telefon et|telefon aç)$").matcher(s);
        if(m.matches()){
            String target=m.group(1).replaceFirst("^(?:telefon(?:da|dan)|rehberde|kişilerde)\\s+","");lookupContact(target,result);return true;
        }
        return false;
    }
}
