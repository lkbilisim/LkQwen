package com.lodoskent.lkqwen;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.time.*;
import java.util.*;
import org.json.*;

/** Local reminder records and Android AlarmManager; no model-generated schedule. */
final class ReminderStore {
    private static final String PREF="mehir_reminders_v1",CHANNEL="mehir_reminders",FIRE="com.lodoskent.lkqwen.REMINDER_FIRE";
    private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
    private static AlarmManager manager(Context c){return c.getSystemService(AlarmManager.class);}
    private static NotificationManager notifications(Context c){return c.getSystemService(NotificationManager.class);}
    static boolean ready(Context c){
        NotificationChannel ch=notifications(c).getNotificationChannel(CHANNEL);
        return notifications(c).areNotificationsEnabled()&&(ch==null||ch.getImportance()!=NotificationManager.IMPORTANCE_NONE)&&exactAllowed(c);
    }
    static boolean exactAllowed(Context c){return Build.VERSION.SDK_INT<31||manager(c).canScheduleExactAlarms();}
    static void requestExact(Activity a){if(Build.VERSION.SDK_INT>=31)a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+a.getPackageName())));}
    private static PendingIntent pending(Context c,String id,int flags){Intent i=new Intent(c,ReminderReceiver.class).setAction(FIRE).setData(Uri.parse("mehir-reminder:"+id));return PendingIntent.getBroadcast(c,0,i,flags|PendingIntent.FLAG_IMMUTABLE);}
    private static void arm(Context c,String id,long millis){
        if(Build.VERSION.SDK_INT>=31&&!manager(c).canScheduleExactAlarms())throw new SecurityException("Kesin alarm izni yok.");
        manager(c).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,millis,pending(c,id,PendingIntent.FLAG_UPDATE_CURRENT));
    }
    static synchronized String schedule(Context c,ReminderTime.Result r)throws Exception{
        if(!r.complete())throw new IllegalArgumentException("Tarih, saat ve başlık gerekli.");
        ZonedDateTime z=r.when().atZone(ZoneId.systemDefault());
        if(!z.toLocalDateTime().equals(r.when()))throw new IllegalArgumentException("Saat dilimi geçişi nedeniyle bu saat geçerli değil.");
        long millis=z.toInstant().toEpochMilli();if(millis<=System.currentTimeMillis())throw new IllegalArgumentException("Hatırlatıcı zamanı geçmişte.");
        if(!ready(c))throw new SecurityException("Bildirim ve kesin alarm izinlerini aç.");
        if(prefs(c).getAll().size()>=100)throw new IllegalStateException("100 hatırlatıcı sınırı doldu.");
        String id=UUID.randomUUID().toString();
        String json=new JSONObject().put("title",r.title).put("when",millis).put("label",r.display()).toString();
        if(!prefs(c).edit().putString(id,json).commit())throw new IllegalStateException("Hatırlatıcı kaydedilemedi.");
        try{arm(c,id,millis);}catch(RuntimeException ex){if(!prefs(c).edit().remove(id).commit())throw new IllegalStateException("Başarısız hatırlatıcı kaydı temizlenemedi.",ex);throw ex;}
        return r.display()+" için hatırlatıcı planlandı: "+r.title+".";
    }
    private static List<JSONObject> records(Context c){
        List<JSONObject> records=new ArrayList<>();
        for(Map.Entry<String,?> item:prefs(c).getAll().entrySet())try{
            records.add(new JSONObject(String.valueOf(item.getValue())).put("id",item.getKey()));
        }catch(JSONException ignored){}
        records.sort(Comparator.comparingLong(x->x.optLong("when")));
        return records;
    }
    static synchronized String list(Context c){
        List<JSONObject> records=records(c);
        if(records.isEmpty())return "Planlanmış hatırlatıcı yok.";
        StringBuilder b=new StringBuilder("Planlanmış hatırlatıcılar\n");
        for(int i=0;i<records.size();i++){
            JSONObject x=records.get(i);b.append(i+1).append(". ").append(x.optString("label")).append(" — ").append(x.optString("title")).append('\n');
        }
        if(!ready(c))b.append("Uyarı: Bildirim veya kesin alarm izni kapalı.");
        return b.toString();
    }
    static synchronized String cancel(Context c,ReminderCommand request){
        List<JSONObject> all=records(c),matches=new ArrayList<>();
        if(all.isEmpty())return "Planlanmış hatırlatıcı yok.";
        if(request.clarify)return "İptal edilecek hatırlatıcıyı başlığı veya sıra numarasıyla belirt. Hiçbir kayıt değiştirilmedi.\n"+list(c);
        if(request.all)matches.addAll(all);
        else if(request.target.matches("\\d{1,3}")){
            int index=Integer.parseInt(request.target)-1;
            if(index>=0&&index<all.size())matches.add(all.get(index));
        }else for(JSONObject item:all)if(ReminderCommand.matches(request.target,item.optString("title")))matches.add(item);
        if(matches.isEmpty()&&!request.all&&request.target.isEmpty()&&all.size()==1)matches.add(all.get(0));
        if(matches.isEmpty()||(!request.all&&matches.size()>1))return "Hangi hatırlatıcıyı iptal edeyim? Hiçbirini değiştirmedim.\n"+list(c);
        int n=0;
        for(JSONObject item:matches){
            String id=item.optString("id");
            // Delete the durable record first: even a concurrently delivered broadcast is then ignored.
            if(!prefs(c).edit().remove(id).commit())return n+" hatırlatıcı iptal edildi; kalan kayıt silinemedi.";
            PendingIntent pi=pending(c,id,PendingIntent.FLAG_NO_CREATE);
            if(pi!=null){manager(c).cancel(pi);pi.cancel();}
            notifications(c).cancel(id,701);n++;
        }
        return n==1?matches.get(0).optString("title")+" hatırlatıcısı iptal edildi.":n+" hatırlatıcı iptal edildi.";
    }
    static synchronized void fire(Context c,String id){
        if(id==null)return;String value=prefs(c).getString(id,null);if(value==null)return;
        try{
            JSONObject r=new JSONObject(value);if(!notifications(c).areNotificationsEnabled()||(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED))return;
            NotificationManager n=notifications(c);
            n.createNotificationChannel(new NotificationChannel(CHANNEL,"Mehir AI hatırlatıcıları",NotificationManager.IMPORTANCE_HIGH));
            if(n.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
            PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification notice=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Hatırlatıcı").setContentText(r.optString("title")).setStyle(new Notification.BigTextStyle().bigText(r.optString("title")+"\n"+r.optString("label")))
                .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).build();
            n.notify(id,701,notice);prefs(c).edit().remove(id).apply();
        }catch(JSONException|SecurityException ignored){}
    }
    static synchronized void restore(Context c){
        if(!ready(c))return;
        for(String id:new ArrayList<>(prefs(c).getAll().keySet()))try{
            JSONObject r=new JSONObject(prefs(c).getString(id,""));long when=r.getLong("when");
            if(when<=System.currentTimeMillis())fire(c,id);else arm(c,id,when);
        }catch(JSONException|RuntimeException ignored){}
    }
    static boolean isFire(Intent i){return FIRE.equals(i.getAction());}
}
