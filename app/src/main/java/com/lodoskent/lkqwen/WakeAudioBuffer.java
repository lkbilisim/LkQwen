package com.lodoskent.lkqwen;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Arrays;

/** Bounded in-memory wake audio: retain up to 1.2 seconds across detection. */
final class WakeAudioBuffer {
    private final ArrayDeque<short[]> frames=new ArrayDeque<>();
    void add(short[] frame,int count){
        if(count<=0||count>frame.length)throw new IllegalArgumentException("invalid audio frame");
        frames.addLast(Arrays.copyOf(frame,count));
        while(frames.size()>12)frames.removeFirst();
    }
    void clear(){frames.clear();}
    byte[] drain(){
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(short[] frame:frames)for(short sample:frame){out.write(sample&255);out.write((sample>>>8)&255);}
        frames.clear();return out.toByteArray();
    }
}
