package com.lodoskent.lkqwen;
import android.content.Intent;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import android.os.RemoteException;
/** Compatibility registration for the Android assistant role. External ASR clients are not supported;
 * the assistant's private microphone service owns actual voice processing. */
public final class MehirRecognitionService extends RecognitionService{
    @Override protected void onStartListening(Intent intent,Callback callback){try{callback.error(SpeechRecognizer.ERROR_CLIENT);}catch(RemoteException ignored){}}
    @Override protected void onStopListening(Callback callback){try{callback.error(SpeechRecognizer.ERROR_CLIENT);}catch(RemoteException ignored){}}
    @Override protected void onCancel(Callback callback){}
}
