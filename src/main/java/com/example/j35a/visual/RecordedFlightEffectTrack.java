package com.example.j35a.visual;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.NavigableMap;
import java.util.TreeMap;
import static com.example.j35a.visual.RecordedVisualTrack.*;

/** Precomputed visual envelopes. Seeking never advances a client-side simulation. */
public final class RecordedFlightEffectTrack {
    public record Sample(float burner,float trail,float cloud,float heat,float haze,boolean emitting,int strip) { }
    private final float[] values;
    private final int[] strips;
    private final byte[] flags;
    private static final int TOUCHDOWN = 8;
    private static final int ROLLING = 16;
    private final float[] speeds, haze;
    private final NavigableMap<Integer,TouchdownSmoke.Burst> landings = new TreeMap<>();
    private final int duration;
    public RecordedFlightEffectTrack(RecordedVisualTrack track,int duration) {
        this.duration=duration;
        speeds=new float[duration+1];
        haze=new float[duration+1];
        values=new float[Math.multiplyExact(duration+1,8)];strips=new int[Math.multiplyExact(duration+1,2)];flags=new byte[duration+1];
        Vector3d previous=null,previousVelocity=null;double liftTurn=0;
        var wheels = new TouchdownSmoke.Detector();
        float[][] intensity={new float[4],new float[4]};int[] strip={0,0};boolean[] wasEmitting={false,false};
        for(int tick=0;tick<=duration;tick++) {
            double[] p=track.at(POSITION,tick),q=track.at(ATTITUDE,tick),control=track.at(EFFECT_CONTROL,tick),ground=track.at(GROUND,tick);
            if(p==null||q==null||control==null) {
                wheels.reset();
                previous=previousVelocity=null;liftTurn=0;
                for(int mode=0;mode<2;mode++){java.util.Arrays.fill(intensity[mode],0);wasEmitting[mode]=false;strip[mode]++;}
                continue;
            }
            flags[tick]=1;
            Vector3d position=new Vector3d(p),velocity=previous==null?new Vector3d():new Vector3d(position).sub(previous);
            boolean cut=track.cutAt(tick)||previous!=null&&position.distanceSquared(previous)>256;
            if(cut){velocity.zero();previousVelocity=null;liftTurn=0;}
            var attitude=new Quaterniond(q[0],q[1],q[2],q[3]).normalize();
            var forward=attitude.transform(new Vector3d(0,0,1));var up=attitude.transform(new Vector3d(0,1,0));
            double speed=velocity.length(),forwardSpeed=velocity.dot(forward);
            double aoa=forwardSpeed>.1?Math.atan2(-velocity.dot(up),forwardSpeed):0;
            double turn=previousVelocity==null?0:new Vector3d(velocity).sub(previousVelocity).dot(up)/Math.max(.3,speed);
            liftTurn+=(turn-liftTurn)*.3;
            boolean grounded=ground==null||ground[0]!=0,parked=control[2]!=0;
            haze[tick]=HeatHaze.step(tick==0||cut ? 0 : haze[tick-1],(int)control[0],control[1]!=0,parked);
            speeds[tick]=parked || speed>5 ? 0 : (float)speed;
            if(ground!=null && grounded && forwardSpeed>0 && speeds[tick]>0) flags[tick]|=ROLLING;
            // Store one world-space anchor per contact. The edited gear state is
            // checked at that contact's tick when the client reads this index.
            if (cut || ground == null) wheels.reset();
            if (ground != null) {
                var landing = wheels.step(tick, p[0], p[1], p[2], forward.x, forward.z, grounded, parked, true);
                if (landing != null) {
                    if (landing.tick() == tick) landings.put(tick, landing);
                    flags[tick] |= TOUCHDOWN;
                }
            }
            for(int mode=0;mode<2;mode++) {
                if(cut){java.util.Arrays.fill(intensity[mode],0);wasEmitting[mode]=false;strip[mode]++;}
                var target=FlightEffectEnvelope.targets(speed,aoa,liftTurn,grounded,parked,(int)control[0],control[1]!=0,mode==1,true);
                var current=intensity[mode];
                current[0]=FlightEffectEnvelope.approach(current[0],target.burner(),.18f,.25f);
                current[1]=FlightEffectEnvelope.approach(current[1],target.trail(),.14f,.18f);
                current[2]=FlightEffectEnvelope.approach(current[2],target.cloud(),.10f,.20f);
                current[3]=FlightEffectEnvelope.approach(current[3],target.burner(),.26f,.10f);
                boolean emitting=!parked&&!grounded&&!cut&&current[1]>.025f&&speed>.55;
                if(emitting&&!wasEmitting[mode])strip[mode]++;
                if(emitting)flags[tick]|=(byte)(2<<mode);
                wasEmitting[mode]=emitting;strips[tick*2+mode]=strip[mode];
                System.arraycopy(current,0,values,tick*8+mode*4,4);
            }
            previous=position;previousVelocity=velocity;
        }
    }
    public TouchdownSmoke.Burst touchdownAt(double tick) {
        if (!Double.isFinite(tick) || tick < 0 || tick > duration || (flags[(int)tick] & TOUCHDOWN) == 0) return null;
        return landings.floorEntry((int)tick).getValue();
    }
    /** Rain follows the recorded motion, never the seek-dependent entity velocity. */
    public RainEffects.Motion rainAt(double tick) {
        if(!Double.isFinite(tick)||tick<0||tick>duration)return RainEffects.STILL;
        int t=(int)tick, next=Math.min(duration,t+1);
        if((flags[t]&1)==0)return RainEffects.STILL;
        float speed=speeds[t];
        if((flags[next]&1)!=0 && strips[2*t]==strips[2*next])
            speed=mix(speed,speeds[next],(float)(tick-t));
        return new RainEffects.Motion(speed,(flags[t]&ROLLING)!=0);
    }
    public Sample at(double tick,boolean filming) {
        if(!Double.isFinite(tick)||tick<0||tick>duration)return null;
        int whole=(int)Math.floor(tick),mode=filming?1:0;
        if((flags[whole]&1)==0)return null;
        int next=Math.min(duration,whole+1),a=whole*8+mode*4,b=next*8+mode*4;
        float f=(float)(tick-whole);
        // Do not blend across removal, replacement, or a teleport cut.
        if((flags[next]&1)==0||strips[whole*2+mode]!=strips[next*2+mode])f=0;
        return new Sample(mix(values[a],values[b],f),mix(values[a+1],values[b+1],f),mix(values[a+2],values[b+2],f),mix(values[a+3],values[b+3],f),
                mix(haze[whole],haze[next],f),(flags[whole]&(2<<mode))!=0,strips[whole*2+mode]);
    }
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
}
