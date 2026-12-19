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
    static final String START="com.lodoskent.lkqwen.VOICE_WAKE", MANUAL="com.lodoskent.lkqwen.VOICE_MANUAL", STOP="com.lodoskent.lkqwen.VOICE_STOP";
    static final int ONGOING=601, READY=602;
    static volatile boolean running,wakeRunning;
    private volatile boolean alive,manualRequested,wake;
    private volatile AudioRecord activeRecord;
    private volatile Process whisperProcess;
    private Thread thread;
    private String lastStatus="";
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
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY;}
        if(START.equals(i.getAction()))wake=true;
        if(MANUAL.equals(i.getAction()))manualRequested=true;
        wakeRunning=wake;
        try{
            NotificationManager n=getSystemService(NotificationManager.class);
            n.createNotificationChannel(new NotificationChannel("mehir_voice","Mehir AI sesli asistan",NotificationManager.IMPORTANCE_LOW));
            n.createNotificationChannel(new NotificationChannel("mehir_ready","Mehir AI hazır komutlar",NotificationManager.IMPORTANCE_DEFAULT));
            if(Build.VERSION.SDK_INT>=29)startForeground(ONGOING,notice("Ses motorları hazırlanıyor…",true),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(ONGOING,notice("Ses motorları hazırlanıyor…",true));
        }catch(RuntimeException ex){VoiceBridge.status("Android mikrofon hizmetini başlatamadı.");stopSelf();return START_NOT_STICKY;}
        if(!alive){alive=true;running=true;thread=new Thread(this::loop,"mehir-voice");thread.start();}
        return START_NOT_STICKY;
    }
    private PendingIntent openIntent(){
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notice(String text,boolean ongoing){
        Notification.Builder b=new Notification.Builder(this,ongoing?"mehir_voice":"mehir_ready")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Mehir AI").setContentText(text)
            .setContentIntent(openIntent()).setOngoing(ongoing).setAutoCancel(!ongoing).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE);
        if(ongoing){
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,VoiceService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(null,"Durdur",stop).build());
        }return b.build();
    }
    private void status(String s){
        if(s.equals(lastStatus))return;lastStatus=s;
        VoiceBridge.status(s);ui.post(()->{if(alive)try{getSystemService(NotificationManager.class).notify(ONGOING,notice(s,true));}catch(RuntimeException ignored){}});
    }
    private boolean unlocked(){
        KeyguardManager k=getSystemService(KeyguardManager.class);return k==null||!k.isDeviceLocked();
    }
    private void publish(String text,boolean wakeCommand){
        if(!VoiceText.usable(text)){status("Konuşma anlaşılamadı. Tekrar söyleyebilirsin.");return;}
        ui.post(()->{
            if(!unlocked()){
                // No automatic execution or secret text on lock screen.
                VoiceBridge.clear();try{getSystemService(NotificationManager.class).notify(READY,notice("Komut için telefonun kilidini açıp tekrar söyle.",false));}catch(RuntimeException ignored){}return;
            }
            if(VoiceBridge.offer(text,wakeCommand))return;
            MehirInteractionService.present();try{getSystemService(NotificationManager.class).notify(READY,notice("Sesli komut hazır. Mehir AI'ı aç.",false));}catch(RuntimeException ignored){}
        });
    }
    private String phrase(){
        return preferences().getString("wake_phrase","hey mehir");
    }
    private AudioRecord recorder(){
        int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,RATE*2));
        if(rec.getState()!=AudioRecord.STATE_INITIALIZED){rec.release();throw new IllegalStateException("Mikrofon başlatılamadı");}
        return rec;
    }
    private static final class Capture{
        final byte[] pcm;Capture(byte[] pcm){this.pcm=pcm;}
    }
    /** Adaptive energy VAD with short pre-roll and end-of-speech silence. */
    private Capture capture(AudioRecord rec,long waitMs,boolean idleWake)throws Exception{
        short[] frame=new short[FRAME];ArrayDeque<short[]> pre=new ArrayDeque<>();ByteArrayOutputStream out=new ByteArrayOutputStream(16000*2*5);
        long start=SystemClock.elapsedRealtime();double floor=100;int voiced=0,quiet=0,frames=0;
        boolean began=false;
        while(alive&&!Thread.currentThread().isInterrupted()){
            if(idleWake&&manualRequested)return null;
            if(!began&&waitMs>0&&SystemClock.elapsedRealtime()-start>waitMs)return null;
            int n=rec.read(frame,0,frame.length);
            if(n<=0){if(!alive)return null;throw new IOException("Mikrofon verisi okunamadı");}
            if(VoiceBridge.suppressed()){
                began=false;pre.clear();out.reset();voiced=quiet=frames=0;
                if(!idleWake&&waitMs>0&&SystemClock.elapsedRealtime()-start>waitMs)return null;
                continue;
            }
            double sum=0;for(int j=0;j<n;j++){double v=frame[j];sum+=v*v;}double rms=Math.sqrt(sum/n);
            double threshold=Math.max(260,Math.min(2200,floor*2.8+85));
            boolean speech=rms>threshold;
            if(!began&&!speech)floor=.98*floor+.02*rms;
            if(!began){
                pre.add(Arrays.copyOf(frame,n));while(pre.size()>12)pre.removeFirst();
                voiced=speech?voiced+1:0;
                if(voiced>=3){began=true;for(short[] x:pre)append(out,x,x.length);pre.clear();frames=voiced;quiet=0;}
            }else{
                append(out,frame,n);frames++;quiet=speech?0:quiet+1;
                if((quiet>=40&&frames>=10)||frames>=700){if(out.size()<RATE/2)return null;return new Capture(out.toByteArray());}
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
            if(!binary.canExecute())return fallback;
            wav=File.createTempFile("mehir-voice-",".wav",getCacheDir());
            String prefix=wav.getAbsolutePath()+".result";out=new File(prefix+".txt");log=new File(prefix+".log");wav(wav,pcm);
            ProcessBuilder pb=new ProcessBuilder(binary.getAbsolutePath(),"-m",model.getAbsolutePath(),"-f",wav.getAbsolutePath(),"-l","tr","-t","3","-ng","-nt","-np","-otxt","-of",prefix);
            pb.redirectErrorStream(true).redirectOutput(log);whisperProcess=pb.start();
            boolean done=whisperProcess.waitFor(20,TimeUnit.SECONDS);
            if(!done){whisperProcess.destroyForcibly();return fallback;}
            if(whisperProcess.exitValue()!=0||!out.isFile()||out.length()>8192)return fallback;
            String value=new String(java.nio.file.Files.readAllBytes(out.toPath()),StandardCharsets.UTF_8).trim()
                .replaceAll("(?i)\\[BLANK_AUDIO\\]|\\[MUSIC\\]|\\[SILENCE\\]","").trim();
            return VoiceText.usable(value)?value:fallback;
        }catch(InterruptedException ex){Thread.currentThread().interrupt();throw ex;}
        catch(Exception ex){return fallback;}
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
        AudioRecord rec=null;NoiseSuppressor ns=null;AutomaticGainControl agc=null;
        try{
            status("Çevrimdışı ses motorları hazırlanıyor...");
            File dir=VoiceAssets.vosk(this);try{VoiceAssets.whisper(this);}catch(Exception ignored){}
            LibVosk.setLogLevel(LogLevel.WARNINGS);
            try(Model model=new Model(dir.getAbsolutePath())){
                rec=recorder();activeRecord=rec;
                try{if(NoiseSuppressor.isAvailable()){ns=NoiseSuppressor.create(rec.getAudioSessionId());if(ns!=null)ns.setEnabled(true);}}catch(Exception ignored){}
                try{if(AutomaticGainControl.isAvailable()){agc=AutomaticGainControl.create(rec.getAudioSessionId());if(agc!=null)agc.setEnabled(true);}}catch(Exception ignored){}
                rec.startRecording();
                while(alive&&(wake||manualRequested)){
                    boolean manual=manualRequested;manualRequested=false;
                    status(manual?"Dinliyorum, komutunu söyle...":"Uyandırma bekleniyor: "+phrase());
                    Capture c=capture(rec,manual?10000:0,!manual);
                    if(c==null){
                        if(manual){status("Konuşma duyulmadı. Mikrofona tekrar dokun.");if(!wake)break;}
                        continue;
                    }
                    // Keep one recording session for ordinary Vosk wake listening.
                    // Pause only for an explicit manual command or plausible/verified wake.
                    if(manual)pauseRecord(rec);
                    String first=recognized(model,c.pcm);
                    if(manual){
                        status("Komut çözümleniyor (Whisper)...");
                        publish(transcribe(c.pcm,first),false);
                        if(!wake)break;
                    }else{
                        String wakePhrase=phrase(),after=VoiceText.afterWake(first,wakePhrase);
                        boolean checked=false;
                        if(after==null&&VoiceText.maybeWake(first,wakePhrase)){
                            pauseRecord(rec);
                            status("Uyandırma sözcüğü doğrulanıyor...");
                            String verified=transcribe(c.pcm,first);
                            after=VoiceText.afterWake(verified,wakePhrase);
                            checked=true;
                        }
                        if(after!=null){
                            pauseRecord(rec);
                            if(after.isEmpty()){
                                status("Uyandım! Komutunu söyle.");beep();
                                if(!alive)break;
                                resumeRecord(rec);
                                Capture cmd=capture(rec,11000,false);pauseRecord(rec);
                                if(cmd!=null){
                                    status("Komut çözümleniyor (Whisper)...");
                                    publish(transcribe(cmd.pcm,recognized(model,cmd.pcm)),true);
                                }else{
                                    status("Komut duyulmadı. Uyandırma kelimesini tekrar söyle.");
                                    Thread.sleep(900);
                                }
                            }else{
                                status("Komut çözümleniyor (Whisper)...");
                                if(!checked){
                                    String full=transcribe(c.pcm,first),improved=VoiceText.afterWake(full,wakePhrase);
                                    if(improved!=null&&!improved.isEmpty())after=improved;
                                }
                                publish(after,true);
                            }
                        }
                    }
                    if(alive&&(wake||manualRequested)&&rec.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING){
                        Thread.sleep(150);if(alive)resumeRecord(rec);
                    }
                }
            }
        }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        catch(Throwable ex){if(alive)status("Yerel ses motoru açılamadı. Mikrofonu ve model kurulumunu kontrol et.");}
        finally{
            if(ns!=null)try{ns.release();}catch(Exception ignored){}if(agc!=null)try{agc.release();}catch(Exception ignored){}
            if(rec!=null){try{rec.stop();}catch(Exception ignored){}try{rec.release();}catch(Exception ignored){}}
            activeRecord=null;alive=false;running=false;wakeRunning=false;ui.post(this::stopSelf);
        }
    }
    @Override public void onDestroy(){
        alive=false;running=false;wakeRunning=false;wake=false;manualRequested=false;
        AudioRecord r=activeRecord;if(r!=null)try{r.stop();}catch(Exception ignored){}
        Process p=whisperProcess;if(p!=null)p.destroyForcibly();if(thread!=null)thread.interrupt();
        preferences().edit().putBoolean("wake_enabled",false).apply();
        try{stopForeground(STOP_FOREGROUND_REMOVE);}catch(Exception ignored){}super.onDestroy();
    }
}
