package com.lodoskent.lkqwen;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.speech.tts.UtteranceProgressListener;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Shared app-private, entirely local speech output. No cloud, synthesis worker never blocks UI. */
final class SpeechOutput {
    private static SpeechOutput instance;
    static synchronized SpeechOutput get(Context context){
        if(instance==null)instance=new SpeechOutput(context.getApplicationContext());
        return instance;
    }
    private static final String DIR="neural/";
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService work=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"local-speech-output");t.setDaemon(true);return t;});
    private final AtomicLong serial=new AtomicLong();
    private volatile boolean active,playing,failed,warming;
    private volatile String spoken="";
    private volatile AudioTrack track;
    private OfflineTts neural;
    private GeneratedAudio greeting;
    private int greetingSid=-1;
    private volatile TextToSpeech fallback;
    private volatile boolean fallbackReady;
    private SpeechOutput(Context c){context=c;prefs=c.getSharedPreferences("MainActivity",Context.MODE_PRIVATE);}
    boolean enabled(){return prefs.getBoolean("speak",true);}
    boolean neuralAllowed(){return prefs.getBoolean("neural_terms_accepted",false);}
    boolean active(){return active;}
    boolean playing(){return playing;}
    String spoken(){return spoken;}
    private int sid(){return Math.max(0,Math.min(9,prefs.getInt("voice_style",0)));}
    private boolean valid(long id){return serial.get()==id&&active;}
    void prewarm(){
        if(warming||failed||!enabled()||!neuralAllowed())return;
        warming=true;
        work.execute(()->{try{load();if(greeting==null||greetingSid!=sid()){int id=sid();greeting=synthesize("Efendim, seni dinliyorum.",id);greetingSid=id;}}catch(Throwable e){failed=true;}finally{warming=false;}});
    }
    private void load(){
        if(neural!=null)return;
        if(failed)throw new IllegalStateException("Neural voice unavailable");
        OfflineTtsSupertonicModelConfig v=new OfflineTtsSupertonicModelConfig();
        v.setDurationPredictor(DIR+"duration_predictor.int8.onnx");
        v.setTextEncoder(DIR+"text_encoder.int8.onnx");
        v.setVectorEstimator(DIR+"vector_estimator.int8.onnx");
        v.setVocoder(DIR+"vocoder.int8.onnx");
        v.setTtsJson(DIR+"tts.json");v.setUnicodeIndexer(DIR+"unicode_indexer.bin");v.setVoiceStyle(DIR+"voice.bin");
        OfflineTtsModelConfig model=new OfflineTtsModelConfig();model.setSupertonic(v);model.setNumThreads(3);model.setProvider("cpu");
        OfflineTtsConfig cfg=new OfflineTtsConfig();cfg.setModel(model);cfg.setMaxNumSentences(1);
        neural=new OfflineTts(context.getAssets(),cfg);
    }
    private GeneratedAudio synthesize(String text,int voice){
        GenerationConfig cfg=new GenerationConfig();cfg.setSid(Math.min(voice,Math.max(0,neural.numSpeakers()-1)));cfg.setSpeed(1.0f);cfg.setNumSteps(8);cfg.setExtra(Collections.singletonMap("lang","tr"));
        return neural.generateWithConfig(text,cfg);
    }
    void speak(String raw){
        if(!enabled())return;String clean=SpeechText.clean(raw);
        if(clean.isEmpty())return;
        stop();long id=serial.incrementAndGet();active=true;spoken=clean;
        work.execute(()->{
            try{
                if(!valid(id))return;
                if(!neuralAllowed()||failed){androidFallback(clean,id);return;}
                try{
                    load();
                    // Work sentence-by-sentence: the first sentence can be played before later sentences are generated.
                    for(String part:SpeechText.chunks(raw)){
                        if(!valid(id))break;
                        GeneratedAudio audio;
                        if(part.equals("Efendim, seni dinliyorum.")&&greeting!=null&&greetingSid==sid())audio=greeting;
                        else audio=synthesize(part,sid());
                        if(!valid(id))break;
                        play(audio,id);
                    }
                }catch(Throwable e){
                    if(valid(id)){failed=true;VoiceBridge.status("Yerel doğal ses açılamadı; cihazdaki çevrimdışı ses deneniyor.");androidFallback(clean,id);}
                }
            }finally{if(serial.get()==id){active=false;playing=false;spoken="";}}
        });
    }
    private void play(GeneratedAudio audio,long id)throws Exception{
        float[] pcm=audio.getSamples();int rate=audio.getSampleRate();
        if(pcm==null||pcm.length==0||rate<8000||rate>48000)throw new IllegalStateException("No speech audio");
        int min=AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_FLOAT);
        AudioTrack current=new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(min,rate*4/4)).build();
        try{
            if(current.getState()!=AudioTrack.STATE_INITIALIZED)throw new IllegalStateException("Audio output unavailable");
            if(!valid(id))return;track=current;playing=true;current.play();
            int offset=0;long lastWrite=SystemClock.elapsedRealtime();
            while(offset<pcm.length&&valid(id)){
                int n=current.write(pcm,offset,Math.min(2048,pcm.length-offset),AudioTrack.WRITE_NON_BLOCKING);
                if(n<0){if(!valid(id))break;throw new IllegalStateException("Audio playback failed");}
                if(n==0){if(SystemClock.elapsedRealtime()-lastWrite>5000)throw new IllegalStateException("Audio output stalled");Thread.sleep(10);continue;}offset+=n;lastWrite=SystemClock.elapsedRealtime();
            }
            long deadline=SystemClock.elapsedRealtime()+Math.min(120000,2000+1000L*pcm.length/rate);
            while(valid(id)&&Integer.toUnsignedLong(current.getPlaybackHeadPosition())<offset&&SystemClock.elapsedRealtime()<deadline)Thread.sleep(25);
        }finally{
            if(track==current)track=null;
            try{current.pause();current.flush();}catch(Exception ignored){}
            try{current.release();}catch(Exception ignored){}
            if(serial.get()==id)playing=false;
        }
    }
    private void androidFallback(String clean,long id){
        try{
            CountDownLatch init=new CountDownLatch(1);
            ui.post(()->{
                if(!valid(id)){init.countDown();return;}
                if(fallback!=null&&fallbackReady){init.countDown();return;}
                if(fallback!=null){try{fallback.shutdown();}catch(Exception ignored){}fallback=null;}
                fallback=new TextToSpeech(context,code->{fallbackReady=code==TextToSpeech.SUCCESS;init.countDown();});
            });
            if(!init.await(8,TimeUnit.SECONDS)||!fallbackReady||!valid(id)){VoiceBridge.status("Çevrimdışı Türkçe ses bulunamadı.");return;}
            for(String part:SpeechText.chunks(clean)){
                if(!valid(id))break;
                CountDownLatch done=new CountDownLatch(1);
                ui.post(()->{
                    if(!valid(id)){done.countDown();return;}
                    TextToSpeech t=fallback;if(t==null){done.countDown();return;}
                    Voice best=null;Set<Voice> voices=t.getVoices();
                    if(voices!=null)for(Voice v:voices)if(!v.isNetworkConnectionRequired()&&"tr".equals(v.getLocale().getLanguage())&&(best==null||v.getQuality()>best.getQuality()))best=v;
                    if(best==null||t.setVoice(best)!=TextToSpeech.SUCCESS){VoiceBridge.status("Cihazda çevrimdışı Türkçe ses yok.");if(serial.get()==id)active=false;done.countDown();return;}
                    t.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                        public void onStart(String tag){if(valid(id))playing=true;}
                        public void onDone(String tag){done.countDown();}
                        public void onError(String tag){done.countDown();}
                        public void onStop(String tag,boolean interrupted){done.countDown();}
                    });
                    if(t.speak(part,TextToSpeech.QUEUE_FLUSH,null,"speech-"+id+"-"+SystemClock.elapsedRealtime())!=TextToSpeech.SUCCESS)done.countDown();
                });
                long end=SystemClock.elapsedRealtime()+60000;
                while(valid(id)&&SystemClock.elapsedRealtime()<end&&!done.await(100,TimeUnit.MILLISECONDS)){}
                if(serial.get()==id)playing=false;
            }
        }catch(Exception ignored){}
    }
    void stop(){
        serial.incrementAndGet();active=false;playing=false;spoken="";
        AudioTrack t=track;if(t!=null)try{t.pause();t.flush();}catch(Exception ignored){}
        if(fallback!=null)ui.post(()->{TextToSpeech f=fallback;if(f!=null)try{f.stop();}catch(Exception ignored){}});
    }
}
