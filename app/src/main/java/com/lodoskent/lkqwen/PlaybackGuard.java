package com.lodoskent.lkqwen;

/** Half-duplex guard for speaker output, task replies and acoustic decay. */
final class PlaybackGuard {
    static final long ECHO_TAIL_MS=500;
    private long lastBlockedAt=-1;
    boolean blocked(boolean speechActive,boolean taskBusy,long now){
        if(speechActive||taskBusy){lastBlockedAt=now;return true;}
        return lastBlockedAt>=0&&now-lastBlockedAt<ECHO_TAIL_MS;
    }
}
