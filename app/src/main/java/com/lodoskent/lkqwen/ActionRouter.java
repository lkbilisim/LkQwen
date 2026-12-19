package com.lodoskent.lkqwen;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** A small constrained action grammar; a model response is never a shell command or arbitrary Intent. */
final class ActionRouter {
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private static final Set<String> FIXED=new java.util.HashSet<>(java.util.Arrays.asList(
        "telefon durumu","saat kaç","ayarlar aç","notlarım","uygulamalarımı göster","oyunlarımı göster",
        "wifi aç","wifi kapat","wifi durumu","wifi ayarları","wifi bağlan",
        "bluetooth aç","bluetooth kapat","bluetooth durumu","bluetooth ayarları","bluetooth cihazlarını listele","bluetooth bağlan",
        "fener aç","fener kapat","ses artır","ses azalt","ses seviyesi","ses kapat",
        "ekran ayarları","ses ayarları","mobil veri ayarları","uçak modu ayarları","hotspot ayarları",
        "konum ayarları","rahatsız etme ayarları","pil tasarrufu ayarları","bildirim ayarları","depolama ayarları",
        "kamerayı aç","video çek","dosyaları aç","alarmları göster","gmail önemli mailleri raporla","e-posta bildirimlerini raporla","bildirimleri raporla"));
    private static String norm(String s){return s.toLowerCase(TR).trim().replace('’','\'');}
    static boolean isInstruction(String input){
        String s=norm(input);
        if(s.startsWith("görev:"))return true;
        if(s.contains("nasıl")||s.contains("neden")||s.contains("nedir")||s.contains("ne demek")||
            s.contains("hakkında")||s.contains("anlat")||s.matches(".*(?:\\bkurma\\b|\\barama\\b|\\baçma\\b|\\bkapatma\\b|\\bbağlanma\\b).*"))return false;
        return Pattern.compile("(?:^|[^\\p{L}])(?:aç(?:ar|abilir|ın)?|kapat(?:ır|abilir|ın)?|ara(?:r|yabilir|yın)?|bağlan(?:ır|abilir)?|bağla|eşleştir|uyandır(?:ır|abilir)?|kur(?:ar|abilir)?|hazırla|başlat|çalıştır|gir|göster|listele|ayarla|etkinleştir|devre dışı bırak|raporla|özetle|sesini yükselt|azalt|kıs|yak|söndür|hatırlat|gönder|telefon et)(?:$|[^\\p{L}])").matcher(s).find();
    }
    static boolean allowed(String command){
        if(command==null||command.length()>550||command.contains("\n")||command.contains("\r")||command.indexOf(0)>=0)return false;
        String s=norm(command);
        if(FIXED.contains(s))return true;
        if(s.matches("(?:uygulama aç|uygulama bilgisi|ara|web ara|hatırla|haritada ara|yol tarifi|etkinlik ekle):\\s*[^\\r\\n]{1,150}"))return true;
        if(s.matches("sms yaz:\\s*\\+?[\\d() .-]{7,22}\\s*\\|.{1,300}"))return true;
        if(s.matches("(?:(?:her gün|hafta içi|hafta sonu|sabah|akşam)\\s+)?(?:[01]?\\d|2[0-3])[:.][0-5]\\d(?:'?(?:da|de|ta|te|a|e))?\\s+(?:alarm kur|beni uyandır)"))return true;
        if(s.matches("\\d{1,3}\\s*(?:dakika|saat)\\s*sonra beni uyandır"))return true;
        if(s.matches("\\d{1,3}\\s*dakika\\s*zamanlayıcı(?: kur)?"))return true;
        return s.matches("(?:ses|parlaklığı)\\s*%\\s*(?:100|\\d{1,2})(?: yap)?");
    }
    static boolean needsReview(String command,String original){
        String s=norm(command),o=norm(original);
        // Model-derived calls, alarms, mail access, saving notes and external text need review
        // when the explicit direct parser could not verify the user's target or meaning.
        return s.startsWith("ara:")||s.contains("alarm kur")||s.contains("beni uyandır")||
            (s.equals("gmail önemli mailleri raporla")||s.equals("e-posta bildirimlerini raporla")||s.equals("bildirimleri raporla"))||s.startsWith("hatırla:")||s.startsWith("sms yaz:")||
            s.startsWith("etkinlik ekle:")||s.startsWith("web ara:")||s.startsWith("haritada ara:")||s.startsWith("yol tarifi:")||
            !isInstruction(o);
    }
}
