package com.lodoskent.lkqwen;

import java.io.*;
import java.util.*;

/**
 * User-enrolled acoustic keyword detector. Works on 16 kHz PCM, not text.
 * No transcript, network, microphone ownership or tool access. Not speaker authentication.
 * Cepstral features plus constrained dynamic time warping are intentionally small and local.
 */
final class WakeKeyword {
    static final int SAMPLE_RATE=16000, SAMPLES=3;
    private static final int FFT=512, FRAME=400, STEP=160, BANDS=24, CEPSTRA=12, DIM=CEPSTRA*2;
    private static final int MIN_FRAMES=35, MAX_FRAMES=300;
    private static final float MAX_PAIR=.38f, MAX_THRESHOLD=.31f, MIN_THRESHOLD=.13f;
    private static final float[] WINDOW=new float[FRAME];
    private static final int[] MEL=new int[BANDS+2];
    private static final float[][] DCT=new float[CEPSTRA][BANDS];
    static {
        for(int i=0;i<FRAME;i++)WINDOW[i]=(float)(.54-.46*Math.cos(2*Math.PI*i/(FRAME-1)));
        double high=2595*Math.log10(1+7600.0/700),low=2595*Math.log10(1+150.0/700);
        for(int i=0;i<MEL.length;i++){
            double hz=700*(Math.pow(10,(low+(high-low)*i/(MEL.length-1))/2595)-1);
            MEL[i]=Math.max(1,Math.min(FFT/2,(int)Math.floor((FFT+1)*hz/SAMPLE_RATE)));
        }
        for(int k=0;k<CEPSTRA;k++)for(int j=0;j<BANDS;j++)DCT[k][j]=(float)Math.cos(Math.PI*(k+1)*(j+.5)/BANDS);
    }
    private final float[][][] templates;
    private final float threshold;
    private WakeKeyword(float[][][] templates,float threshold){this.templates=templates;this.threshold=threshold;}

    /** Trims silence, keeps the full phrase, rejects tiny sounds, long speech and clipped input. */
    static float[][] features(byte[] pcm){
        if(pcm==null||pcm.length<16000||pcm.length>128000||(pcm.length&1)!=0)return null;
        int count=pcm.length/2;
        float[] x=new float[count];int clipping=0;
        for(int i=0;i<count;i++){
            short s=(short)((pcm[i*2]&255)|(pcm[i*2+1]<<8));x[i]=s/32768f;
            if(Math.abs((int)s)>=32750)clipping++;
        }
        if(clipping>count/18)return null;
        float peak=0;float[] level=new float[Math.max(1,(count-FRAME)/STEP+1)];
        for(int f=0;f<level.length;f++){
            double sum=0;int offset=f*STEP;
            for(int i=0;i<FRAME&&offset+i<count;i++)sum+=x[offset+i]*x[offset+i];
            level[f]=(float)Math.sqrt(sum/FRAME);peak=Math.max(peak,level[f]);
        }
        if(peak<.008f)return null;
        float gate=Math.max(.003f,peak*.10f);int from=0,to=level.length-1;
        while(from<level.length&&level[from]<gate)from++;
        while(to>=from&&level[to]<gate)to--;
        int voiced=0;for(int i=from;i<=to;i++)if(level[i]>=gate)voiced++;
        if(voiced<20)return null;
        from=Math.max(0,from-3);to=Math.min(level.length-1,to+3);
        int n=to-from+1;if(n<MIN_FRAMES||n>MAX_FRAMES)return null;
        float[][] c=new float[n][CEPSTRA];
        double[] re=new double[FFT],im=new double[FFT];float[] log=new float[BANDS];
        float[] mean=new float[CEPSTRA];
        for(int f=0;f<n;f++){
            Arrays.fill(re,0);Arrays.fill(im,0);int offset=(from+f)*STEP;
            for(int i=0;i<FRAME;i++){int p=offset+i;if(p<count)re[i]=(x[p]-.97*(p>0?x[p-1]:0))*WINDOW[i];}
            fft(re,im);
            for(int k=0;k<BANDS;k++){
                double sum=0;int a=MEL[k],b=MEL[k+1],d=MEL[k+2];
                for(int j=a;j<d;j++){
                    double weight=j<b?(j-a)/(double)Math.max(1,b-a):(d-j)/(double)Math.max(1,d-b);
                    sum+=weight*(re[j]*re[j]+im[j]*im[j]);
                }log[k]=(float)Math.log(Math.max(1e-10,sum));
            }
            for(int k=0;k<CEPSTRA;k++){
                float sum=0;for(int j=0;j<BANDS;j++)sum+=log[j]*DCT[k][j];
                c[f][k]=sum;mean[k]+=sum/n;
            }
        }
        float[][] result=new float[n][DIM];
        // Mean normalization reduces channel/room bias; retain spectral transitions.
        for(int f=0;f<n;f++){
            double norm=0;
            for(int k=0;k<CEPSTRA;k++){
                float a=c[f][k]-mean[k],delta=(c[Math.min(n-1,f+2)][k]-c[Math.max(0,f-2)][k])*.5f;
                result[f][k]=a;result[f][k+CEPSTRA]=delta;norm+=a*a+delta*delta;
            }
            float scale=(float)(1/Math.sqrt(Math.max(1e-6,norm)));
            for(int k=0;k<DIM;k++)result[f][k]*=scale;
        }
        return result;
    }
    private static void fft(double[] re,double[] im){
        for(int i=1,j=0;i<FFT;i++){
            int bit=FFT>>1;for(; (j&bit)!=0;bit>>=1)j^=bit;j^=bit;
            if(i<j){double a=re[i];re[i]=re[j];re[j]=a;}
        }
        for(int len=2;len<=FFT;len<<=1){
            double angle=-2*Math.PI/len,wr0=Math.cos(angle),wi0=Math.sin(angle);
            for(int base=0;base<FFT;base+=len){
                double wr=1,wi=0;
                for(int j=0;j<len/2;j++){
                    int u=base+j,v=u+len/2;double r=re[v]*wr-im[v]*wi,s=re[v]*wi+im[v]*wr;
                    re[v]=re[u]-r;im[v]=im[u]-s;re[u]+=r;im[u]+=s;
                    double next=wr*wr0-wi*wi0;wi=wr*wi0+wi*wr0;wr=next;
                }
            }
        }
    }
    private static float distance(float[][] a,float[][] b){
        if(a==null||b==null||a.length<b.length*.62||a.length>b.length*1.62)return Float.POSITIVE_INFINITY;
        final int n=a.length,m=b.length;
        float[] previous=new float[m+1],current=new float[m+1];Arrays.fill(previous,Float.POSITIVE_INFINITY);previous[0]=0;
        int band=Math.max(10,(int)(Math.max(n,m)*.26));
        for(int i=1;i<=n;i++){
            Arrays.fill(current,Float.POSITIVE_INFINITY);int center=(int)Math.round(i*m/(double)n);
            for(int j=Math.max(1,center-band);j<=Math.min(m,center+band);j++){
                float dot=0;for(int k=0;k<DIM;k++)dot+=a[i-1][k]*b[j-1][k];
                float cost=1-Math.max(-1,Math.min(1,dot));
                // Diagonal steps represent matched acoustic frames; insertion/deletion is penalized.
                current[j]=cost+Math.min(previous[j-1]+cost,Math.min(previous[j]+.045f,current[j-1]+.045f));
            }
            float[] swap=previous;previous=current;current=swap;
        }
        return previous[m]/(n+m);
    }
    static boolean compatible(float[][] a,float[][] b){return distance(a,b)<=MAX_PAIR;}
    static WakeKeyword train(List<float[][]> samples){
        if(samples.size()!=SAMPLES)return null;
        float[] pair=new float[3];int p=0;
        for(int i=0;i<SAMPLES;i++)for(int j=i+1;j<SAMPLES;j++){
            float d=distance(samples.get(i),samples.get(j));if(!Float.isFinite(d)||d>MAX_PAIR)return null;pair[p++]=d;
        }
        Arrays.sort(pair);
        float limit=Math.min(MAX_THRESHOLD,Math.max(MIN_THRESHOLD,pair[1]+.08f));
        return new WakeKeyword(samples.toArray(new float[0][][]),limit);
    }
    boolean matches(byte[] pcm){
        float[][] f=features(pcm);if(f==null)return false;
        int matched=0;for(float[][] sample:templates)if(distance(sample,f)<=threshold)matched++;
        return matched>=2; // no single permissive template can open the conversation
    }
    byte[] encode()throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(DataOutputStream data=new DataOutputStream(out)){
            data.writeInt(0x4d4b5701);data.writeFloat(threshold);
            for(float[][] t:templates){data.writeInt(t.length);for(float[] frame:t)for(float v:frame)data.writeFloat(v);}
        }
        return out.toByteArray();
    }
    static WakeKeyword decode(byte[] bytes){
        if(bytes==null||bytes.length>100000)return null;
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=0x4d4b5701)return null;
            float limit=in.readFloat();if(!Float.isFinite(limit)||limit<MIN_THRESHOLD||limit>MAX_THRESHOLD)return null;
            float[][][] t=new float[SAMPLES][][];
            for(int i=0;i<SAMPLES;i++){
                int n=in.readInt();if(n<MIN_FRAMES||n>MAX_FRAMES)return null;
                t[i]=new float[n][DIM];
                for(int j=0;j<n;j++)for(int k=0;k<DIM;k++){
                    float v=in.readFloat();if(!Float.isFinite(v)||Math.abs(v)>1.001f)return null;t[i][j][k]=v;
                }
            }
            return in.available()==0?new WakeKeyword(t,limit):null;
        }catch(IOException ex){return null;}
    }
}
