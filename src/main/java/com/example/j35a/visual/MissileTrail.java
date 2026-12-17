package com.example.j35a.visual;

import com.example.j35a.entity.FlightController;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.UUID;

import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** Visual samples only. Both the live camera and replay editor read the same time window. */
public final class MissileTrail {
    public static final int LIFE = 23;
    private static final Vec3 ORIGIN = new Vec3(0,0,-MissilePlume.EXIT-.579);
    private final ArrayList<Sample> path = new ArrayList<>();
    private final UUID id;
    private final double phase;
    private int startTick;
    private Vec3 tail = ORIGIN;

    public record Sample(int tick, Vec3 position, double distance) {}
    public record Section(Vec3 position, double radius, float alpha, double roll, float v) {}

    public MissileTrail(UUID id) {
        this.id=id;
        phase = (id.hashCode() & 65535) * (2*Math.PI/65536);
    }

    public void orientation(Quaternionf rotation) {
        tail = FlightController.transform(rotation, ORIGIN);
    }

    public void add(int tick, Vec3 position) {
        if (!Double.isFinite(position.lengthSqr())) return;
        if (path.isEmpty()) startTick=tick;
        // A snapshot and the final movement in a chunk can share a tick.
        if (!path.isEmpty() && tick == lastTick()) path.removeLast();
        if (!path.isEmpty() && tick < lastTick()) return;
        double distance=0;
        if (!path.isEmpty()) {
            var prev=path.getLast();
            double step=prev.position.distanceTo(position);
            if (tick==prev.tick+1 && step>=.01 && step<=11) distance=prev.distance+step;
        }
        path.add(new Sample(tick,position,distance));
    }

    public int firstTick() { return path.getFirst().tick; }
    public int lastTick() { return path.getLast().tick; }
    public UUID id() { return id; }
    /** Absolute replay position, including partial export ticks. Do not
     * extrapolate across a seek, tracking gap or end of recording. */
    public Vec3 tipAt(double tick) {
        if (!Double.isFinite(tick) || path.isEmpty() || tick<firstTick() || tick>lastTick()) return null;
        for(int i=1;i<path.size();i++) {
            var b=path.get(i);
            if (b.tick<tick) continue;
            if (tick==b.tick) return b.position;
            var a=path.get(i-1);
            if (tick==a.tick) return a.position;
            return b.distance==0?null:a.position.lerp(b.position,tick-a.tick);
        }
        return null;
    }
    public boolean active(double now) {
        return path.size()>1 && now>firstTick() && now<lastTick()+LIFE;
    }
    public boolean expire(int tick) {
        while (!path.isEmpty() && tick-path.getFirst().tick>LIFE+2) path.removeFirst();
        return path.isEmpty();
    }
    public int size() { return path.size(); }
    public Sample sample(int i) { return path.get(i); }
    public Vec3 origin(Sample p) { return p.position.add(tail); }

    /** Age and noise are anchored to the original stroke, never to frame count or camera rotation. */
    public Section section(int index,double t,double now,boolean filming) {
        var a=path.get(index-1);
        var b=path.get(index);
        double age=now-(a.tick+t);
        if (age<0 || age>=LIFE || b.distance==0) return null;
        double d=a.distance+(b.distance-a.distance)*t;
        double fraction=age/LIFE;
        double phase1=phase+d*.43+age*.052;
        double curl=Math.sin(phase1)+.50*Math.sin(phase1*2.4+.8);
        double roll=phase1*1.31+.25*Math.sin(phase1*3.1);
        double drift=fraction*(.26+.38*fraction);
        Vec3 at=a.position.lerp(b.position,t).add(tail).add(
                drift*curl,.33*fraction*fraction+drift*Math.cos(phase1*.8),drift*Math.sin(roll));
        double radius=(.072+.062*age+.00045*age*age)*(1+.16*curl);
        // The first puff forms only once the growing flame has met the
        // smoke origin. Keep this time fixed when old live samples expire.
        double emission=smooth((a.tick+t-startTick-.66)/.54);
        double opacity=emission*(filming?.74:.62)*Math.pow(1-fraction,1.65)
                *smooth(d/2.35)*(.88+.12*Math.sin(roll*2));
        // A stopped track dissipates at its last end as well.
        if (index==path.size()-1 && now>b.tick) opacity*=1-t*smooth((now-b.tick)/2);
        return new Section(at,radius,(float)opacity,roll,(float)(phase+d/11));
    }
}
