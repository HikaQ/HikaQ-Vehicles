package com.example.j35a.visual;

import java.util.NavigableMap;
import java.util.TreeMap;

/** Immutable timeline of recorded end-of-tick gear samples. NaN marks an absent actor. */
public final class RecordedGearTrack {
    private final NavigableMap<Integer,Float> samples;
    public RecordedGearTrack(NavigableMap<Integer,Float> source) { samples=new TreeMap<>(source); }
    java.util.Set<Integer> changes(){return java.util.Collections.unmodifiableSet(samples.keySet());}
    public float at(double tick,float fallback) {
        if(!Double.isFinite(tick)||tick<0||tick>Integer.MAX_VALUE-1)return fallback;
        int whole=(int)Math.floor(tick);var left=samples.floorEntry(whole);
        if(left==null||!Float.isFinite(left.getValue()))return fallback;
        float a=left.getValue();var right=samples.floorEntry(whole+1);
        // Interpolate only adjacent ordinary movement. Snapshots, respawns and
        // edits can make a discontinuous jump; do not invent travel across it.
        if(right==null||!Float.isFinite(right.getValue())||Math.abs(right.getValue()-a)>.036f)return a;
        return a+(right.getValue()-a)*(float)(tick-whole);
    }
}
