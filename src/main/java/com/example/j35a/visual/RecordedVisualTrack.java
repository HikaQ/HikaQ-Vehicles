package com.example.j35a.visual;

import org.joml.Quaternionf;
import java.util.*;

/** Immutable recorded visual samples, evaluated at absolute replay time. */
public final class RecordedVisualTrack {
    public static final int POSITION=0,ATTITUDE=1,COCKPIT=2,POWER=3,READOUT=4,LOOK=5,WHEELS=6,MECHANICS=7,
            EFFECT_CONTROL=8,GROUND=9;
    private static final int[] WIDTHS={3,4,3,1,3,3,3,3,3,1};
    private final List<NavigableMap<Integer,double[]>> channels=new ArrayList<>();
    private final Set<Integer> resets;
    private RecordedVisualTrack(Builder builder) {
        for(var channel:builder.channels) {
            var copy=new TreeMap<Integer,double[]>();
            channel.forEach((tick,value)->copy.put(tick,value==null?null:value.clone()));
            channels.add(Collections.unmodifiableNavigableMap(copy));
        }
        resets=Set.copyOf(builder.resets);
    }
    /** Null means there is no recorded value; the caller retains its normal fallback. */
    public double[] at(int channel,double tick) {
        if(!Double.isFinite(tick)||tick<0||tick>=Integer.MAX_VALUE-1)return null;
        int whole=(int)Math.floor(tick);var samples=channels.get(channel);
        var left=samples.floorEntry(whole);if(left==null||left.getValue()==null)return null;
        double[] a=left.getValue(),result=a.clone();
        // Recorded switches remain discrete at their original tick.
        if(channel==EFFECT_CONTROL||channel==GROUND)return result;
        var right=samples.floorEntry(whole+1);
        if(right==null||right.getValue()==null||resets.contains(whole+1))return result;
        double[] b=right.getValue();float fraction=(float)(tick-whole);
        // A teleport is a cut, never a flight path through the intervening world.
        if(channel==POSITION)for(int i=0;i<3;i++)if(Math.abs(b[i]-a[i])>=64)return result;
        if(channel==ATTITUDE) {
            Quaternionf q=new Quaternionf((float)a[0],(float)a[1],(float)a[2],(float)a[3]);
            q.normalize().slerp(new Quaternionf((float)b[0],(float)b[1],(float)b[2],(float)b[3]).normalize(),fraction).normalize();
            return new double[]{q.x,q.y,q.z,q.w};
        }
        for(int i=0;i<result.length;i++)result[i]=channel==WHEELS
                ?AircraftMechanics.phase((float)a[i],(float)b[i],fraction):a[i]+(b[i]-a[i])*fraction;
        return result;
    }
    public boolean cutAt(int tick){return resets.contains(tick);}
    NavigableSet<Integer> groundChanges(){return channels.get(GROUND).navigableKeySet();}

    /** Runway height at contact or just after liftoff. Use the recorded position
     * so a cold seek and an export agree even before terrain chunks are ready. */
    public double runwayY(double tick) {
        if (!Double.isFinite(tick) || tick<0 || tick>=Integer.MAX_VALUE-1) return Double.NaN;
        int frame=(int)tick;
        var ground=channels.get(GROUND);
        var state=ground.floorEntry(frame);
        if (state==null || state.getValue()==null) return Double.NaN;
        int contact=frame;
        if (state.getValue()[0]==0) {
            contact=state.getKey()-1;
            if (frame-contact>40 || cutAt(contact+1)) return Double.NaN;
            var previous=ground.floorEntry(contact);
            if (previous==null || previous.getValue()==null || previous.getValue()[0]==0) return Double.NaN;
        }
        var position=channels.get(POSITION);
        var p=position.floorEntry(contact);
        if (p==null || p.getValue()==null) return Double.NaN;
        if (contact!=frame) {
            var now=position.floorEntry(frame);
            if (now==null || now.getValue()==null) return Double.NaN;
            for(int i=0;i<3;i++)
                if (Math.abs(now.getValue()[i]-p.getValue()[i])>6.*(frame-contact)) return Double.NaN;
        }
        return p.getValue()[1];
    }
    public static final class Builder {
        private final List<NavigableMap<Integer,double[]>> channels=new ArrayList<>();
        private final Set<Integer> resets=new HashSet<>();
        public Builder(){for(int ignored:WIDTHS)channels.add(new TreeMap<>());}
        public void sample(int channel,int tick,double... value) {
            if(value.length!=WIDTHS[channel])throw new IllegalArgumentException("Recorded visual width");
            if(Arrays.stream(value).anyMatch(v->!Double.isFinite(v))
                    ||channel==ATTITUDE&&Arrays.stream(value).map(v->v*v).sum()<1e-12) {
                put(channel,tick,null);return;
            }
            put(channel,tick,value.clone());
        }
        private void put(int channel,int tick,double[] value) {
            var map=channels.get(channel);var previous=map.floorEntry(tick);
            if(previous==null||previous.getKey()==tick||!Arrays.equals(previous.getValue(),value))map.put(tick,value);
        }
        public void gap(int tick,boolean reset) {
            for(int i=0;i<WIDTHS.length;i++)put(i,tick,null);
            if(reset)resets.add(tick);
        }
        public RecordedVisualTrack build(){return new RecordedVisualTrack(this);}
    }
}
