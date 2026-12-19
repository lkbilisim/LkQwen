package com.lodoskent.lkqwen;
import android.service.voice.VoiceInteractionService;
import android.os.Bundle;
public final class MehirInteractionService extends VoiceInteractionService {
    private static volatile MehirInteractionService active;
    @Override public void onReady(){super.onReady();active=this;}
    @Override public void onShutdown(){if(active==this)active=null;super.onShutdown();}
    @Override public void onDestroy(){if(active==this)active=null;super.onDestroy();}
    static boolean present(){
        MehirInteractionService s=active;if(s==null)return false;
        try{s.showSession(new Bundle(),0);return true;}catch(RuntimeException ex){return false;}
    }
}
