package com.lodoskent.lkqwen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class WakeKeywordSelfTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    // Deterministic voiced sequences exercise timing/amplitude/noise/format handling;
    // these are not recordings of Turkish users.
    private static byte[] phrase(int[] formants,double speed,double pitch,double amplitude,int noise,long seed){
        int seg=(int)(3800*speed),n=seg*formants.length+6400;
        byte[] out=new byte[n*2];Random r=new Random(seed);
        for(int i=0;i<n;i++){
            int k=i-3200;double sound=0;
            if(k>=0&&k<seg*formants.length){
                int index=k/seg;double t=k/16000.0,position=(k%seg)/(double)seg;
                double envelope=Math.min(1,Math.min(position,1-position)*18);
                double f=formants[index]*pitch;
                sound=envelope*(Math.sin(2*Math.PI*f*t)+.5*Math.sin(2*Math.PI*f*1.91*t)+.26*Math.sin(2*Math.PI*f*3.04*t))*amplitude;
            }
            int v=(int)Math.max(-32000,Math.min(32000,sound+r.nextGaussian()*noise));out[i*2]=(byte)v;out[i*2+1]=(byte)(v>>>8);
        }
        return out;
    }
    private static WakeKeyword train(byte[] a,byte[] b,byte[] c){
        ArrayList<float[][]> samples=new ArrayList<>();
        for(byte[] pcm:new byte[][]{a,b,c}){float[][] f=WakeKeyword.features(pcm);check(f!=null,"valid acoustic features");samples.add(f);}
        WakeKeyword kw=WakeKeyword.train(samples);check(kw!=null,"three consistent samples");return kw;
    }
    public static void main(String[] args)throws Exception{
        int[] wake={420,880,310,1170,630},other={1050,210,1330,270,790};
        byte[] a=phrase(wake,1,1,4500,15,1),b=phrase(wake,.93,1.005,3800,22,2),c=phrase(wake,1.07,.995,5100,27,3);
        WakeKeyword kw=train(a,b,c);
        check(kw.matches(phrase(wake,1.02,1.002,3900,30,5)),"matching pattern with timing and noise variation");
        check(!kw.matches(phrase(other,1,1,4500,25,7)),"different sound sequence must not wake");
        check(!kw.matches(new byte[48000]),"silence must not wake");
        check(!kw.matches(new byte[4000]),"short noise must not wake");
        byte[] corrupt=kw.encode();corrupt[0]^=42;check(WakeKeyword.decode(corrupt)==null,"corrupt profile rejected");
        WakeKeyword restored=WakeKeyword.decode(kw.encode());
        check(restored!=null&&restored.matches(a),"profile round trip");
        if(args.length>=5){
            byte[] actual=Files.readAllBytes(Path.of(args[0]));
            WakeKeyword spoken=train(actual,Files.readAllBytes(Path.of(args[1])),Files.readAllBytes(Path.of(args[2])));
            check(spoken.matches(Files.readAllBytes(Path.of(args[3]))),"real PCM smoke: unseen variation recognized");
            for(int i=4;i<args.length;i++)check(!spoken.matches(Files.readAllBytes(Path.of(args[i]))),"unrelated recorded/synthetic phrase must not wake: "+args[i]);
            System.out.println("WakeKeyword: speech PCM smoke passed (synthetic TTS; physical phone test pending)");
        }
        System.out.println("WakeKeyword: matching, noise rejection and private profile tests passed");
    }
}
