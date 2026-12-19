package com.lodoskent.lkqwen;
public final class VoiceTextSelfTest {
    static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
    public static void main(String[] args){
        check("karımı ara".equals(VoiceText.afterWake("Hey Mehir, karımı ara","hey mehir")),"inline wake");
        check("".equals(VoiceText.afterWake("Hey Mehir!","hey mehir")),"wake-only phrase");
        check(VoiceText.afterWake("Bugün hey mehir dedim","hey mehir")==null,"wake must begin utterance");
        check("Facebook'u aç".equals(VoiceText.afterWake("Hey Mıtışık Facebook'u aç","hey mıtışık")),"custom Turkish wake word");
        check("sabah 7 ye alarm kur".equals(VoiceText.afterWake("Hey,Mehir: sabah 7 ye alarm kur","hey mehir")),"punctuation and attached name");
        check("alarm kur".equals(VoiceText.afterWake("Ey Mehir, alarm kur","hey mehir")),"Turkish greeting");
        check(VoiceText.maybeWake("hey şehir","hey mehir"),"candidate for Whisper verification");
        check(VoiceText.afterWake("hey şehir alarm kur","hey mehir")==null,"unverified wake cannot execute");
        check(!VoiceText.maybeWake("sabah yediye alarm kur","hey mehir"),"ambient command without wake");
        check(!VoiceText.usable(""),"no blank command");
        System.out.println("VoiceText: all checks passed");
    }
}
