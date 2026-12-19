package com.lodoskent.lkqwen;
import android.app.KeyguardManager;
import android.content.*;
import android.os.Bundle;
import android.service.voice.*;
public final class MehirSessionService extends VoiceInteractionSessionService {
    @Override public VoiceInteractionSession onNewSession(Bundle args){
        return new VoiceInteractionSession(this){
            @Override public void onPrepareShow(Bundle a,int flags){super.onPrepareShow(a,flags);setUiEnabled(false);}
            @Override public void onShow(Bundle a,int flags){
                super.onShow(a,flags);
                KeyguardManager k=getSystemService(KeyguardManager.class);
                if(k!=null&&k.isDeviceLocked()){hide();return;}
                try{startAssistantActivity(new Intent(MehirSessionService.this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));}
                catch(RuntimeException ex){hide();}
            }
        };
    }
}
