package com.lodoskent.lkqwen;

import android.content.Context;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Direct Sherpa-ONNX native API adapter. Same pretrained Turkish transducer
 * for keyword-only standby (c8) and command recognition (c32 + upstream LM). Only one native decoder
 * is instantiated at a time. No wake enrollment or general STT in standby. */
final class SedaVoice implements AutoCloseable {
    static final int RATE=16000;
    private final File dir;
    private KeywordSpotter kws;
    private OnlineStream wakeStream;
    private OnlineRecognizer asr;
    private String phrase;
    SedaVoice(Context c)throws Exception{dir=VoiceAssets.seda(c);}
    private OnlineModelConfig model(boolean command){
        String prefix=command?"command-":"";
        OnlineTransducerModelConfig t=new OnlineTransducerModelConfig();
        t.setEncoder(new File(dir,prefix+"encoder.int8.onnx").getAbsolutePath());
        t.setDecoder(new File(dir,prefix+"decoder.onnx").getAbsolutePath());
        t.setJoiner(new File(dir,prefix+"joiner.int8.onnx").getAbsolutePath());
        OnlineModelConfig cfg=new OnlineModelConfig();cfg.setTransducer(t);
        cfg.setTokens(new File(dir,"tokens.txt").getAbsolutePath());
        cfg.setModelType("zipformer2");cfg.setNumThreads(2);cfg.setProvider("cpu");return cfg;
    }
    void wake(String value)throws Exception{
        if(kws!=null&&value.equals(phrase))return;
        close();String content=WakeTokens.keywords(value,new InputStreamReader(new FileInputStream(new File(dir,"tokens.txt")),StandardCharsets.UTF_8));
        File file=new File(dir,"active-keywords.txt");
        try(OutputStream out=new FileOutputStream(file)){out.write(content.getBytes(StandardCharsets.UTF_8));}
        KeywordSpotterConfig cfg=new KeywordSpotterConfig();
        cfg.setModelConfig(model(false));cfg.setKeywordsFile(file.getAbsolutePath());
        // Use a wider search to retain alternative valid BPE paths; thresholds unchanged.
        cfg.setMaxActivePaths(16);cfg.setKeywordsScore(1.5f);cfg.setKeywordsThreshold(.25f);cfg.setNumTrailingBlanks(1);
        kws=new KeywordSpotter(null,cfg);
        wakeStream=kws.createStream("");phrase=value;
    }
    boolean detect(short[] pcm,int n){
        if(kws==null||wakeStream==null)throw new IllegalStateException("Uyandırma motoru hazır değil.");
        float[] samples=new float[n];for(int i=0;i<n;i++)samples[i]=pcm[i]/32768f;
        wakeStream.acceptWaveform(samples,RATE);
        while(kws.isReady(wakeStream)){
            kws.decode(wakeStream);
            String label=kws.getResult(wakeStream).getKeyword();
            if(!label.isEmpty()){kws.reset(wakeStream);return "wake".equals(label);}
        }
        return false;
    }
    void resetWake(){if(kws!=null&&wakeStream!=null)kws.reset(wakeStream);}
    void listen(){
        if(asr!=null)return;
        close();OnlineRecognizerConfig cfg=new OnlineRecognizerConfig();
        cfg.setModelConfig(model(true));
        OnlineLMConfig lm=new OnlineLMConfig();lm.setModel(new File(dir,"rnnlm.int8.onnx").getAbsolutePath());lm.setScale(.3f);cfg.setLmConfig(lm);
        cfg.setDecodingMethod("modified_beam_search");
        cfg.setHotwordsFile(new File(dir,"assistant-hotwords.txt").getAbsolutePath());cfg.setHotwordsScore(2.0f);
        cfg.setMaxActivePaths(VoiceCapturePolicy.ASR_BEAM);cfg.setEnableEndpoint(false);
        asr=new OnlineRecognizer(null,cfg);
    }
    String recognize(byte[] pcm){
        listen();OnlineStream stream=asr.createStream("");
        try{
            float[] samples=new float[pcm.length/2+VoiceCapturePolicy.TAIL_SAMPLES];
            for(int i=0;i<pcm.length/2;i++){short sample=(short)((pcm[i*2]&255)|(pcm[i*2+1]<<8));samples[i]=sample/32768f;}
            stream.acceptWaveform(samples,RATE);stream.inputFinished();
            while(asr.isReady(stream)){if(Thread.currentThread().isInterrupted())return "";asr.decode(stream);}
            return asr.getResult(stream).getText().trim();
        }finally{stream.release();}
    }
    @Override public void close(){
        if(wakeStream!=null){wakeStream.release();wakeStream=null;}
        if(kws!=null){kws.release();kws=null;}
        if(asr!=null){asr.release();asr=null;}
        phrase=null;
    }
}

