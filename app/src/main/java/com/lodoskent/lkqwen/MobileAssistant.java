package com.lodoskent.lkqwen;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import java.util.Collections;
import java.util.LinkedHashMap;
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
        speakEnabled=activity.getPreferences(0).getBoolean("speak",true);
    }
    boolean speechEnabled(){ return speakEnabled; }
    boolean isListening(){ return listening; }
    void toggleSpeech(){
        speakEnabled=!speakEnabled;
        activity.getPreferences(0).edit().putBoolean("speak",speakEnabled).apply();
        if(!speakEnabled && tts!=null){tts.stop();VoiceBridge.doneSpeaking();}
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
                if(ttsReady){
                    tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
                        @Override public void onStart(String id){}
                        @Override public void onDone(String id){VoiceBridge.doneSpeaking();}
                        @Override public void onError(String id){VoiceBridge.doneSpeaking();}
                    });speak(value);
                }
                else status.accept("Yerel ses motoru açılamadı.");
            }));
            return;
        }
        if(!ttsReady)return;
        Voice voice=offlineTurkishVoice();
        if(voice==null){status.accept("Çevrimdışı Türkçe ses bulunamadı. Android metin okuma ayarlarından yükleyin.");return;}
        if(tts.setVoice(voice)!=TextToSpeech.SUCCESS){status.accept("Yerel Türkçe ses seçilemedi.");return;}
        VoiceBridge.speaking(value);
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
                        status.accept("Ses metne çevrildi.");
                        result.accept(matches.get(0));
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
        if(tts!=null){tts.stop();tts.shutdown();tts=null;}VoiceBridge.doneSpeaking();
    }
    private String norm(String s){return s.trim().toLowerCase(TR).replaceAll("[.!?]+$","").trim();}
    private void launch(Intent i,String title,String desc,Consumer<String> result){
        try{activity.startActivity(i);result.accept(title+" için istek Android'e gönderildi.");}
        catch(RuntimeException e){result.accept(title+" açılamadı. Android uygulamalarını kontrol et.");}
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
    private ArrayList<ResolveInfo> apps(boolean games){
        Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        LinkedHashMap<String,ResolveInfo> unique=new LinkedHashMap<>();
        for(ResolveInfo info:activity.getPackageManager().queryIntentActivities(i,0)){
            if(info.activityInfo==null||activity.getPackageName().equals(info.activityInfo.packageName))continue;
            ApplicationInfo app=info.activityInfo.applicationInfo;
            if(games&&(app==null||(app.category!=ApplicationInfo.CATEGORY_GAME&&(app.flags&ApplicationInfo.FLAG_IS_GAME)==0)))continue;
            unique.putIfAbsent(info.activityInfo.packageName,info);
        }
        ArrayList<ResolveInfo> list=new ArrayList<>(unique.values());
        list.sort((x,y)->String.CASE_INSENSITIVE_ORDER.compare(appLabel(x),appLabel(y)));return list;
    }
    private String appLabel(ResolveInfo info){return info.loadLabel(activity.getPackageManager()).toString();}
    private void startApp(ResolveInfo info,Consumer<String> result){
        String name=appLabel(info);Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(info.activityInfo.packageName,info.activityInfo.name);
        try{activity.startActivity(i);result.accept(name+" açılıyor.");}
        catch(RuntimeException ex){result.accept(name+" açılamadı.");}
    }
    private void pickApps(ArrayList<ResolveInfo> list,String title,Consumer<String> result){
        if(list.isEmpty()){result.accept("Uygulama bulunamadı. Oyunun tam adını söyleyebilirsin.");return;}
        String[] labels=new String[list.size()];for(int i=0;i<labels.length;i++)labels[i]=appLabel(list.get(i));
        AlertDialog d=new AlertDialog.Builder(activity).setTitle(title)
            .setItems(labels,(dialog,index)->startApp(list.get(index),result))
            .setNegativeButton("Vazgeç",(dialog,w)->result.accept("Uygulama seçimi iptal edildi.")).create();
        d.setOnCancelListener(dialog->result.accept("Uygulama seçimi iptal edildi."));d.show();
    }
    private ArrayList<ResolveInfo> findApps(String label){
        String needle=norm(label).replace('’','\'').replaceAll("(?:\\s+(?:uygulamasını|uygulamayı|oyununu|oyunu|uygulaması|oyunu))$","")
            .replaceAll("'(?:[ıiuü]|y[ıiuü]|[ae]|y[ae])$","").trim();
        ArrayList<ResolveInfo> exact=new ArrayList<>(),inflected=new ArrayList<>(),partial=new ArrayList<>();
        if(needle.isEmpty())return exact;
        String shorter=needle.replaceAll("(?:[y]?[ıiuü])$","");
        String alias=needle.equals("face")?"facebook":needle.equals("insta")?"instagram":needle.equals("whatsappı")?"whatsapp":needle;
        for(ResolveInfo info:apps(false)){
            String name=norm(appLabel(info)),pkg=info.activityInfo.packageName.toLowerCase(Locale.ROOT);
            if(name.equals(needle)||name.equals(alias)||pkg.equals(needle))exact.add(info);
            else if(shorter.length()>=2&&name.equals(shorter))inflected.add(info);
            else if(needle.length()>=2&&(name.contains(needle)||name.contains(alias)))partial.add(info);
        }
        return !exact.isEmpty()?exact:!inflected.isEmpty()?inflected:partial;
    }
    private void openApp(String label,Consumer<String> result){
        if(label.trim().isEmpty()){pickApps(apps(false),"Hangi uygulamayı açayım?",result);return;}
        ArrayList<ResolveInfo> found=findApps(label);
        if(found.isEmpty()){result.accept("Uygulama bulunamadı: "+label+". 'Uygulamalarımı göster' diyebilirsin.");return;}
        if(found.size()>1){pickApps(found,"Hangi uygulamayı açayım?",result);return;}
        startApp(found.get(0),result);
    }
    private void appInfo(String label,Consumer<String> result){
        ArrayList<ResolveInfo> found=findApps(label);
        if(found.size()!=1){result.accept("Uygulamanın tam adını belirt.");return;}
        ResolveInfo info=found.get(0);
        launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+info.activityInfo.packageName)),appLabel(info)+" uygulama bilgileri","",result);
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
            result.accept("Yerel sohbet: normal bir soru yazın.\nDoğal dilde komut ver; anlaşılamayan görevleri Qwen planlar (model gerekir).\nTelefon araçları:\n• Telefon durumu / Pil durumu\n• Saat kaç / Bugün hangi gün\n• YouTube aç / Uygulama aç: Kamera\n• Wi-Fi aç / Bluetooth aç / Bluetooth cihazlarını listele / Wi-Fi bağlan\n• Fener aç / Ses %50 / Parlaklığı %60 yap\n• Uygulamalarımı göster / Oyunlarımı göster / Kamera aç / Alarmlarımı göster\n• SMS yaz: numara | metin / Etkinlik ekle: başlık / Haritada ara: yer\n• Web ara: konu (tarayıcıyı açar, internet gerekir)\n• 5 dakika zamanlayıcı / Saat 07:30'da beni uyandır\n• Karımı ara / Kişi adı ara\n• Önemli mailleri raporla / Bildirimleri raporla (ilk Android bildirim erişimi gerekir)\n• Hatırla: bilgi / Notlarım / Notlarımı sil\n• Mikrofon ve sesli yanıt düğmeleri. Destek varsa yerel çalışır.");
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
            launch(new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH,min*60).putExtra(AlarmClock.EXTRA_SKIP_UI,true),
                    "Zamanlayıcı",min+" dakika için saat uygulaması açılsın mı?",result);return true;
        }
        if(s.matches("(?:uygulamalar(?:ımı|ı)? (?:göster|listele)|uygulamalar|uygulama aç|uygulama listesi)")){pickApps(apps(false),"Hangi uygulamayı açayım?",result);return true;}
        if(s.matches("(?:oyunlar(?:ımı|ı)? (?:göster|listele)|oyunlar|oyun aç|oyun listesi)")){pickApps(apps(true),"Hangi oyunu açayım?",result);return true;}
        if(s.startsWith("uygulama bilgisi:")){appInfo(input.substring(input.indexOf(':')+1).trim(),result);return true;}
        if(s.startsWith("uygulama aç:")||s.startsWith("oyun aç:")){openApp(input.substring(input.indexOf(':')+1),result);return true;}
        if(s.startsWith("aç:")){openApp(input.substring(input.indexOf(':')+1),result);return true;}
        if(s.startsWith("aç ")&&s.length()<90){openApp(s.substring(3),result);return true;}
        if(s.endsWith(" aç") && s.length()<65 && !s.contains("\n")){openApp(s.substring(0,s.length()-3),result);return true;}
        if(s.endsWith(" açar mısın")&&s.length()<90){openApp(s.substring(0,s.length()-" açar mısın".length()).trim(),result);return true;}
        if(s.endsWith(" açabilir misin")&&s.length()<90){openApp(s.substring(0,s.length()-" açabilir misin".length()).trim(),result);return true;}
        if(s.matches(".{1,90} (?:gir|başlat|çalıştır)")){openApp(s.substring(0,s.lastIndexOf(' ')),result);return true;}
        return false;
    }
}
