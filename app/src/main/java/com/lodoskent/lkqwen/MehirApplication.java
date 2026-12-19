package com.lodoskent.lkqwen;

import android.app.Application;

/** Owns the one application-scoped local voice engine. Never retains an Activity or Service. */
public final class MehirApplication extends Application {
    private SpeechOutput speech;
    synchronized SpeechOutput speech(){
        if(speech==null)speech=new SpeechOutput(this);
        return speech;
    }
}
