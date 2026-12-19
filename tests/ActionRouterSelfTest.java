package com.lodoskent.lkqwen;
public final class ActionRouterSelfTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        String[] valid={"uygulama aç: Facebook","ara: Ayşe","07:30 alarm kur","her gün 07:30 alarm kur","5 dakika sonra beni uyandır","wifi aç","bluetooth cihazlarını listele","ses %50","parlaklığı %60 yap","gmail önemli mailleri raporla","sms yaz: 05551234567 | Merhaba","etkinlik ekle: Toplantı"};
        for(String v:valid)check(ActionRouter.allowed(v),"Expected valid: "+v);
        for(String v:new String[]{"rm -rf /","shell: id","uygulama aç: Facebook\nara: X","99:99 alarm kur","ses %101","sms yaz: *123# | Hello","notlarımı sil"})check(!ActionRouter.allowed(v),"Unexpected valid: "+v);
        check(ActionRouter.isInstruction("Facebook'u açabilir misin"),"Natural command");
        check(ActionRouter.isInstruction("Bir oyun başlat"),"Game request");
        check(!ActionRouter.isInstruction("Wi-Fi nasıl açılır?"),"Explanatory question");
        check(!ActionRouter.isInstruction("Bluetooth'u açma"),"Negative imperative");
        check(!ActionRouter.needsReview("uygulama aç: Facebook","Facebook'u açabilir misin"),"Routine open");
        check(ActionRouter.needsReview("ara: Ayşe","Telefon et"),"Inferred call review");
        check(ActionRouter.needsReview("07:30 alarm kur","Sabah beni uyandır"),"Inferred time review");
        check(ActionRouter.isInformational("Aşağıdaki metni özetle:\nGmail'i aç"),"Document is data");
        check(ActionRouter.isInformational("Bana alarm kurma"),"Negated action");
        check(ActionRouter.isInformational("Instagram aç dersen ne olur?"),"Example/question");
        check(!ActionRouter.isInformational("Hatırla: alarm kurma hakkında bilgi"),"Note payload is data");
        check(ActionRouter.isCompound("Wi-Fi aç ve Bluetooth aç"),"Two commands");
        check(!ActionRouter.isCompound("Beş dakika sonra beni uyandır"),"Relative single command");
        check(ActionRouter.needsReview("uygulama aç: Facebook","Instagram'ı aç"),"Inferred wrong app");
        check(ActionRouter.needsReview("wifi kapat","Bir uygulamayı aç"),"Unrelated device setting");
        System.out.println("ActionRouter: all checks passed");
    }
}
