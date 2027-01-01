package com.pocketcommander.mobile;
/** Elapsed-clock, process-local schedule; a cold start never inherits a stale wall-clock gate. */
final class UpdateTiming {
    private long lastAttempt=-1;
    static final long RESUME_INTERVAL=60_000L, FOREGROUND_INTERVAL=300_000L;
    boolean due(long elapsed,boolean resume,boolean manual,boolean busy){
        if(busy||elapsed<0)return false;
        if(lastAttempt<0||elapsed<lastAttempt)return true;
        long wait=manual?2_000:(resume?RESUME_INTERVAL:FOREGROUND_INTERVAL);
        return elapsed-lastAttempt>=wait;
    }
    void mark(long elapsed){lastAttempt=elapsed;}
}
