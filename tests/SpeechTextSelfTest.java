package com.lodoskent.lkqwen;
public final class SpeechTextSelfTest {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        check("Merhaba LodosKent!".equals(SpeechText.clean("**Merhaba LodosKent!** 👋")),"emoji and bold");
        check("Selam Türkiye".equals(SpeechText.clean("Selam Türkiye 🇹🇷")),"flag emoji");
        check("Yüzde kırk".equalsIgnoreCase(SpeechText.clean("%40")),"percentage");
        check("Saat yedi otuz".equals(SpeechText.clean("Saat 07:30")),"clock");
        check("on dokuz Aralık iki bin yirmi altı".equals(SpeechText.clean("19.12.2026")),"date");
        check("Merhaba, dünya.".equals(SpeechText.clean("Merhaba, dünya. 👋😊")),"emoji cluster");
        check(SpeechText.clean("[Site](https://example.com) ```code```").equals("Site"),"markup");
        check(SpeechText.interruption("Bir dakika!"),"barge-in");
        check(SpeechText.endSession("Sohbeti bitir."),"end conversation");
        check(SpeechText.resemblesEcho("seni dinliyorum","Efendim, seni dinliyorum."),"echo rejection");
        check(!SpeechText.resemblesEcho("Instagram'ı aç","Efendim, seni dinliyorum."),"user speech");
        check(SpeechText.chunks("Birinci cümle. İkinci cümle.").size()==2,"sentence playback");
        for(String chunk:SpeechText.chunks("uzunca bir metin ".repeat(60)))check(chunk.length()<=180,"bounded synthesis");
        check("Merhaba dünya".equals(SpeechText.clean("Merhaba👋dünya")),"Emoji does not join words");
        check("Merhaba".equals(SpeechText.clean("Merhaba (el sallama emojisi)")),"Spoken emoji annotation");
        System.out.println("SpeechText: all checks passed");
    }
}
