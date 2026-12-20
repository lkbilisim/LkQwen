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
        check(VoiceCapturePolicy.PRE_ROLL==24&&VoiceCapturePolicy.ASR_BEAM==12&&VoiceCapturePolicy.TAIL_SAMPLES==20000,"production capture settings");
        System.out.println("AccessVoice: opt-in matrix, provider scope, unread evidence and capture policy passed");
    }
}
