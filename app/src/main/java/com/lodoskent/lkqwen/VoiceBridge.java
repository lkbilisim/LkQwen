package com.lodoskent.lkqwen;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

/** In-process-only command delivery. Never trusts input extras from another app. */
final class VoiceBridge {
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static BiConsumer<String,Boolean> result;
    private static Consumer<String> status;
    private static String pending;
    private static boolean pendingWake;
    private static long pendingAt;
    static volatile boolean busy=false;
    private static volatile long speechUntil;
    static void attach(BiConsumer<String,Boolean> command,Consumer<String> state){
        result=command;status=state;
        if(pending!=null){String text=pending;long elapsed=SystemClock.elapsedRealtime()-pendingAt;pending=null;if(elapsed<120000)command.accept(text,pendingWake);}
    }
    static void detach(){result=null;status=null;}
    static void status(String text){UI.post(()->{if(status!=null)status.accept(text);});}
    static boolean offer(String text,boolean wakeCommand){ // called only on main thread
        if(result==null){pending=text;pendingWake=wakeCommand;pendingAt=SystemClock.elapsedRealtime();return false;}
        result.accept(text,wakeCommand);return true;
    }
    static boolean suppressed(){return busy||SystemClock.elapsedRealtime()<speechUntil;}
    static void speaking(String text){speechUntil=SystemClock.elapsedRealtime()+Math.min(90000,Math.max(1600,text.length()*70L));}
    static void doneSpeaking(){speechUntil=0;}
    static void clear(){pending=null;}
}
