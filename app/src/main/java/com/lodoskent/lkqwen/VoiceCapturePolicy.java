package com.lodoskent.lkqwen;

/** Command capture only; native keyword detection keeps its existing thresholds. */
final class VoiceCapturePolicy {
    static final int PRE_ROLL=24, ASR_BEAM=16, TAIL_SAMPLES=20000;
    private VoiceCapturePolicy(){}
    static double onset(double noiseFloor,boolean playing,boolean echoCancel){
        double threshold=Math.max(220,Math.min(2600,noiseFloor*2.6+75));
        return playing&&!echoCancel?Math.max(480,threshold*1.5):threshold;
    }
    static double threshold(double floor,boolean began,boolean playing,boolean echoCancel){
        double initial=onset(floor,playing,echoCancel);
        if(!began||playing&&!echoCancel)return initial;
        return Math.min(initial,Math.max(145,Math.max(floor*1.55+35,initial*.68)));
    }
    static int quietFrames(int speechFrames){return speechFrames>=60?46:40;}
}
