package com.lodoskent.lkqwen;

import android.content.Context;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import org.json.JSONObject;

/** Host adapter used by the upstream Python agent. Only the local llama server
 * and validation of proposed Android commands are exposed across this boundary. */
public final class UltronTransport {
    interface LocalCompletion { String complete(String body) throws Exception; }
    private final LocalCompletion local;
    UltronTransport(LocalCompletion local) { this.local=local; }
    public String complete(String body) throws Exception { return local.complete(body); }
    public boolean engineReady() { return true; }
    public boolean validateCommand(String command) {
        return command!=null && command.length()<=300 && ActionRouter.allowed(command)
            && !ActionRouter.isCompound(command);
    }
    private static synchronized Python runtime(Context context) {
        if(!Python.isStarted()) Python.start(new AndroidPlatform(context.getApplicationContext()));
        return Python.getInstance();
    }
    JSONObject run(Context context, String input, String history, String name,
                   String memory, boolean task) throws Exception {
        return new JSONObject(runtime(context).getModule("mehir_android")
            .callAttr("run", this, input, history, name, memory, task).toString());
    }
}
