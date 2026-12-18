package com.lodoskent.lkqwen;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;

/** The handset tool layer. Only explicit user commands and confirmed allowlisted proposals are routed here. */
final class MobileAssistant {
    static final int MIC_REQUEST=42;
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private final Activity activity;
    private final Consumer<String> status;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady, listening, destroyed;
    private boolean speakEnabled;
    MobileAssistant(Activity activity, Consumer<String> status) {
        this.activity=activity;
        this.status=status;
        speakEnabled=activity.getPreferences(0).getBoolean("speak",false);
    }
    boolean speechEnabled(){ return speakEnabled; }
    boolean isListening(){ return listening; }
    void toggleSpeech(){
        speakEnabled=!speakEnabled;
        activity.getPreferences(0).edit().putBoolean("speak",speakEnabled).apply();
        if(!speakEnabled && tts!=null)tts.stop();
        status.accept(speakEnabled?"Sesli yanıt açık (yerel Türkçe ses gerekir).":"Sesli yanıt kapalı.");
    }
    private Voice offlineTurkishVoice(){
        if(tts==null||tts.getVoices()==null)return null;
        for(Voice v:tts.getVoices())if(!v.isNetworkConnectionRequired()&&"tr".equals(v.getLocale().getLanguage()))return v;
        return null;
    }
    void speak(String value){
        if(destroyed||!speakEnabled||value.isEmpty())return;
        if(tts==null){
            tts=new TextToSpeech(activity, result->activity.runOnUiThread(()->{
                if(destroyed)return;
                ttsReady=result==TextToSpeech.SUCCESS;
                if(ttsReady)speak(value);
                else status.accept("Yerel ses motoru açılamadı.");
            }));
            return;
        }
        if(!ttsReady)return;
        Voice voice=offlineTurkishVoice();
        if(voice==null){status.accept("Çevrimdışı Türkçe ses bulunamadı. Android metin okuma ayarlarından yükleyin.");return;}
        if(tts.setVoice(voice)!=TextToSpeech.SUCCESS){status.accept("Yerel Türkçe ses seçilemedi.");return;}
        tts.speak(value.substring(0,Math.min(value.length(),TextToSpeech.getMaxSpeechInputLength())),
                TextToSpeech.QUEUE_FLUSH,null,"lk-"+System.currentTimeMillis());
    }
    void listen(Consumer<String> result){
        if(destroyed)return;
        if(listening){stopListening();status.accept("Dinleme durduruldu.");return;}
        if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)){
            status.accept("Bu cihazda çevrimdışı konuşma tanıma servisi yok. Metin yazabilirsiniz.");
            return;
        }
        if(activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_REQUEST);
            return;
        }
        if(tts!=null)tts.stop();
        try{
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(android.os.Bundle b){status.accept("Dinliyorum...");}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float v){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){status.accept("Ses çözümleniyor...");}
                public void onError(int error){stopListening();status.accept("Yerel ses tanıma kullanılamadı ("+error+"). Türkçe çevrimdışı konuşma paketini kontrol edin.");}
                public void onResults(android.os.Bundle b){
                    ArrayList<String> matches=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    stopListening();
                    if(matches!=null&&!matches.isEmpty()){
                        result.accept(matches.get(0));
                        status.accept("Ses metne çevrildi. Kontrol edip Gönder'e basın.");
                    }else status.accept("Konuşma anlaşılamadı.");
                }
                public void onPartialResults(android.os.Bundle b){}
                public void onEvent(int event,android.os.Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"tr-TR")
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            listening=true;
            recognizer.startListening(i);
        }catch(RuntimeException ex){stopListening();status.accept("Yerel mikrofon açılamadı: "+ex.getMessage());}
    }
    void stopListening(){
        listening=false;
        SpeechRecognizer r=recognizer;recognizer=null;
        if(r!=null){try{r.cancel();}catch(RuntimeException ignored){}try{r.destroy();}catch(RuntimeException ignored){}}
    }
    void close(){
        destroyed=true;stopListening();
        if(tts!=null){tts.stop();tts.shutdown();tts=null;}
    }
    private String norm(String s){return s.trim().toLowerCase(TR).replaceAll("[.!?]+$","").trim();}
    private void confirm(String title,String description,Runnable action,Consumer<String> result){
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(title).setMessage(description)
                .setNegativeButton("Vazgeç",(d,w)->result.accept("İşlem iptal edildi."))
                .setPositiveButton("Onayla",(d,w)->{try{action.run();result.accept("İstek Android'e gönderildi.");}catch(RuntimeException e){result.accept("İşlem açılamadı: "+e.getMessage());}})
                .create();
        dialog.setOnCancelListener(d->result.accept("İşlem iptal edildi."));
        dialog.show();
    }
    private void launch(Intent i,String title,String desc,Consumer<String> result){
        confirm(title,desc,()->activity.startActivity(i),result);
    }
    private JSONArray notes(){
        try{return new JSONArray(activity.getPreferences(0).getString("assistant_notes","[]"));}catch(Exception ex){return new JSONArray();}
    }
    private void saveNotes(JSONArray a){activity.getPreferences(0).edit().putString("assistant_notes",a.toString()).apply();}
    String memoryContext(){
        JSONArray n=notes();StringBuilder b=new StringBuilder();
        for(int i=n.length()-1;i>=0;i--){
            String s=n.optString(i);
            if(b.length()+s.length()>500)break;
            b.insert(0,s+"\n");
        }
        return b.toString();
    }
    private void openApp(String label,Consumer<String> result){
        String needle=norm(label);
        if(needle.isEmpty()){result.accept("Örnek: YouTube aç");return;}
        Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        ArrayList<ResolveInfo> exact=new ArrayList<>(), partial=new ArrayList<>();
        for(ResolveInfo info:activity.getPackageManager().queryIntentActivities(query,0)){
            String name=norm(info.loadLabel(activity.getPackageManager()).toString());
            if(name.equals(needle))exact.add(info);else if(name.contains(needle))partial.add(info);
        }
        ArrayList<ResolveInfo> found=exact.isEmpty()?partial:exact;
        if(found.isEmpty()){result.accept("Uygulama bulunamadı: "+label);return;}
        if(found.size()>1){
            StringBuilder b=new StringBuilder("Birden fazla uygulama bulundu. Tam adını yazın:\n");
            for(int k=0;k<Math.min(12,found.size());k++)b.append(found.get(k).loadLabel(activity.getPackageManager())).append('\n');
            result.accept(b.toString());return;
        }
        ResolveInfo info=found.get(0);
        String appName=info.loadLabel(activity.getPackageManager()).toString();
        Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(info.activityInfo.packageName,info.activityInfo.name);
        launch(i,"Uygulama aç",appName+" başlatılsın mı?",result);
    }
    private String deviceStatus(){
        ActivityManager manager=(ActivityManager)activity.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(m);
        BatteryManager battery=(BatteryManager)activity.getSystemService(Context.BATTERY_SERVICE);
        int charge=battery==null?-1:battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return String.format(TR,"Cihaz: %s\nAndroid: %s\nPil: %s\nRAM: %.1f GB toplam / %.1f GB kullanılabilir\nBoş uygulama depolama alanı: %.1f GB",
                Build.MODEL,Build.VERSION.RELEASE,(charge>=0&&charge<=100?"%"+charge:"bilinmiyor"),
                m.totalMem/1e9,m.availMem/1e9,activity.getFilesDir().getUsableSpace()/1e9);
    }
    /** Call only for explicit user input or an approved, validated model proposal. */
    boolean handle(String input,Consumer<String> result){
        String s=norm(input);
        if(s.equals("yardım")||s.equals("araçlar")||s.equals("neler yapabilirsin")){
            result.accept("Yerel sohbet: normal bir soru yazın.\nQwen planlayıcı: Görev: istediğiniz işi doğal dilde anlatın (model gerekir).\nTelefon araçları:\n• Telefon durumu / Pil durumu\n• Saat kaç / Bugün hangi gün\n• YouTube aç / Uygulama aç: Kamera\n• Ayarlar aç / Wi-Fi ayarları / Bluetooth ayarları\n• Web ara: konu (tarayıcıyı açar, internet gerekir)\n• 5 dakika zamanlayıcı (saat uygulaması)\n• Hatırla: bilgi / Notlarım / Notlarımı sil\n• Mikrofon ve sesli yanıt düğmeleri. Destek varsa yerel çalışır.");
            return true;
        }
        if(s.matches("(telefon|cihaz|pil|batarya) durumu(nu göster|nu söyle)?")||s.equals("telefonun durumu")||s.equals("pil yüzde kaç")){
            result.accept(deviceStatus());return true;
        }
        if(s.equals("saat kaç")||s.equals("bugün hangi gün")||s.equals("tarih ne")){
            result.accept(DateFormat.getDateTimeInstance(DateFormat.FULL,DateFormat.SHORT,TR).format(new Date()));return true;
        }
        if(s.startsWith("hatırla:")||s.startsWith("not al:")){
            String note=input.substring(input.indexOf(':')+1).trim();
            if(note.isEmpty()||note.length()>500){result.accept("Not 1–500 karakter olmalıdır.");return true;}
            JSONArray n=notes();
            if(n.length()>=50){result.accept("50 not sınırı doldu. Notları temizleyebilirsiniz.");return true;}
            n.put(note);saveNotes(n);result.accept("Yerel hafızaya kaydedildi.");return true;
        }
        if(s.equals("notlarım")||s.equals("hafızam")){
            JSONArray n=notes();StringBuilder b=new StringBuilder();
            for(int i=0;i<n.length();i++)b.append(i+1).append(". ").append(n.optString(i)).append('\n');
            result.accept(n.length()==0?"Henüz kayıtlı not yok.":b.toString());return true;
        }
        if(s.equals("notlarımı sil")||s.equals("hafızayı temizle")){
            AlertDialog d=new AlertDialog.Builder(activity).setTitle("Notları sil?")
                    .setMessage("Bu işlem yalnızca açıkça kaydedilmiş asistan notlarını siler.")
                    .setNegativeButton("Vazgeç",(dialog,w)->result.accept("İptal edildi."))
                    .setPositiveButton("Sil",(dialog,w)->{saveNotes(new JSONArray());result.accept("Notlar silindi.");}).create();
            d.setOnCancelListener(dialog->result.accept("İptal edildi."));d.show();return true;
        }
        if(s.equals("ayarlar aç")||s.equals("ayarları aç")){launch(new Intent(Settings.ACTION_SETTINGS),"Ayarlar","Android ayarları açılsın mı?",result);return true;}
        if(s.equals("wi-fi ayarları")||s.equals("wifi ayarları")){launch(new Intent(Settings.ACTION_WIFI_SETTINGS),"Wi-Fi","Wi-Fi ayarları açılsın mı?",result);return true;}
        if(s.equals("bluetooth ayarları")){launch(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),"Bluetooth","Bluetooth ayarları açılsın mı?",result);return true;}
        if(s.startsWith("web ara:")||s.startsWith("internette ara:")){
            String term=input.substring(input.indexOf(':')+1).trim();
            if(term.isEmpty()){result.accept("Arama konusu yazın.");return true;}
            Uri uri=Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q",term).build();
            launch(new Intent(Intent.ACTION_VIEW,uri),"İnternet araması","Arama tarayıcıya ve arama sağlayıcısına gönderilsin mi?\n"+term,result);return true;
        }
        Matcher timer=Pattern.compile("^(\\d{1,3})\\s*dakika\\s*(zamanlayıcı|sayaç)( kur)?$").matcher(s);
        if(timer.matches()){
            int min=Integer.parseInt(timer.group(1));
            if(min<1||min>180){result.accept("1 ile 180 dakika arasında süre girin.");return true;}
            launch(new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH,min*60).putExtra(AlarmClock.EXTRA_SKIP_UI,false),
                    "Zamanlayıcı",min+" dakika için saat uygulaması açılsın mı?",result);return true;
        }
        if(s.startsWith("uygulama aç:")){openApp(input.substring(input.indexOf(':')+1),result);return true;}
        if(s.endsWith(" aç") && s.length()<65 && !s.contains("\n")){openApp(s.substring(0,s.length()-3),result);return true;}
        return false;
    }
}
