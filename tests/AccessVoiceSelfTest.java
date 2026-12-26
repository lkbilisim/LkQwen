package com.lodoskent.lkqwen;

import java.util.*;

final class AccessVoiceSelfTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static String row(InboxEvidence.Field field){
        return InboxEvidence.reportRow(Arrays.asList(new InboxEvidence.Field("sender_name","Ayşe"),new InboxEvidence.Field("timestamp","07:55"),new InboxEvidence.Field("message_text","Toplantı bugün"),field));
    }
    public static void main(String[] args){
        for(boolean enabled:new boolean[]{false,true})for(boolean configured:new boolean[]{false,true})for(boolean accepted:new boolean[]{false,true})
            check(MailAccessPolicy.useServer(enabled,configured,accepted)==(enabled&&configured&&accepted),"server opt-in");
        TaskIntent g=TaskIntent.classify("Gmail gelen kutusunu oku");
        TaskIntent both=TaskIntent.classify("E-postalarımı ve mesajlarımı oku");
        check(MailAccessPolicy.matches(g,InboxSources.byPackage("com.google.android.gm")),"Gmail route");
        check(!MailAccessPolicy.matches(g,InboxSources.byPackage("com.microsoft.office.outlook")),"provider isolation");
        check(!MailAccessPolicy.matches(g,InboxSources.byPackage("com.whatsapp")),"mail isolation");
        check(MailAccessPolicy.matches(both,InboxSources.byPackage("com.whatsapp")),"all route");
        check(row(new InboxEvidence.Field("unread_count","0")).isEmpty(),"zero unread");
        check(row(new InboxEvidence.Field("unread_count","")).isEmpty(),"empty unread badge");
        check(row(new InboxEvidence.Field("unread_indicator","false")).isEmpty(),"false unread marker");
        check(row(new InboxEvidence.Field("state","0 unread messages")).isEmpty(),"zero unread description");
        check(row(new InboxEvidence.Field("state","no unread messages")).isEmpty(),"negative unread description");
        check(row(new InboxEvidence.Field("subject","unread messages")).isEmpty(),"subject is not evidence");
        check(row(new InboxEvidence.Field("unread_count","3")).contains("Ayşe"),"positive unread count");
        check(row(new InboxEvidence.Field("row","Okunmamış")).contains("07:55"),"explicit unread");
        check(row(new InboxEvidence.Field("row","Okunmamış doğrulama kodu")).isEmpty(),"sensitive data excluded");
        for(double noise:new double[]{0,100,400,1000,2400}){
            double onset=VoiceCapturePolicy.threshold(noise,false,false,false);
            double continued=VoiceCapturePolicy.threshold(noise,true,false,false);
            check(continued<=onset&&continued>=145,"capture hysteresis");
            check(VoiceCapturePolicy.threshold(noise,false,true,false)==VoiceCapturePolicy.threshold(noise,true,true,false),"playback guard");
        }
        check(VoiceCapturePolicy.quietFrames(60)>VoiceCapturePolicy.quietFrames(30),"adaptive quiet period");
        check(VoiceCapturePolicy.PRE_ROLL==24&&VoiceCapturePolicy.ASR_BEAM==16&&VoiceCapturePolicy.TAIL_SAMPLES==20000,"production capture settings");
        WakeAudioBuffer wake=new WakeAudioBuffer();
        for(short i=0;i<15;i++)wake.add(new short[]{i,(short)-i},2);
        byte[] prefix=wake.drain();
        check(prefix.length==48,"bounded wake audio retains 12 frames");
        check(prefix[0]==3&&prefix[1]==0,"old frames discarded");
        check((prefix[2]&255)==253&&(prefix[3]&255)==255,"signed PCM little endian");
        check(wake.drain().length==0,"drain clears audio");
        check(SpeechText.withoutLeadingEcho("Efendim, seni dinliyorum. Sabah altıya alarm kur", "Efendim, seni dinliyorum.").equals("Sabah altıya alarm kur"),"greeting and command overlap");
        check(SpeechText.withoutLeadingEcho("Sabah altıya alarm kur", "Efendim, seni dinliyorum.").equals("Sabah altıya alarm kur"),"no command rewrite");
        check(SpeechText.resemblesEcho("seni dinliyorum","Efendim, seni dinliyorum."),"assistant echo rejected");
        check(!SpeechText.resemblesEcho("sabah altıya alarm kur","Efendim, seni dinliyorum."),"distinct command retained");
        check(VoiceText.afterWake("Hey Mehir sabah altıya alarm kur","hey mehir").equals("sabah altıya alarm kur"),"wake plus command");
        PlaybackGuard guard=new PlaybackGuard();
        check(!guard.blocked(false,false,0),"idle is open");
        check(guard.blocked(true,false,100),"speaker blocks recognition");
        check(guard.blocked(false,false,599),"speaker decay blocks recognition");
        check(!guard.blocked(false,false,600),"opens after speaker decay");
        check(guard.blocked(false,true,800),"reply preparation blocks recognition");
        check(guard.blocked(true,false,900),"speaker refreshes guard");
        check(guard.blocked(false,false,1399),"tail after last output");
        check(!guard.blocked(false,false,1400),"opens after final output");
        System.out.println("AccessVoice: opt-in matrix, provider scope, unread evidence and capture policy passed");
    }
}
