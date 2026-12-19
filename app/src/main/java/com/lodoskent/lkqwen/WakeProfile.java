package com.lodoskent.lkqwen;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Base64;

/** Private acoustic feature profile, bound to the current phrase; no raw microphone recording is persisted. */
final class WakeProfile {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("mehir_keyword_profile",Context.MODE_PRIVATE);}
    static WakeKeyword load(Context c,String phrase){
        SharedPreferences p=prefs(c);
        if(!VoiceText.normalized(phrase).equals(p.getString("phrase","")))return null;
        try{return WakeKeyword.decode(Base64.getDecoder().decode(p.getString("features","")));}catch(IllegalArgumentException ex){return null;}
    }
    static boolean save(Context c,String phrase,WakeKeyword keyword)throws java.io.IOException{
        String features=Base64.getEncoder().encodeToString(keyword.encode());
        return prefs(c).edit().putString("phrase",VoiceText.normalized(phrase)).putString("features",features).commit();
    }
    static void clear(Context c){prefs(c).edit().clear().apply();}
}
