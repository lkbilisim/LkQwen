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
    private static Runnable interrupt;
    private static volatile boolean attached;
    private static volatile String latestStatus="";
    static String latestStatus(){return latestStatus;}
    static boolean attached(){return attached;}
    static void interrupt(){UI.post(()->{if(interrupt!=null)interrupt.run();});}
    static void attach(BiConsumer<String,Boolean> command,Consumer<String> state,Runnable stop){
        result=command;status=state;interrupt=stop;attached=true;state.accept(latestStatus);
        if(pending!=null){String text=pending;long elapsed=SystemClock.elapsedRealtime()-pendingAt;pending=null;if(elapsed<15000)command.accept(text,pendingWake);}
    }
    static void detach(){result=null;status=null;interrupt=null;attached=false;}
    static void status(String text){latestStatus=text;UI.post(()->{if(status!=null)status.accept(latestStatus);});}
    static boolean offer(String text,boolean wakeCommand){ // called only on main thread
        if(result==null){pending=text;pendingWake=wakeCommand;pendingAt=SystemClock.elapsedRealtime();return false;}
        result.accept(text,wakeCommand);return true;
    }
    static void clear(){if(Looper.myLooper()==Looper.getMainLooper())pending=null;else UI.post(()->pending=null);}
}
