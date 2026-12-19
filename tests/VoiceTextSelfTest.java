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
        check("İsmailara.".equals(VoiceText.afterWake("Heymehir. İsmailara.","hey mehir")),"screenshot regression");
        check("".equals(VoiceText.afterWake("Heymehir!","hey mehir")),"joined wake only");
        check("alarm kur".equals(VoiceText.afterWake("hey meh ir alarm kur","hey mehir")),"split wake");
        check(VoiceText.afterWake("Heymehirli","hey mehir")==null,"no partial wake");
        check(VoiceText.afterWake("Bugün Heymehir","hey mehir")==null,"joined in middle does not wake");
        check(!VoiceText.usable("(Gerilim müziği)")&&!VoiceText.usable("Gerilim müziği")&&!VoiceText.usable("[MUSIC]"),"noise labels");
        check("Merhaba".equals(VoiceText.cleanTranscript("(Gerilim müziği) Merhaba")),"clean speech with annotation");
        check("hey mehir ismail ara".equals(VoiceText.chooseTranscript("Heymehir. İsmailara.","hey mehir ismail ara")),"prefer agreeing word boundaries");
        check("".equals(VoiceText.chooseTranscript("(Gerilim müziği)","alarm kur")),"non-speech conflict not a command");
        check("İsmail".equals(VoiceText.joinedCallTarget("İsmailara.")),"joined call target");
        check(VoiceText.joinedCallTarget("Ankara")==null&&VoiceText.joinedCallTarget("İsmail ara")==null,"do not recover normal text");
        check(!VoiceText.usable("Gürültü")&&!VoiceText.usable("Sessizlik")&&!VoiceText.usable("Alkış"),"Standalone acoustic labels");
        System.out.println("VoiceText: all checks passed");
    }
}
