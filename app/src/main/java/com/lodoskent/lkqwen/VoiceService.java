package com.lodoskent.lkqwen;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.audiofx.*;
import android.os.*;
import java.lang.Process;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.LibVosk;
import org.vosk.LogLevel;

/** Opt-in microphone foreground service. VAD gates local recognition; no ambient audio files are kept. */
public final class VoiceService extends Service {
    static final String START="com.lodoskent.lkqwen.VOICE_WAKE", MANUAL="com.lodoskent.lkqwen.VOICE_MANUAL", STOP="com.lodoskent.lkqwen.VOICE_STOP", END="com.lodoskent.lkqwen.VOICE_END";
    static final int ONGOING=601, READY=602;
    static volatile boolean running,wakeRunning,dialogueRunning,manualRunning;
    private static volatile VoiceService owner;
    private volatile boolean alive,manualRequested,wake,endRequested;
    private SpeechOutput speech;
    private boolean echoCancel;
    private double noiseFloor=100;
    private volatile AudioRecord activeRecord;
    private volatile Process whisperProcess;
    private Thread thread;
    private String lastStatus="";
    private volatile boolean engineFailed;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static final int RATE=16000,FRAME=320;
    private android.content.SharedPreferences preferences(){return getSharedPreferences("MainActivity",MODE_PRIVATE);}
    static void request(Context context,String action){
        Intent i=new Intent(context,VoiceService.class).setAction(action);
        if(STOP.equals(action))context.stopService(i);
        else if(Build.VERSION.SDK_INT>=26)context.startForegroundService(i);else context.startService(i);
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||STOP.equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(END.equals(i.getAction())){if(!alive){stopSelf();return START_NOT_STICKY;}endRequested=true;manualRequested=false;manualRunning=false;VoiceBridge.clear();if(speech!=null)speech.stop();Process p=whisperProcess;if(p!=null)p.destroyForcibly();return START_NOT_STICKY;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY;}
        owner=this;speech=SpeechOutput.get(this);
        if(START.equals(i.getAction()))wake=true;
        if(MANUAL.equals(i.getAction())){manualRequested=true;manualRunning=true;}
        wakeRunning=wake;
        VoiceBridge.status(wake?"Uyandırma motoru hazırlanıyor...":"Yerel ses motoru hazırlanıyor...");
        try{
            NotificationManager n=getSystemService(NotificationManager.class);
            n.createNotificationChannel(new NotificationChannel("mehir_voice",name()+" · Sesli asistan",NotificationManager.IMPORTANCE_LOW));
            n.createNotificationChannel(new NotificationChannel("mehir_ready",name()+" · Hazır komutlar",NotificationManager.IMPORTANCE_DEFAULT));
            if(Build.VERSION.SDK_INT>=29)startForeground(ONGOING,notice("Ses motorları hazırlanıyor…",true),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(ONGOING,notice("Ses motorları hazırlanıyor…",true));
        }catch(RuntimeException ex){VoiceBridge.status("Android mikrofon hizmetini başlatamadı.");stopSelf();return START_NOT_STICKY;}
        if(!alive){alive=true;running=true;thread=new Thread(this::loop,"mehir-voice");thread.start();}
        else {lastStatus="";}
        return START_NOT_STICKY;
    }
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
        AudioRecord rec=new AudioRecord(AcousticEchoCanceler.isAvailable()?MediaRecorder.AudioSource.VOICE_COMMUNICATION:MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,RATE*2));
        if(rec.getState()!=AudioRecord.STATE_INITIALIZED){rec.release();throw new IllegalStateException("Mikrofon başlatılamadı");}
        return rec;
    }
    private static final class Capture{
        final byte[] pcm;final boolean overlap;final String spoken;
        Capture(byte[] pcm,boolean overlap,String spoken){this.pcm=pcm;this.overlap=overlap;this.spoken=spoken;}
    }
    /** Longer endpoint for natural pauses; during playback use echo-aware interruption. */
    private Capture capture(AudioRecord rec,Model model,long waitMs,boolean idleWake,boolean dialogue)throws Exception{
        short[] frame=new short[FRAME];ArrayDeque<short[]> pre=new ArrayDeque<>();ByteArrayOutputStream out=new ByteArrayOutputStream(16000*2*5);
        long start=SystemClock.elapsedRealtime();int voiced=0,quiet=0,frames=0,speechFrames=0;
        boolean began=false,overlap=false,cut=false;String spoken="";
        while(alive&&!Thread.currentThread().isInterrupted()){
            if(endRequested||(!began&&idleWake&&manualRequested))return null;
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
            double threshold=Math.max(220,Math.min(2600,noiseFloor*2.6+75));
            if(playing&&!echoCancel)threshold=Math.max(480,threshold*1.5);
            boolean voice=rms>threshold;
            if(!began&&!voice&&!playing)noiseFloor=.985*noiseFloor+.015*rms;
            if(!began){
                pre.add(Arrays.copyOf(frame,n));while(pre.size()>18)pre.removeFirst();
                voiced=voice?voiced+1:0;
                if(voiced>=(playing?7:3)){
                    began=true;overlap=playing;spoken=playing?speech.spoken():"";
                    for(short[] x:pre)append(out,x,x.length);pre.clear();frames=voiced;speechFrames=voiced;quiet=0;
                }
            }else{
                append(out,frame,n);frames++;if(voice)speechFrames++;quiet=voice?0:quiet+1;
                if(playing){overlap=true;if(spoken.isEmpty())spoken=speech.spoken();}
                // With echo cancellation, check the first second of speech and stop the output
                // when it looks like a real interruption rather than the assistant's own voice.
                if(dialogue&&playing&&echoCancel&&!cut&&voice&&frames>=45&&frames%25==0){
                    String partial=recognized(model,out.toByteArray());
                    if(VoiceText.usable(partial)&&!SpeechText.resemblesEcho(partial,spoken)){
                        speech.stop();cut=true;status("Seni dinliyorum...");
                    }
                }
                int endpoint=idleWake?38:65;int cap=idleWake?700:1750;
                if((quiet>=endpoint&&frames>=10)||frames>=cap){
                    if(out.size()<RATE/2||speechFrames<(idleWake?12:8))return null;
                    return new Capture(out.toByteArray(),overlap,spoken);
                }
            }
        }return null;
    }
    private static void append(ByteArrayOutputStream out,short[] frame,int n){for(int j=0;j<n;j++){int v=frame[j];out.write(v&255);out.write((v>>>8)&255);}}
    private static String recognized(Model model,byte[] pcm)throws Exception{
        StringBuilder text=new StringBuilder();
        try(Recognizer r=new Recognizer(model,RATE)){
            for(int i=0;i<pcm.length;i+=6400){
                byte[] b=Arrays.copyOfRange(pcm,i,Math.min(pcm.length,i+6400));
                if(r.acceptWaveForm(b,b.length)){String part=new JSONObject(r.getResult()).optString("text","");if(!part.isEmpty())text.append(part).append(' ');}
            }
            text.append(new JSONObject(r.getFinalResult()).optString("text",""));
        }return text.toString().trim();
    }
    private static void intLE(OutputStream out,int v)throws IOException{out.write(v);out.write(v>>>8);out.write(v>>>16);out.write(v>>>24);}
    private static void shortLE(OutputStream out,int v)throws IOException{out.write(v);out.write(v>>>8);}
    private static void wav(File file,byte[] pcm)throws IOException{
        try(OutputStream out=new FileOutputStream(file)){
            out.write("RIFF".getBytes(StandardCharsets.US_ASCII));intLE(out,36+pcm.length);out.write("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
            intLE(out,16);shortLE(out,1);shortLE(out,1);intLE(out,RATE);intLE(out,RATE*2);shortLE(out,2);shortLE(out,16);
            out.write("data".getBytes(StandardCharsets.US_ASCII));intLE(out,pcm.length);out.write(pcm);
        }
    }
    private String transcribe(byte[] pcm,String fallback)throws Exception{
        File wav=null,out=null,log=null;
        try{
            File model=VoiceAssets.whisper(this),binary=new File(getApplicationInfo().nativeLibraryDir,"libmehirwhisper.so");
            if(!binary.canExecute())return VoiceText.cleanTranscript(fallback);
            wav=File.createTempFile("mehir-voice-",".wav",getCacheDir());
            String prefix=wav.getAbsolutePath()+".result";out=new File(prefix+".txt");log=new File(prefix+".log");wav(wav,pcm);
            ProcessBuilder pb=new ProcessBuilder(binary.getAbsolutePath(),"-m",model.getAbsolutePath(),"-f",wav.getAbsolutePath(),"-l","tr","-t","4","-ng","-nt","-np","-otxt","-of",prefix);
            pb.redirectErrorStream(true).redirectOutput(log);whisperProcess=pb.start();
            boolean done=whisperProcess.waitFor(Math.min(90,Math.max(25,12+3*pcm.length/32000)),TimeUnit.SECONDS);
            if(!done){whisperProcess.destroyForcibly();return VoiceText.cleanTranscript(fallback);}
            if(whisperProcess.exitValue()!=0||!out.isFile()||out.length()>8192)return VoiceText.cleanTranscript(fallback);
            String value=new String(java.nio.file.Files.readAllBytes(out.toPath()),StandardCharsets.UTF_8).trim();
            return VoiceText.chooseTranscript(value,fallback);
        }catch(InterruptedException ex){Thread.currentThread().interrupt();throw ex;}
        catch(Exception ex){return VoiceText.cleanTranscript(fallback);}
        finally{
            Process p=whisperProcess;whisperProcess=null;if(p!=null&&p.isAlive())p.destroyForcibly();
            if(wav!=null)wav.delete();if(out!=null)out.delete();if(log!=null)log.delete();
        }
    }
    private void beep(){
        try{ToneGenerator t=new ToneGenerator(AudioManager.STREAM_MUSIC,45);t.startTone(ToneGenerator.TONE_PROP_BEEP,130);Thread.sleep(180);t.release();}catch(Exception ignored){}
    }
    private static void pauseRecord(AudioRecord r){
        if(r.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)r.stop();
    }
    private static void resumeRecord(AudioRecord r){
        if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)r.startRecording();
    }
    private void loop(){
        AudioRecord rec=null;NoiseSuppressor ns=null;AutomaticGainControl agc=null;AcousticEchoCanceler aec=null;
        boolean dialogue=false,oneShot=false;long lastTurn=SystemClock.elapsedRealtime();boolean openedFromWake=false;long lastFallback=0;
        try{
            status("Yerel ses motorları hazırlanıyor...");
            speech.prewarm();
            File dir=VoiceAssets.vosk(this);try{VoiceAssets.whisper(this);}catch(Exception ignored){}
            LibVosk.setLogLevel(LogLevel.WARNINGS);
            try(Model model=new Model(dir.getAbsolutePath())){
                rec=recorder();activeRecord=rec;
                try{if(AcousticEchoCanceler.isAvailable()){aec=AcousticEchoCanceler.create(rec.getAudioSessionId());if(aec!=null){aec.setEnabled(true);echoCancel=aec.getEnabled();}}}catch(Exception ignored){}
                try{if(NoiseSuppressor.isAvailable()){ns=NoiseSuppressor.create(rec.getAudioSessionId());if(ns!=null)ns.setEnabled(true);}}catch(Exception ignored){}
                try{if(AutomaticGainControl.isAvailable()){agc=AutomaticGainControl.create(rec.getAudioSessionId());if(agc!=null)agc.setEnabled(true);}}catch(Exception ignored){}
                rec.startRecording();
                while(alive){
                    if(endRequested){endRequested=false;dialogue=false;oneShot=false;dialogueRunning=false;manualRunning=false;speech.stop();VoiceBridge.clear();}
                    if(manualRequested){
                        manualRequested=false;dialogue=preferences().getBoolean("voice_auto",true);oneShot=!dialogue;openedFromWake=false;lastTurn=SystemClock.elapsedRealtime();
                        speech.stop();dialogueRunning=dialogue;manualRunning=oneShot;
                    }
                    // A phone lock suspends all continuous command collection. A user may wake again after unlock.
                    if((dialogue||oneShot)&&!unlocked()){dialogue=false;oneShot=false;dialogueRunning=false;manualRunning=false;speech.stop();VoiceBridge.clear();VoiceBridge.status("Devam etmek için telefonun kilidini aç.");}
                    if(dialogue){
                        if(VoiceBridge.busy||speech.active())lastTurn=SystemClock.elapsedRealtime();
                        if(SystemClock.elapsedRealtime()-lastTurn>45000){dialogue=false;dialogueRunning=false;}
                        if(!openedFromWake&&!VoiceBridge.attached()){dialogue=false;dialogueRunning=false;}
                    }
                    if(!dialogue&&!oneShot&&!wake&&!manualRequested){
                        pauseRecord(rec);long until=SystemClock.elapsedRealtime()+15000;
                        while(alive&&speech.active()&&SystemClock.elapsedRealtime()<until&&!manualRequested)Thread.sleep(100);
                        if(manualRequested)continue;break;
                    }
                    boolean inSession=dialogue||oneShot;
                    if(inSession){
                        if(speech.playing())status("Konuşuyorum · araya girebilirsin");
                        else if(VoiceBridge.busy||speech.active())status("Yanıt hazırlanıyor...");
                        else status("Seni dinliyorum...");
                    }else status("Uyandırma bekleniyor: "+phrase());
                    resumeRecord(rec);
                    Capture c=capture(rec,model,inSession?1500:1000,!inSession,inSession);
                    if(c==null){
                        if(oneShot&&SystemClock.elapsedRealtime()-lastTurn>12000){oneShot=false;manualRunning=false;status("Konuşma duyulmadı. Mikrofona tekrar dokun.");}
                        continue;
                    }
                    String first=VoiceText.cleanTranscript(recognized(model,c.pcm));
                    if(!alive||owner!=this||endRequested)continue;
                    if(inSession){
                        if(!unlocked())continue;
                        if(c.overlap){
                            // Never execute an overlapped phone command from loudspeaker audio.
                            // Stop on a real interruption, then collect a clean utterance.
                            if(SpeechText.resemblesEcho(first,c.spoken))continue;
                            if(SpeechText.interruption(first)||SpeechText.endSession(first)||(echoCancel&&VoiceText.usable(first))){
                                speech.stop();lastTurn=SystemClock.elapsedRealtime();
                                if(SpeechText.endSession(first)){dialogue=false;oneShot=false;dialogueRunning=false;manualRunning=false;}
                                else status("Seni dinliyorum; devam et...");
                            }
                            continue;
                        }
                        if(VoiceBridge.busy){
                            if(SpeechText.interruption(first)||SpeechText.endSession(first)){VoiceBridge.interrupt();speech.stop();lastTurn=SystemClock.elapsedRealtime();}
                            if(SpeechText.endSession(first)){dialogue=false;oneShot=false;dialogueRunning=false;manualRunning=false;}
                            continue;
                        }
                        if(speech.active())speech.stop();
                        pauseRecord(rec);status("Konuşmanı çözümlüyorum...");
                        String command=VoiceText.cleanTranscript(transcribe(c.pcm,first));
                        if(!alive||owner!=this||endRequested||!unlocked())continue;
                        String addressed=VoiceText.afterWake(command,phrase());
                        if(addressed!=null){
                            command=VoiceText.cleanTranscript(addressed);
                            if(command.isEmpty()){
                                dialogue=true;oneShot=false;manualRunning=false;dialogueRunning=true;lastTurn=SystemClock.elapsedRealtime();
                                status("Efendim, seni dinliyorum.");if(speech.enabled())speech.speak("Efendim, seni dinliyorum.");else beep();
                                resumeRecord(rec);continue;
                            }
                        }
                        if(!VoiceText.usable(command)){status("Seni anlayamadım, tekrar söyleyebilirsin.");resumeRecord(rec);continue;}
                        if(SpeechText.endSession(command)){
                            dialogue=false;oneShot=false;dialogueRunning=false;manualRunning=false;speech.speak("Görüşürüz.");status("Sesli sohbet bitti.");
                        }else if(SpeechText.interruption(command)){
                            speech.stop();status("Seni dinliyorum.");
                        }else{
                            publish(command,dialogue);lastTurn=SystemClock.elapsedRealtime();
                            if(oneShot){oneShot=false;manualRunning=false;}
                            // Let the UI receive the command before the one-shot service can disappear.
                            // A command may open another app. Follow-up collection pauses there.
                            Thread.sleep(250);
                            openedFromWake=false;
                        }
                        if(alive)resumeRecord(rec);
                        continue;
                    }
                    String wakePhrase=phrase(),after=VoiceText.afterWake(first,wakePhrase);
                    boolean checked=false;
                    // The small Turkish Vosk vocabulary may not recognize a custom name at all.
                    // Quality-first secondary verification of short speech, even when Vosk has no matching token.
                    boolean shortSpeech=c.pcm.length<=RATE*2*6;
                    boolean candidate=VoiceText.maybeWake(first,wakePhrase);
                    long now=SystemClock.elapsedRealtime();
                    if(after==null&&(candidate||(shortSpeech&&now-lastFallback>=3000))){
                        lastFallback=now;
                        pauseRecord(rec);status("Uyandırma sözcüğü doğrulanıyor...");
                        after=VoiceText.afterWake(transcribe(c.pcm,first),wakePhrase);checked=true;
                    }
                    if(after!=null&&after.isEmpty()&&!checked&&c.pcm.length>RATE*2*3){
                        pauseRecord(rec);String improved=VoiceText.afterWake(transcribe(c.pcm,first),wakePhrase);
                        if(improved!=null&&!improved.isEmpty())after=improved;checked=true;
                    }
                    if(!alive||owner!=this||endRequested)continue;
                    if(after!=null&&!unlocked()){
                        // A deliberate wake can acknowledge a locked phone, but never execute or retain a tool request.
                        VoiceBridge.clear();pauseRecord(rec);status("Devam etmek için telefonun kilidini aç.");
                        if(speech.enabled())speech.speak("Devam etmek için telefonun kilidini aç.");else beep();
                        if(alive)resumeRecord(rec);continue;
                    }
                    if(after!=null&&unlocked()){
                        pauseRecord(rec);dialogue=true;dialogueRunning=true;openedFromWake=true;lastTurn=SystemClock.elapsedRealtime();
                        if(after.isEmpty()){
                            status("Efendim, seni dinliyorum.");
                            if(speech.enabled())speech.speak("Efendim, seni dinliyorum.");else beep();
                        }else{
                            status("Komut çözümleniyor...");
                            if(!checked){
                                String improved=VoiceText.afterWake(transcribe(c.pcm,first),wakePhrase);
                                if(improved!=null&&!improved.isEmpty())after=improved;
                            }
                            if(!alive||owner!=this||endRequested||!unlocked())continue;
                            String command=VoiceText.cleanTranscript(after);
                            if(command.isEmpty()){
                                status("Efendim, seni dinliyorum.");if(speech.enabled())speech.speak("Efendim, seni dinliyorum.");else beep();
                            }else publish(command,true);
                            Thread.sleep(200);if(VoiceBridge.attached())openedFromWake=false;
                        }
                    }
                    if(alive)resumeRecord(rec);
                }
            }
        }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        catch(Throwable ex){if(alive){engineFailed=true;status("Yerel ses motoru açılamadı. Mikrofonu ve model kurulumunu kontrol et.");}}
        finally{
            if(ns!=null)try{ns.release();}catch(Exception ignored){}if(agc!=null)try{agc.release();}catch(Exception ignored){}if(aec!=null)try{aec.release();}catch(Exception ignored){}
            if(rec!=null){try{rec.stop();}catch(Exception ignored){}try{rec.release();}catch(Exception ignored){}}
            activeRecord=null;alive=false;
            if(owner==this){running=false;wakeRunning=false;dialogueRunning=false;manualRunning=false;if(!engineFailed)VoiceBridge.status("Dinleme durdu.");ui.post(()->{if(owner==this&&!alive)stopSelf();});}
        }
    }
    @Override public void onDestroy(){
        alive=false;wake=false;manualRequested=false;
        if(owner==this){owner=null;running=false;wakeRunning=false;dialogueRunning=false;manualRunning=false;VoiceBridge.clear();if(speech!=null)speech.stop();if(!engineFailed)VoiceBridge.status("Dinleme durdu.");}
        AudioRecord r=activeRecord;if(r!=null)try{r.stop();}catch(Exception ignored){}
        Process p=whisperProcess;if(p!=null)p.destroyForcibly();if(thread!=null)thread.interrupt();
        preferences().edit().putBoolean("wake_enabled",false).apply();
        try{stopForeground(STOP_FOREGROUND_REMOVE);}catch(Exception ignored){}super.onDestroy();
    }
}
