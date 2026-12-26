package com.lodoskent.lkqwen;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.audiofx.*;
import android.os.*;
import java.io.*;
import java.util.*;

/** Opt-in microphone foreground service. Native streaming KWS in standby; local ASR after wake. */
public final class VoiceService extends Service {
    static final String START="com.lodoskent.lkqwen.VOICE_WAKE", MANUAL="com.lodoskent.lkqwen.VOICE_MANUAL", ENROLL="com.lodoskent.lkqwen.VOICE_ENROLL", STOP="com.lodoskent.lkqwen.VOICE_STOP", END="com.lodoskent.lkqwen.VOICE_END";
    static final int ONGOING=601, READY=602;
    static volatile boolean running,wakeRunning,dialogueRunning,manualRunning,enrolling;
    private static volatile VoiceService owner;
    private volatile boolean alive,manualRequested,wake,endRequested,enrollRequested;
    private SpeechOutput speech;
    private boolean echoCancel;
    private double noiseFloor=100;
    private volatile AudioRecord activeRecord;
    private Thread thread;
    private String lastStatus="";
    private volatile boolean engineFailed;
    private String terminalStatus="";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static final int RATE=16000,FRAME=320;
    private android.content.SharedPreferences preferences(){return getSharedPreferences("MainActivity",MODE_PRIVATE);}
    static void request(Context context,String action){
        Intent i=new Intent(context,VoiceService.class).setAction(action);
        if(STOP.equals(action)){context.getSharedPreferences("MainActivity",MODE_PRIVATE).edit().putBoolean("wake_enabled",false).apply();context.stopService(i);}
        else context.startForegroundService(i);
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        String action=i==null?null:i.getAction();
        if(STOP.equals(action)){preferences().edit().putBoolean("wake_enabled",false).apply();stopSelf();return START_NOT_STICKY;}
        boolean permitted=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
        boolean accepted=preferences().getBoolean("neural_terms_seen",false);
        if(action==null){
            if(!VoiceLifecyclePolicy.restore(preferences().getBoolean("wake_enabled",false),permitted,accepted)){stopSelf();return START_NOT_STICKY;}
            action=START;
        }
        if(END.equals(action)){if(!alive){stopSelf();return START_NOT_STICKY;}endRequested=true;enrollRequested=false;manualRequested=false;manualRunning=false;VoiceBridge.clear();if(speech!=null)speech.stop();return restartMode();}
        if(!permitted||!accepted){stopSelf();return START_NOT_STICKY;}
        owner=this;speech=SpeechOutput.get(this);
        if(START.equals(action)||ENROLL.equals(action)){wake=true;preferences().edit().putBoolean("wake_enabled",true).apply();}
        if(ENROLL.equals(action)){wake=true;enrollRequested=true;enrolling=true;manualRequested=false;}
        if(MANUAL.equals(action)){manualRequested=true;manualRunning=true;}
        wakeRunning=wake;
        VoiceBridge.status(wake?"Uyandırma motoru hazırlanıyor...":"Yerel ses motoru hazırlanıyor...");
        try{
            NotificationManager n=getSystemService(NotificationManager.class);
            n.createNotificationChannel(new NotificationChannel("mehir_voice",name()+" · Sesli asistan",NotificationManager.IMPORTANCE_LOW));
            n.createNotificationChannel(new NotificationChannel("mehir_ready",name()+" · Hazır komutlar",NotificationManager.IMPORTANCE_DEFAULT));
            if(Build.VERSION.SDK_INT>=30)startForeground(ONGOING,notice("Ses motorları hazırlanıyor…",true),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(ONGOING,notice("Ses motorları hazırlanıyor…",true));
        }catch(RuntimeException ex){VoiceBridge.status("Android mikrofon hizmetini başlatamadı.");stopSelf();return START_NOT_STICKY;}
        if(!alive){alive=true;running=true;thread=new Thread(this::loop,"mehir-voice");thread.start();}
        else {lastStatus="";}
        return restartMode();
    }
    private int restartMode(){return VoiceLifecyclePolicy.sticky(wake,preferences().getBoolean("wake_enabled",false))?START_STICKY:START_NOT_STICKY;}
    private PendingIntent openIntent(){
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notice(String text,boolean ongoing){
        Notification.Builder b=new Notification.Builder(this,ongoing?"mehir_voice":"mehir_ready")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(name()).setContentText(text)
            .setContentIntent(openIntent()).setOngoing(ongoing).setAutoCancel(!ongoing).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE);
        if(ongoing){
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,VoiceService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(null,"Durdur",stop).build());
            if(dialogueRunning){PendingIntent end=PendingIntent.getService(this,2,new Intent(this,VoiceService.class).setAction(END),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);b.addAction(new Notification.Action.Builder(null,"Sohbeti bitir",end).build());}
        }return b.build();
    }
    private void status(String s){
        if(owner!=this)return;
        String identity=name()+"|"+s;if(identity.equals(lastStatus))return;lastStatus=identity;
        VoiceBridge.status(s);ui.post(()->{if(alive)try{getSystemService(NotificationManager.class).notify(ONGOING,notice(s,true));}catch(RuntimeException ignored){}});
    }
    private boolean unlocked(){
        KeyguardManager k=getSystemService(KeyguardManager.class);return k==null||!k.isDeviceLocked();
    }
    private void publish(String text,boolean wakeCommand){
        if(!VoiceText.usable(text)){status("Konuşma anlaşılamadı. Tekrar söyleyebilirsin.");return;}
        ui.post(()->{
            if(!alive||owner!=this||endRequested)return;
            if(!unlocked()){
                // No automatic execution or secret text on lock screen.
                VoiceBridge.clear();try{getSystemService(NotificationManager.class).notify(READY,notice("Komut için telefonun kilidini açıp tekrar söyle.",false));}catch(RuntimeException ignored){}return;
            }
            if(VoiceBridge.offer(text,wakeCommand))return;
            MehirInteractionService.present();try{getSystemService(NotificationManager.class).notify(READY,notice("Sesli komut hazır. "+name()+" uygulamasını aç.",false));}catch(RuntimeException ignored){}
        });
    }
    private String name(){return preferences().getString("assistant_name","Mehir AI");}
    private String phrase(){return preferences().getString("wake_phrase","hey "+name().toLowerCase(java.util.Locale.forLanguageTag("tr-TR")).split(" ")[0]);}
    private AudioRecord recorder(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)throw new SecurityException("Mikrofon izni yok.");
        int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,RATE*2));
        if(rec.getState()!=AudioRecord.STATE_INITIALIZED){rec.release();throw new IllegalStateException("Mikrofon başlatılamadı");}
        return rec;
    }
    private static final class Capture{
        final byte[] pcm;final boolean overlap;final String spoken;
        Capture(byte[] pcm,boolean overlap,String spoken){this.pcm=pcm;this.overlap=overlap;this.spoken=spoken;}
    }
    /** Longer endpoint for natural pauses; during playback use echo-aware interruption. */
    private Capture capture(AudioRecord rec,long waitMs,boolean dialogue,byte[] wakePrefix)throws Exception{
        short[] frame=new short[FRAME];ArrayDeque<short[]> pre=new ArrayDeque<>();ByteArrayOutputStream out=new ByteArrayOutputStream(16000*2*5);
        long start=SystemClock.elapsedRealtime();int voiced=0,quiet=0,frames=0,speechFrames=0;
        boolean began=false,overlap=false;String spoken="";
        while(alive&&!Thread.currentThread().isInterrupted()){
            if(endRequested||manualRequested||enrollRequested)return null;
            if(dialogue&&!unlocked())return null;
            if(!began&&waitMs>0&&SystemClock.elapsedRealtime()-start>waitMs)return null;
            int n=rec.read(frame,0,frame.length);
            if(n<=0){if(!alive)return null;throw new IOException("Mikrofon verisi okunamadı");}
            boolean playing=speech.playing();
            if(!dialogue&&(speech.active()||VoiceBridge.busy)){
                began=false;pre.clear();out.reset();voiced=quiet=frames=speechFrames=0;
                continue;
            }
            double sum=0;for(int j=0;j<n;j++){double v=frame[j];sum+=v*v;}double rms=Math.sqrt(sum/n);
            double threshold=VoiceCapturePolicy.threshold(noiseFloor,began,playing,echoCancel);
            boolean voice=rms>threshold;
            if(!began&&!voice&&!playing)noiseFloor=.985*noiseFloor+.015*rms;
            if(!began){
                pre.add(Arrays.copyOf(frame,n));while(pre.size()>VoiceCapturePolicy.PRE_ROLL)pre.removeFirst();
                voiced=voice?voiced+1:0;
                if(voiced>=(playing?7:3)){
                    began=true;overlap=playing;spoken=playing?speech.spoken():"";
                    // The recognizer may detect the wake word after the command has started.
                    // Preserve the actual buffered microphone samples, not a reconstructed phrase.
                    if(wakePrefix!=null)out.write(wakePrefix);
                    if(speech.active()&&!playing)speech.stop();
                    for(short[] x:pre)append(out,x,x.length);pre.clear();frames=voiced;speechFrames=voiced;quiet=0;
                }
            }else{
                append(out,frame,n);frames++;if(voice)speechFrames++;quiet=voice?0:quiet+1;
                if(playing){overlap=true;if(spoken.isEmpty())spoken=speech.spoken();}
                // Decode only after capture ends: model loading or inference here
                // would block microphone reads and can discard the start of a command.
                int endpoint=VoiceCapturePolicy.quietFrames(speechFrames);int cap=1250;
                if((quiet>=endpoint&&frames>=10)||frames>=cap){
                    if(out.size()<RATE/2||speechFrames<8)return null;
                    return new Capture(out.toByteArray(),overlap,spoken);
                }
            }
        }return null;
    }
    private static void append(ByteArrayOutputStream out,short[] frame,int n){for(int j=0;j<n;j++){int v=frame[j];out.write(v&255);out.write((v>>>8)&255);}}
    private void beep(){
        try{ToneGenerator t=new ToneGenerator(AudioManager.STREAM_MUSIC,45);t.startTone(ToneGenerator.TONE_PROP_BEEP,130);Thread.sleep(180);t.release();}catch(Exception ignored){}
    }
    private static void pauseRecord(AudioRecord r){
        if(r.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)r.stop();
    }
    private static void resumeRecord(AudioRecord r){
        if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)r.startRecording();
    }
    /** Standby and explicit wake test run only the native keyword detector.
     * Speech-to-text is activated only in DIALOGUE/DICTATION. */
    private enum Mode { WAITING, TEST, ACKNOWLEDGING, DIALOGUE, DICTATION, STOPPED }
    private void mode(Mode mode){
        dialogueRunning=mode==Mode.DIALOGUE||mode==Mode.ACKNOWLEDGING;
        manualRunning=mode==Mode.DICTATION;enrolling=mode==Mode.TEST;
    }
    private void acknowledge(AudioRecord rec,String message)throws InterruptedException{
        pauseRecord(rec);status(message);
        if(speech.enabled()){
            speech.speak(message);
            // Do not recognize the assistant's own greeting or collect a command before it ends.
            long deadline=SystemClock.elapsedRealtime()+12000;
            while(alive&&!endRequested&&!enrollRequested&&!manualRequested&&speech.active()&&SystemClock.elapsedRealtime()<deadline)Thread.sleep(35);
            if(speech.active())speech.stop();
        }else beep();
    }
    private void loop(){
        AudioRecord rec=null;NoiseSuppressor ns=null;AutomaticGainControl agc=null;AcousticEchoCanceler aec=null;
        Mode state=Mode.WAITING;
        long lastTurn=SystemClock.elapsedRealtime(),testUntil=0;
        boolean openedFromWake=false,wakeInitialized=false,wakeMuted=false;
        String profilePhrase=phrase();
        short[] wakeFrame=new short[1600];
        WakeAudioBuffer wakeAudio=new WakeAudioBuffer();
        byte[] wakePrefix=null;
        try(SedaVoice model=new SedaVoice(this)){
            status("Yerel Türkçe ses motoru hazırlanıyor...");
            speech.prewarm();
            rec=recorder();activeRecord=rec;
            try{if(AcousticEchoCanceler.isAvailable()){aec=AcousticEchoCanceler.create(rec.getAudioSessionId());if(aec!=null){aec.setEnabled(true);echoCancel=aec.getEnabled();}}}catch(Exception ignored){}
            try{if(NoiseSuppressor.isAvailable()){ns=NoiseSuppressor.create(rec.getAudioSessionId());if(ns!=null)ns.setEnabled(true);}}catch(Exception ignored){}
            try{if(AutomaticGainControl.isAvailable()){agc=AutomaticGainControl.create(rec.getAudioSessionId());if(agc!=null)agc.setEnabled(true);}}catch(Exception ignored){}
            while(alive&&state!=Mode.STOPPED){
                if(endRequested){
                    endRequested=false;enrollRequested=false;manualRequested=false;wakePrefix=null;wakeAudio.clear();speech.stop();VoiceBridge.clear();
                    state=wake?Mode.WAITING:Mode.STOPPED;mode(state);
                }
                if(enrollRequested){
                    enrollRequested=false;manualRequested=false;speech.stop();VoiceBridge.clear();
                    state=Mode.TEST;testUntil=SystemClock.elapsedRealtime()+30000;mode(state);
                    if(wakeInitialized)model.resetWake();
                }else if(manualRequested){
                    manualRequested=false;wakePrefix=null;wakeAudio.clear();speech.stop();VoiceBridge.clear();
                    // Capture immediately; the recognizer will initialize after recording.
                    resumeRecord(rec);wakeInitialized=false;
                    state=preferences().getBoolean("voice_auto",true)?Mode.DIALOGUE:Mode.DICTATION;
                    openedFromWake=false;lastTurn=SystemClock.elapsedRealtime();mode(state);
                }
                if(state==Mode.STOPPED)break;
                if(state==Mode.WAITING||state==Mode.TEST){
                    if(!wake){state=Mode.STOPPED;mode(state);continue;}
                    String configured=phrase();
                    if(!wakeInitialized||!profilePhrase.equals(configured)){
                        wakeAudio.clear();pauseRecord(rec);status("Uyandırma motoru hazırlanıyor...");
                        model.wake(configured);profilePhrase=configured;wakeInitialized=true;wakeMuted=false;
                    }
                    if(state==Mode.TEST&&SystemClock.elapsedRealtime()>testUntil){state=Mode.WAITING;mode(state);}
                    status(state==Mode.TEST?"Uyandırma testi: “"+profilePhrase+"” de":"Uyandırma bekleniyor: "+profilePhrase);
                    resumeRecord(rec);
                    int n=rec.read(wakeFrame,0,wakeFrame.length);
                    if(n<=0){if(!alive)break;throw new IOException("Mikrofon verisi okunamadı");}
                    if(endRequested||manualRequested||enrollRequested)continue;
                    if(speech.active()||VoiceBridge.busy){
                        wakeAudio.clear();if(!wakeMuted){model.resetWake();wakeMuted=true;}continue;
                    }
                    if(wakeMuted){model.resetWake();wakeMuted=false;}
                    // Keep a small bounded pre-roll so a fast command is not lost
                    // if keyword detection completes after the speaker has continued.
                    wakeAudio.add(wakeFrame,n);
                    // Exact keyword-only native decoder, no speech transcript, no model chat.
                    if(!model.detect(wakeFrame,n))continue;
                    if(!unlocked()){acknowledge(rec,"Devam etmek için telefonun kilidini aç.");state=Mode.WAITING;mode(state);continue;}
                    openedFromWake=true;wakePrefix=wakeAudio.drain();
                    // Do not pause the microphone or load the recognizer before capturing:
                    // the user may already be saying the command after the wake word.
                    status("Seni dinliyorum...");
                    if(speech.enabled())speech.speak("Efendim, seni dinliyorum.");
                    wakeInitialized=false;
                    state=Mode.DIALOGUE;mode(state);lastTurn=SystemClock.elapsedRealtime();continue;
                }
                if((state==Mode.DIALOGUE||state==Mode.DICTATION)&&!unlocked()){
                    speech.stop();VoiceBridge.clear();status("Devam etmek için telefonun kilidini aç.");
                    state=wake?Mode.WAITING:Mode.STOPPED;mode(state);continue;
                }
                if(state==Mode.ACKNOWLEDGING){state=wake?Mode.WAITING:Mode.STOPPED;mode(state);continue;}
                boolean dialogue=state==Mode.DIALOGUE;
                if(dialogue){
                    if(VoiceBridge.busy||speech.active())lastTurn=SystemClock.elapsedRealtime();
                    if(SystemClock.elapsedRealtime()-lastTurn>45000||(!openedFromWake&&!VoiceBridge.attached())){
                        state=wake?Mode.WAITING:Mode.STOPPED;mode(state);continue;
                    }
                }
                if(speech.playing())status("Konuşuyorum · araya girebilirsin");
                else if(VoiceBridge.busy||speech.active())status("Yanıt hazırlanıyor...");
                else status("Seni dinliyorum...");
                resumeRecord(rec);
                Capture c=capture(rec,1500,true,wakePrefix);
                wakePrefix=null;
                if(c==null){
                    if(state==Mode.DICTATION&&SystemClock.elapsedRealtime()-lastTurn>12000){
                        terminalStatus="Konuşma duyulmadı. Mikrofona tekrar dokun.";
                        state=wake?Mode.WAITING:Mode.STOPPED;mode(state);
                    }
                    continue;
                }
                pauseRecord(rec);
                status("Konuşmanı çözümlüyorum...");
                String command=VoiceText.cleanTranscript(model.recognize(c.pcm));
                if(!alive||owner!=this||endRequested||enrollRequested||manualRequested||!unlocked())continue;
                if(c.overlap){
                    // Remove the wake phrase before checking for a loudspeaker echo;
                    // otherwise the retained wake prefix could disguise our greeting.
                    String afterWake=VoiceText.afterWake(command,profilePhrase);
                    if(afterWake!=null)command=VoiceText.cleanTranscript(afterWake);
                    if(SpeechText.resemblesEcho(command,c.spoken))continue;
                    command=VoiceText.cleanTranscript(SpeechText.withoutLeadingEcho(command,c.spoken));
                    if(!VoiceText.usable(command))continue;
                    speech.stop();lastTurn=SystemClock.elapsedRealtime();
                }
                if(VoiceBridge.busy){
                    if(SpeechText.interruption(command)||SpeechText.endSession(command)){VoiceBridge.interrupt();speech.stop();lastTurn=SystemClock.elapsedRealtime();}
                    if(SpeechText.endSession(command)){state=wake?Mode.WAITING:Mode.STOPPED;mode(state);}
                    continue;
                }
                if(speech.active())speech.stop();
                if(!VoiceText.usable(command)){status("Seni anlayamadım, tekrar söyleyebilirsin.");continue;}
                if(SpeechText.endSession(command)){
                    state=wake?Mode.WAITING:Mode.STOPPED;mode(state);speech.speak("Görüşürüz.");status("Sesli sohbet bitti.");
                }else if(SpeechText.interruption(command)){
                    speech.stop();status("Seni dinliyorum.");lastTurn=SystemClock.elapsedRealtime();
                }else{
                    String addressed=VoiceText.afterWake(command,profilePhrase);
                    if(addressed!=null){
                        command=VoiceText.cleanTranscript(addressed);
                        if(command.isEmpty()){lastTurn=SystemClock.elapsedRealtime();acknowledge(rec,"Efendim, seni dinliyorum.");continue;}
                    }
                    publish(command,dialogue);lastTurn=SystemClock.elapsedRealtime();
                    if(state==Mode.DICTATION){state=wake?Mode.WAITING:Mode.STOPPED;mode(state);}
                    Thread.sleep(250);openedFromWake=false;
                }
            }
            pauseRecord(rec);long until=SystemClock.elapsedRealtime()+15000;
            while(alive&&!endRequested&&speech.active()&&SystemClock.elapsedRealtime()<until)Thread.sleep(75);
        }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        catch(Throwable ex){if(alive){engineFailed=true;android.util.Log.e("MehirAIVoice","Yerel Türkçe ses motoru: "+ex.getClass().getSimpleName(),ex);status("Yerel ses motoru açılamadı: "+(ex.getMessage()==null?ex.getClass().getSimpleName():ex.getMessage()));}}
        finally{
            if(ns!=null)try{ns.release();}catch(Exception ignored){}if(agc!=null)try{agc.release();}catch(Exception ignored){}if(aec!=null)try{aec.release();}catch(Exception ignored){}
            if(rec!=null){try{rec.stop();}catch(Exception ignored){}try{rec.release();}catch(Exception ignored){}}
            activeRecord=null;alive=false;
            if(owner==this){running=false;wakeRunning=false;dialogueRunning=false;manualRunning=false;enrolling=false;
                if(!engineFailed)VoiceBridge.status(terminalStatus.isEmpty()?"Dinleme durdu.":terminalStatus);
                ui.post(()->{if(owner==this&&!alive)stopSelf();});
            }
        }
    }
    @Override public void onDestroy(){
        alive=false;wake=false;manualRequested=false;enrollRequested=false;
        if(owner==this){owner=null;running=false;wakeRunning=false;dialogueRunning=false;manualRunning=false;enrolling=false;VoiceBridge.clear();if(speech!=null)speech.stop();if(!engineFailed)VoiceBridge.status(terminalStatus.isEmpty()?"Dinleme durdu.":terminalStatus);}
        AudioRecord r=activeRecord;if(r!=null)try{r.stop();}catch(Exception ignored){}
        if(thread!=null)thread.interrupt();
        // OS teardown is not the user opting out. Keep the persisted wake preference.
        try{stopForeground(STOP_FOREGROUND_REMOVE);}catch(Exception ignored){}super.onDestroy();
    }
}


