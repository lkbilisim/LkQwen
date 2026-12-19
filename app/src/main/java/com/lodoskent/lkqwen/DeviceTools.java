package com.lodoskent.lkqwen;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.MediaStore;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Public Android APIs only. Never bypasses a permission, claims a connection, or silently changes protected settings. */
final class DeviceTools {
    static final int BT_PERMISSION=46, TORCH_PERMISSION=47, BT_ENABLE=48;
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private final Activity a;
    private Runnable permissionAction;
    private Consumer<String> permissionReply, enableReply;
    DeviceTools(Activity a){this.a=a;}
    static String norm(String s){return s.trim().toLowerCase(TR).replace('’','\'').replaceAll("[.!?]+$","").trim();}
    private boolean require(String permission,int request,Runnable action,Consumer<String> reply){
        if(a.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED){action.run();return true;}
        permissionAction=action;permissionReply=reply;a.requestPermissions(new String[]{permission},request);return true;
    }
    boolean onPermission(int request,int[] grants){
        if(request!=BT_PERMISSION&&request!=TORCH_PERMISSION)return false;
        Runnable action=permissionAction;Consumer<String> reply=permissionReply;
        permissionAction=null;permissionReply=null;
        if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED&&action!=null)action.run();
        else if(reply!=null)reply.accept("Gerekli Android izni verilmedi.");return true;
    }
    boolean onActivityResult(int request,int result){
        if(request!=BT_ENABLE)return false;
        Consumer<String> reply=enableReply;enableReply=null;
        if(reply!=null)reply.accept(result==Activity.RESULT_OK?"Bluetooth açıldı.":"Bluetooth açılmadı veya istek iptal edildi.");
        return true;
    }
    private boolean launch(Intent intent,String message,Consumer<String> reply){
        try{a.startActivity(intent);reply.accept(message);}
        catch(RuntimeException e){reply.accept("Bu cihazda ilgili Android ekranı açılamadı.");}
        return true;
    }
    private boolean settings(String action,String message,Consumer<String> reply){return launch(new Intent(action),message,reply);}
    private boolean wifi(boolean on,Consumer<String> reply){
        try{
            WifiManager manager=(WifiManager)a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if(manager==null){reply.accept("Bu cihazda Wi-Fi hizmeti bulunamadı.");return true;}
            if(manager.isWifiEnabled()==on){reply.accept("Wi-Fi zaten "+(on?"açık.":"kapalı."));return true;}
            if(Build.VERSION.SDK_INT<29){
                boolean ok=manager.setWifiEnabled(on);
                reply.accept(ok?"Wi-Fi "+(on?"açma":"kapatma")+" isteği gönderildi.":"Wi-Fi değiştirilemedi.");return true;
            }
            return settings(Settings.Panel.ACTION_WIFI,"Android Wi-Fi paneli açıldı. Wi-Fi'yi "+(on?"aç":"kapat")+"; bu Android sürümü doğrudan değiştirmeye izin vermez.",reply);
        }catch(RuntimeException e){return settings(Settings.ACTION_WIFI_SETTINGS,"Wi-Fi ayarlarından işlemi tamamlayabilirsin.",reply);}
    }
    private boolean wifiStatus(Consumer<String> reply){
        try{
            WifiManager manager=(WifiManager)a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            reply.accept(manager==null?"Wi-Fi durumu alınamadı.":"Wi-Fi: "+(manager.isWifiEnabled()?"açık.":"kapalı."));
        }catch(RuntimeException ex){reply.accept("Wi-Fi durumu okunamadı.");}return true;
    }
    private BluetoothAdapter bluetooth(){
        BluetoothManager manager=(BluetoothManager)a.getSystemService(Context.BLUETOOTH_SERVICE);
        return manager==null?null:manager.getAdapter();
    }
    private boolean bluetoothAction(String action,Consumer<String> reply){
        Runnable run=()->{
            if(Build.VERSION.SDK_INT>=31&&a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){reply.accept("Bluetooth izni verilmedi.");return;}
            try{
                BluetoothAdapter b=bluetooth();if(b==null){reply.accept("Bu cihazda Bluetooth bulunamadı.");return;}
                if(action.equals("status")){reply.accept("Bluetooth: "+(b.isEnabled()?"açık.":"kapalı."));return;}
                if(action.equals("list")){
                    if(!b.isEnabled()){reply.accept("Bluetooth kapalı. Önce Bluetooth'u aç.");return;}
                    ArrayList<String> names=new ArrayList<>();for(BluetoothDevice d:b.getBondedDevices()){
                        String name=d.getName();if(name==null||name.isEmpty())name="İsimsiz cihaz";names.add(name);
                    }
                    java.util.Collections.sort(names);reply.accept(names.isEmpty()?"Eşleştirilmiş cihaz yok.":"Eşleştirilmiş Bluetooth cihazları:\n• "+String.join("\n• ",names));return;
                }
                boolean on=action.equals("on");
                if(b.isEnabled()==on){reply.accept("Bluetooth zaten "+(on?"açık.":"kapalı."));return;}
                if(Build.VERSION.SDK_INT<33){
                    boolean ok=on?b.enable():b.disable();reply.accept(ok?"Bluetooth "+(on?"açma":"kapatma")+" isteği gönderildi.":"Bluetooth değiştirilemedi.");return;
                }
                if(on){
                    enableReply=reply;a.startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),BT_ENABLE);
                }else settings(Settings.ACTION_BLUETOOTH_SETTINGS,"Android Bluetooth ayarları açıldı. Bluetooth'u buradan kapat.",reply);
            }catch(SecurityException ex){enableReply=null;reply.accept("Bluetooth izni artık kullanılabilir değil.");}
            catch(RuntimeException ex){enableReply=null;reply.accept("Bluetooth işlemi yapılamadı. Android izinlerini kontrol et.");}
        };
        return Build.VERSION.SDK_INT>=31?require(Manifest.permission.BLUETOOTH_CONNECT,BT_PERMISSION,run,reply):runNow(run);
    }
    private boolean runNow(Runnable r){r.run();return true;}
    private boolean torch(boolean on,Consumer<String> reply){
        return require(Manifest.permission.CAMERA,TORCH_PERMISSION,()->{
            try{
                CameraManager m=(CameraManager)a.getSystemService(Context.CAMERA_SERVICE);
                if(m!=null)for(String id:m.getCameraIdList()){
                    if(Boolean.TRUE.equals(m.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))){
                        m.setTorchMode(id,on);reply.accept(on?"Fener açıldı.":"Fener kapatıldı.");return;
                    }
                }
                reply.accept("Bu cihazda kullanılabilir fener bulunamadı.");
            }catch(Exception ex){reply.accept("Fener şu anda kullanılamıyor. Kamera kullanımda olabilir.");}
        },reply);
    }
    private boolean volume(String s,Consumer<String> reply){
        AudioManager m=(AudioManager)a.getSystemService(Context.AUDIO_SERVICE);
        if(m==null){reply.accept("Ses hizmeti bulunamadı.");return true;}
        try{
            int stream=s.contains("alarm")?AudioManager.STREAM_ALARM:s.contains("zil")?AudioManager.STREAM_RING:AudioManager.STREAM_MUSIC;
            int max=m.getStreamMaxVolume(stream),cur=m.getStreamVolume(stream);
            Integer percent=ActionRouter.percentage(s);
            int level=-1;
            if(s.contains("%")||s.contains("yüzde")){
                if(percent==null||percent>100){reply.accept("Ses yüzdesini 0–100 arasında açıkça söyle.");return true;}
                level=Math.round(max*percent/100f);
            }
            else if(s.contains("artır")||s.contains("arttır")||s.contains("yükselt"))level=Math.min(max,cur+1);
            else if(s.contains("azalt")||s.contains("kıs"))level=Math.max(0,cur-1);
            else if(s.contains("sessiz")||s.contains("kapat"))level=0;
            else if(s.contains("son ses")||s.contains("maksimum"))level=max;
            if(level<0){reply.accept("Ses seviyesi: %"+Math.round(100f*cur/Math.max(1,max)));return true;}
            m.setStreamVolume(stream,level,AudioManager.FLAG_SHOW_UI);
            reply.accept("Ses seviyesi: %"+Math.round(100f*m.getStreamVolume(stream)/Math.max(1,max)));
        }catch(RuntimeException ex){return settings(Settings.ACTION_SOUND_SETTINGS,"Ses ayarları açıldı; sistem değişikliğe izin vermedi.",reply);}
        return true;
    }
    private boolean brightness(String s,Consumer<String> reply){
        Integer parsed=ActionRouter.percentage(s);
        if(parsed==null){if(s.contains("%")||s.contains("yüzde")){reply.accept("Parlaklık yüzdesini 0–100 arasında açıkça söyle.");return true;}return settings(Settings.ACTION_DISPLAY_SETTINGS,"Ekran ayarları açıldı.",reply);}
        int percent=parsed;if(percent>100){reply.accept("Parlaklık yüzdesi 0–100 arasında olmalı.");return true;}
        if(!Settings.System.canWrite(a))return launch(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+a.getPackageName())),"Ekran parlaklığı için Android sistem ayarı yazma izni gerekiyor. İzni verip komutu tekrar söyle.",reply);
        try{
            boolean ok=Settings.System.putInt(a.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            ok&=Settings.System.putInt(a.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,Math.max(1,Math.round(255*percent/100f)));
            reply.accept(ok?"Ekran parlaklığı %"+percent+" olarak ayarlandı.":"Parlaklık ayarlanamadı.");
        }catch(RuntimeException ex){return settings(Settings.ACTION_DISPLAY_SETTINGS,"Ekran ayarları açıldı.",reply);}return true;
    }
    boolean handle(String input,Consumer<String> reply){
        String s=norm(input);
        // Direct system control requires an explicit command, not an explanatory question.
        if(ActionRouter.isInformational(s))return false;
        String w=s.replace("wi-fi","wifi").replace("wi fi","wifi").replace("kablosuz ağ","wifi");
        if(w.matches("wifi(?:['’]?[yiı]{1,2})? (?:aç|açabilir misin|açar mısın|etkinleştir)"))return wifi(true,reply);
        if(w.matches("wifi(?:['’]?[yiı]{1,2})? (?:kapat|devre dışı bırak|kapatır mısın)"))return wifi(false,reply);
        if(w.matches("(?:wifi durumu|wifi açık mı|wifi kapalı mı)"))return wifiStatus(reply);
        if(w.startsWith("wifi")&&(w.contains("ayar")||w.contains("bağlan")||w.contains("ağları")))return settings(Settings.ACTION_WIFI_SETTINGS,"Wi-Fi ayarları açıldı. Ağa bağlanmayı Android ekranından tamamla.",reply);
        if(s.contains("bluetooth")){
            if(s.matches("bluetooth(?:['’]?u)? (?:aç|açabilir misin|açar mısın|etkinleştir)"))return bluetoothAction("on",reply);
            if(s.matches("bluetooth(?:['’]?u)? (?:kapat|devre dışı bırak|kapatır mısın)"))return bluetoothAction("off",reply);
            if(s.matches("bluetooth (?:durumu|açık mı|kapalı mı)"))return bluetoothAction("status",reply);
            if(s.contains("list")||s.contains("cihazları göster")||s.contains("eşleştirilmiş cihaz"))return bluetoothAction("list",reply);
            if(s.contains("bağlan")||s.contains("eşleştir")||s.contains("ayar"))return settings(Settings.ACTION_BLUETOOTH_SETTINGS,"Bluetooth ayarları açıldı. Cihazı seçerek bağlantıyı tamamla; Android genel ses cihazlarını arka planda bağlamaya izin vermez.",reply);
        }
        if((s.contains("fener")||s.contains("el feneri")||s.contains("flash")||s.contains("flaş"))&&(s.matches(".*(?:\\baç\\b|\\byak\\b|açar mısın|açabilir misin)$")))return torch(true,reply);
        if((s.contains("fener")||s.contains("flash")||s.contains("flaş"))&&(s.matches(".*(?:\\bkapat\\b|\\bsöndür\\b|kapatır mısın|kapatabilir misin)$")))return torch(false,reply);
        if(s.startsWith("ses")||s.startsWith("medya sesi")||s.startsWith("zil sesi")||s.startsWith("alarm sesi")){
            if(s.contains("ayarları"))return settings(Settings.ACTION_SOUND_SETTINGS,"Ses ayarları açıldı.",reply);
            if(s.matches(".*(?:artır|arttır|yükselt|azalt|kıs|sessiz|kapat|son ses|maksimum|seviyesi|yüzde|%).*"))return volume(s,reply);
        }
        if(s.contains("parlaklık")||s.contains("parlaklığı")||s.contains("parlaklıgı"))return brightness(s,reply);
        if(s.contains("mobil veri")||s.contains("internet ayarları"))return Build.VERSION.SDK_INT>=29?settings(Settings.Panel.ACTION_INTERNET_CONNECTIVITY,"Android internet paneli açıldı; mobil veri ve Wi-Fi ayarını buradan seç.",reply):settings(Settings.ACTION_WIRELESS_SETTINGS,"Bağlantı ayarları açıldı.",reply);
        if(s.contains("uçak modu"))return settings(Settings.ACTION_AIRPLANE_MODE_SETTINGS,"Uçak modu ayarları açıldı.",reply);
        if(s.contains("hotspot")||s.contains("erişim noktası")||s.contains("internet paylaşımı"))return settings(Settings.ACTION_WIRELESS_SETTINGS,"Bağlantı ayarları açıldı. Erişim noktası bölümünü seç.",reply);
        if(s.contains("konum ayar")||s.matches("(?:gps|konum)(?:u|ı)? (?:aç|kapat)"))return settings(Settings.ACTION_LOCATION_SOURCE_SETTINGS,"Konum ayarları açıldı; Android ekranında tercihini yap.",reply);
        if(s.contains("rahatsız etme"))return settings("android.settings.ZEN_MODE_SETTINGS","Rahatsız etme ayarları açıldı.",reply);
        if(s.contains("pil ayar")||s.contains("pil tasarruf"))return settings(Settings.ACTION_BATTERY_SAVER_SETTINGS,"Pil tasarrufu ayarları açıldı.",reply);
        if(s.contains("ekran ayar"))return settings(Settings.ACTION_DISPLAY_SETTINGS,"Ekran ayarları açıldı.",reply);
        if(s.contains("bildirim ayar"))return settings("android.settings.NOTIFICATION_SETTINGS","Bildirim ayarları açıldı.",reply);
        if(s.contains("depolama ayar"))return settings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS,"Depolama ayarları açıldı.",reply);
        if(s.equals("alarm göster")||s.equals("alarmları göster")||s.equals("alarmlarımı göster")||s.equals("alarm aç"))return settings(AlarmClock.ACTION_SHOW_ALARMS,"Saat uygulamasındaki alarmlar açıldı.",reply);
        if(s.equals("kamera aç")||s.equals("fotoğraf çek")||s.equals("kamerayı aç"))return launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),"Kamera açılıyor; çekimi kamera ekranından yapabilirsin.",reply);
        if(s.equals("video çek")||s.equals("video kamerası aç"))return launch(new Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA),"Video kamerası açılıyor.",reply);
        if(s.equals("dosyalar aç")||s.equals("dosyalarımı aç")||s.equals("dosyaları aç"))return launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),"Android dosya seçicisi açıldı.",reply);
        if(s.equals("sms yaz")||s.equals("mesaj yaz")){reply.accept("Örnek: SMS yaz: 05XXXXXXXXX | Merhaba");return true;}
        if(s.startsWith("mesaj yaz:")||s.startsWith("sms yaz:")){
            String[] args=input.substring(input.indexOf(':')+1).split("\\|",2);
            String number=args.length>0?args[0].trim().replaceAll("[\\s().-]",""):"";
            if(!number.matches("\\+?\\d{7,15}")||args.length!=2||args[1].trim().isEmpty()||args[1].length()>300){reply.accept("Örnek: SMS yaz: 05XXXXXXXXX | Merhaba");return true;}
            return launch(new Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",number,null)).putExtra("sms_body",args[1].trim()),"Mesaj taslağı açıldı. Gönderimi Mesajlar uygulamasında sen yaparsın.",reply);
        }
        if(s.equals("etkinlik ekle")){reply.accept("Etkinlik başlığını belirt: Etkinlik ekle: Toplantı");return true;}
        if(s.startsWith("etkinlik ekle:")){
            String title=input.substring(input.indexOf(':')+1).trim();if(title.isEmpty()){reply.accept("Etkinlik başlığını belirt.");return true;}
            return launch(new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE,title),"Takvim etkinlik taslağı açıldı. Tarih ve saati seçip kaydet.",reply);
        }
        String mapTarget=ActionRouter.searchTarget(input,true);
        if(mapTarget!=null||s.startsWith("haritada ara:")||s.startsWith("yol tarifi:")){
            String target=mapTarget==null?"":mapTarget;if(target.isEmpty()){reply.accept("Yer adını belirt.");return true;}
            return launch(new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+Uri.encode(target))),"Harita araması açıldı. Harita uygulaması bağlantı isteyebilir.",reply);
        }
        return false;
    }
}
