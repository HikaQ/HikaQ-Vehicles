package com.example.j35a.visual;

/** Absolute recorded ticks, also valid when a replay is paused, scrubbed or reversed. */
public record CabinSequence(float seated, float light, float boot) {
    // Zero is also the default for old recordings, where the panel was always lit.
    public static final int READY=0, OFF=-1, ENTER=1, START=45, LEAVE=101, FADE=201;
    public static final int TRAVEL=START-ENTER, CHECK=24, DIM=16;
    public static final CabinSequence LIVE=new CabinSequence(1,1,1), DARK=new CabinSequence(1,0,1);

    public static boolean leaving(int phase) { return phase>=LEAVE && phase<LEAVE+TRAVEL; }
    public static int next(int phase,boolean wasOccupied,boolean occupied,boolean openAtRest) {
        if(!occupied) {
            if(wasOccupied) return phase==READY?FADE:OFF;
            return phase>=FADE && phase<FADE+DIM-1 ? phase+1 : OFF;
        }
        if(!wasOccupied) return openAtRest ? ENTER : START;
        if(phase>=ENTER && phase<START) return openAtRest ? phase+1 : START;
        if(phase>=START && phase<START+CHECK-1) return phase+1;
        if(leaving(phase) && openAtRest && phase<LEAVE+TRAVEL-1) return phase+1;
        return READY;
    }

    public static CabinSequence at(int phase,float partial) {
        if(phase==OFF) return DARK;
        if(phase==READY) return LIVE;
        float t=phase+Math.clamp(partial,0,1);
        if(phase>=ENTER && phase<START) return new CabinSequence((t-ENTER)/TRAVEL,0,0);
        if(phase>=START && phase<START+CHECK) {
            float progress=(t-START)/CHECK;
            return new CabinSequence(1,smooth(progress*3),progress);
        }
        if(leaving(phase)) return new CabinSequence(1-(t-LEAVE)/TRAVEL,1-smooth((t-LEAVE)/DIM),1);
        if(phase>=FADE && phase<FADE+DIM) return new CabinSequence(1,1-smooth((t-FADE)/DIM),1);
        return LIVE;
    }

    public static float smooth(float x) {
        x=Math.clamp(x,0,1);
        return x*x*(3-2*x);
    }
}
