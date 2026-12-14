package com.example.j35a.visual;

import org.joml.Vector3f;
import java.util.*;

/** Absolute replay time for canopy and control surfaces; independent of seek history. */
public final class RecordedAnimationTrack {
    public static final int CANOPY=0,ELEVATOR=1,AILERON=2,RUDDER=3;
    private final Channel[] channels=new Channel[4];
    private record Slew(float value,float target) { }
    private static float approach(float value,float target,double distance) {
        return (float)(value<target?Math.min(target,value+distance):Math.max(target,value-distance));
    }
    private static boolean clock(double tick){return Double.isFinite(tick)&&tick>=0&&tick<Integer.MAX_VALUE-1;}

    private static final class Channel {
        final NavigableMap<Integer,Float> recorded;
        final NavigableMap<Integer,Slew> legacy=new TreeMap<>();
        final Set<Integer> resets;
        final float speed;
        Channel(NavigableMap<Integer,Float> samples,NavigableMap<Integer,Float> targets,Set<Integer> resets,float speed) {
            this.recorded=new TreeMap<>(samples);this.resets=Set.copyOf(resets);this.speed=speed;
            for(var entry:targets.entrySet()) {
                int tick=entry.getKey();float target=entry.getValue();var previous=legacy.lowerEntry(tick);
                // A recording starting mid-animation contains only the old target,
                // not the missing phase. Use its endpoint until a recorded change.
                float value=target;
                if(previous!=null&&Float.isFinite(previous.getValue().value)&&Float.isFinite(target)&&!resets.contains(tick))
                    value=approach(previous.getValue().value,previous.getValue().target,(tick-previous.getKey())*(double)speed);
                legacy.put(tick,new Slew(value,target));
            }
        }
        float at(double tick,float fallback) {
            if(!clock(tick))return fallback;
            int whole=(int)Math.floor(tick);var left=recorded.floorEntry(whole);
            if(left!=null&&Float.isFinite(left.getValue())) {
                float a=left.getValue();var right=recorded.floorEntry(whole+1);
                if(right==null||!Float.isFinite(right.getValue())||resets.contains(whole+1)
                        ||Math.abs(right.getValue()-a)>speed+.001f)return a;
                return a+(right.getValue()-a)*(float)(tick-whole);
            }
            var event=legacy.floorEntry(whole);
            if(event==null||!Float.isFinite(event.getValue().value))return fallback;
            return approach(event.getValue().value,event.getValue().target,(tick-event.getKey())*speed);
        }
    }
    private RecordedAnimationTrack(Builder b) {
        for(int i=0;i<4;i++)channels[i]=new Channel(b.recorded.get(i),b.targets.get(i),b.resets,i==0?.025f:.16f);
    }
    public float at(int channel,double tick,float fallback){return channels[channel].at(tick,fallback);}

    /** Packet-index builder. Snapshot boundaries carry continuous known history;
     * actual removals and identity replacements explicitly reset the legacy phase. */
    public static final class Builder {
        private final List<NavigableMap<Integer,Float>> recorded=new ArrayList<>(),targets=new ArrayList<>();
        private final Set<Integer> resets=new HashSet<>();
        public Builder(){for(int i=0;i<4;i++){recorded.add(new TreeMap<>());targets.add(new TreeMap<>());}}
        private static void sample(NavigableMap<Integer,Float> map,int tick,float value) {
            var previous=map.floorEntry(tick);
            if(previous==null||previous.getKey()==tick||Float.compare(previous.getValue(),value)!=0)map.put(tick,value);
        }
        public void gap(int tick,boolean reset) {
            for(int i=0;i<4;i++){sample(recorded.get(i),tick,Float.NaN);sample(targets.get(i),tick,Float.NaN);}
            if(reset)resets.add(tick);
        }
        public void sample(int tick,boolean hasRecorded,float canopy,Vector3f surfaces,
                           boolean open,boolean parked,Vector3f input) {
            for(int i=0;i<4;i++) {
                float value=i==0?canopy:surfaces.get(i-1);
                if(!hasRecorded||!Float.isFinite(value)||value>1||value<(i==0?0:-1))value=Float.NaN;
                sample(recorded.get(i),tick,value);
                float target=i==0?(open?1:0):parked?0:Math.max(-1,Math.min(1,input.get(i-1)));
                sample(targets.get(i),tick,target);
            }
        }
        public RecordedAnimationTrack build(){return new RecordedAnimationTrack(this);}
    }
}
