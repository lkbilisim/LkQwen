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
    private static final Pattern VERB=Pattern.compile("(?:^|[^\\p{L}])(?:aç(?:ar|abilir|ın)?|kapat(?:ır|abilir|ın)?|ara(?:r|yabilir|yın)?|bağlan(?:ır|abilir)?|bağla|eşleştir|uyandır(?:ır|abilir)?|kur(?:ar|abilir)?|hazırla|başlat|çalıştır|gir|göster|listele|ayarla|etkinleştir|devre dışı bırak|raporla|özetle|oku(?:r|yabilir)?|kontrol et|bak(?:ar|abilir)?|bul|sil|sesini yükselt|azalt|kıs|yak|söndür|hatırlat|gönder|telefon et)(?:$|[^\\p{L}])");
    private static final Pattern INFO=Pattern.compile("(?iu)(?:^|[^\\p{L}])(?:nasıl|neden|niçin|nedir|ne demek|ne işe|hakkında|anlat(?:ır mısın)?|örnek|dediğimde|dersem|diyelim|açma|kapatma|arama|kurma|uyandırma|bağlanma|yakma|söndürme|yapma|gönderme|etme|istemiyorum|yapmasın|açmasın|aramasın)(?:$|[^\\p{L}])");
    private static boolean structured(String s){return s.matches("(?s)^(?:uygulama aç|oyun aç|uygulama bilgisi|aç|ara|web ara|internette ara|hatırla|not al|haritada ara|yol tarifi|etkinlik ekle|sms yaz|mesaj yaz):\\s*.+");}
    static boolean isInformational(String input){
        if(input==null)return true;
        String s=norm(input);
        if(s.startsWith("görev:"))s=s.substring(6).trim();
        if(structured(s))return false; // target or note body is data, not an instruction.
        if(s.contains("\n")||s.contains("\r")||s.startsWith("aşağıdaki metni")||s.startsWith("şu metni"))return true;
        if(s.matches(".*(?:\"|“|”|«|»).*")&&s.matches(".*(?:dedi|deyince|dersem|diyince|komut|ifade|cümle|örnek).*"))return true;
        return INFO.matcher(s).find()||s.matches(".*(?:\\bdeğil\\b|\\bmisal\\b|\\bne olur\\b).*");
    }
    /** The current planner is one task, not a best-effort guess at a compound request. */
    static boolean isCompound(String input){
        String s=norm(input);if(structured(s))return false;
        java.util.regex.Matcher m=Pattern.compile("\\s+(?:ve|sonra|ardından|ayrıca|daha sonra|bir de)\\s+|[,;]").matcher(s);
        while(m.find())if(VERB.matcher(s.substring(0,m.start())).find()&&VERB.matcher(s.substring(m.end())).find())return true;
        return false;
    }
    static boolean isInstruction(String input){
        String s=norm(input);
        if(isInformational(s))return false;
        if(s.startsWith("görev:")||structured(s))return true;
        return VERB.matcher(s).find();
    }
    /** Keep search intent distinct from the Turkish verb "ara" used for calling people. */
    static String searchTarget(String input,boolean map){
        String s=input==null?"":input.trim().replaceFirst("[.!?]+$","");
        String lower=norm(s);
        String prefix=map?"(?:haritada ara|yol tarifi|haritada|haritalarda|harita(?:da)?)":"(?:web ara|internette ara|internette|webde|google'da|google’da|google da)";
        java.util.regex.Matcher m=Pattern.compile("(?iu)^"+prefix+"\\s*:\\s*(.+)$").matcher(s);
        if(m.matches())return m.group(1).trim();
        m=Pattern.compile("(?iu)^"+prefix+"\\s+(.+?)\\s+(?:ara|bul|göster|arar mısın|arayabilir misin)$").matcher(s);
        if(m.matches())return m.group(1).replaceFirst("(?iu)['’](?:y?[ıiuü])$","").trim();
        return null;
    }
    static boolean isSearch(String input){
        String s=norm(input);
        return s.matches(".*(?:^|[^\\p{L}])(?:haritada|haritalarda|harita|yol tarifi|web|webde|internette|internet|google)(?:$|[^\\p{L}]).*");
    }
    static Integer percentage(String input){
        String s=norm(input);
        java.util.regex.Matcher m=Pattern.compile("(?:%\\s*(\\d{1,3})|(\\d{1,3})\\s*%)").matcher(s);
        if(m.find())return Integer.parseInt(m.group(1)!=null?m.group(1):m.group(2));
        m=Pattern.compile("(?iu)(?:^|\\s)yüzde\\s+(.+?)(?:\\s+(?:yap|ayarla|çıkar|getir|olsun|düşür|yükselt|kıs|artır|azalt))?$").matcher(s);
        if(!m.find())return null;int n=AlarmTime.number(m.group(1));return n<0?null:n;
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
        // Only a small set of read-only actions and an exact, explicitly named app may bypass review.
        if(!isInstruction(o))return true;
        if(s.matches("(?:telefon durumu|saat kaç|wifi durumu|bluetooth durumu|ses seviyesi|notlarım|uygulamalarımı göster|oyunlarımı göster|bluetooth cihazlarını listele)"))return false;
        if(s.startsWith("uygulama aç:")){
            String target=s.substring(s.indexOf(':')+1).trim();
            String plain=o.replaceFirst("^(?:lütfen\\s+)?(?:uygulama aç:\\s*|aç\\s+)","")
                .replaceFirst("\\s+(?:aç|açar mısın|açabilir misin|başlat|çalıştır|gir)$","")
                .replaceFirst("'(?:[ıiuü]|y[ıiuü]|[ae]|y[ae])$","").trim();
            return !target.equals(plain);
        }
        return true;
    }
}
