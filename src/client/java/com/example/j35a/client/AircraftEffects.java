package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.MissileEntity;
import com.example.j35a.entity.FlightController;
import com.example.j35a.client.model.J35AModel;
import com.example.j35a.client.renderer.FlightEffectRenderer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import com.example.j35a.registry.ModParticles;
import com.example.j35a.visual.FlightEffectEnvelope;
import com.example.j35a.visual.RecordedVisualTrack;
import com.example.j35a.visual.TouchdownSmoke;
import com.example.j35a.visual.MissileTrail;
import com.example.j35a.visual.HeatHaze;
import com.example.j35a.client.compat.FlashbackGearOverride;
import com.example.j35a.client.compat.FlashbackGearTimeline;
import org.joml.Quaternionf;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import java.nio.file.Files;
import java.util.*;

/** Bounded, client-only flight effects. All trail samples live in world space. */
public final class AircraftEffects {
    public enum Preset { NATURAL, FILMING, OFF }
    public record TrailPoint(Vec3 left, Vec3 right, double tick, float strength, int strip) { }
    public static final int TRAIL_LIFETIME = com.example.j35a.visual.WingtipVortex.LIFETIME, MAX_TRAIL_POINTS = 240, MAX_AIRCRAFT = 24;
    public static final class State {
        public J35AEntity aircraft;
        public Vec3 position, velocity, left, right;
        public final ArrayDeque<TrailPoint> trail = new ArrayDeque<>();
        private final TouchdownSmoke.Detector wheels = new TouchdownSmoke.Detector();
        public TouchdownSmoke.Burst touchdown;
        public float burner, oldBurner, vapor, oldVapor, cloud, oldCloud, heat, oldHeat;
        public float haze, oldHaze;
        public double aoa, liftTurn;
        public int lastSeen, strip;
        public boolean emitting;
        public boolean replay;
        public double frameTime=Double.NaN;
        private Preset replayPreset;
        State(J35AEntity aircraft) { this.aircraft = aircraft; }
    }
    private static final SimpleParticleType[] SMOKE = {ModParticles.RED_SMOKE, ModParticles.RED_SMOKE, ModParticles.YELLOW_SMOKE, ModParticles.BLUE_SMOKE};
    private static final Map<UUID, State> STATES = new LinkedHashMap<>();
    private static final Map<UUID, MissileTrail> EXHAUST = new LinkedHashMap<>();
    private static ClientLevel level;
    private static int ticks;
    private static Preset preset = Preset.NATURAL;
    private AircraftEffects() { }
    public static Preset preset() { return preset; }
    public static int ticks() { return ticks; }
    public static Collection<State> states() { return STATES.values(); }
    public static Collection<MissileTrail> exhaust(double now) {
        return Double.isFinite(FlashbackGearOverride.frameTick()) ?
                FlashbackGearTimeline.exhaust(now) : EXHAUST.values();
    }
    public static State state(J35AEntity plane) { return STATES.get(plane.getUUID()); }
    public static double time(J35AEntity plane,float partial) {
        var state=state(plane);return state!=null&&state.replay?state.frameTime:plane.tickCount+partial;
    }
    public static double trailTime(float partial) {
        // Entity interpolation displays the previous-to-current tick interval. Match that
        // clock so the fresh trail cannot run ahead of the interpolated wingtip.
        double replay=FlashbackGearOverride.frameTick();return Double.isFinite(replay)?replay:ticks-1+partial;
    }
    public static void setPreset(Preset value, boolean save) {
        preset = value;
        if (value == Preset.OFF) { STATES.clear(); EXHAUST.clear(); }
        if (save) try {
            var json = new JsonObject(); json.addProperty("preset", value.name().toLowerCase(Locale.ROOT));
            Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("j35a-effects.json"), json.toString());
        } catch (Exception ex) { System.err.println("J35A effects setting: " + ex.getMessage()); }
    }
    public static String cyclePreset() {
        setPreset(Preset.values()[(preset.ordinal() + 1) % Preset.values().length], true);
        return "status.j35a.effects." + preset.name().toLowerCase(Locale.ROOT);
    }
    public static void register() {
        com.example.j35a.client.model.FlightEffectShader.register();
        try {
            var path = FabricLoader.getInstance().getConfigDir().resolve("j35a-effects.json");
            if (Files.isRegularFile(path)) setPreset(Preset.valueOf(JsonParser.parseString(Files.readString(path))
                    .getAsJsonObject().get("preset").getAsString().toUpperCase(Locale.ROOT)), false);
        } catch (Exception ex) { System.err.println("J35A effects: using natural preset"); }
        ClientTickEvents.END_CLIENT_TICK.register(AircraftEffects::tick);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            // Entity buffers can still be pending at AFTER_ENTITIES. Capture only
            // once they have been flushed, so the aircraft also occludes its plume.
            FlightEffectRenderer.captureDepth(context);
            FlightEffectRenderer.captureWorldFrame(context);
        });
    }
    private static void tick(Minecraft mc) {
        if (mc.level != level) { STATES.clear(); EXHAUST.clear(); level = mc.level; ticks = 0; }
        if (level == null || mc.isPaused()) return;
        ++ticks;
        Vec3 viewer = mc.gameRenderer.getMainCamera().getPosition();
        List<J35AEntity> planes = new ArrayList<>();
        boolean live = preset!=Preset.OFF && !Double.isFinite(FlashbackGearOverride.frameTick());
        if (!live) EXHAUST.clear();
        else EXHAUST.values().removeIf(trace -> trace.expire(ticks));
        for (var entity : FlightEntities.in(level)) {
            if (entity.isRemoved()) continue;
            if (entity instanceof J35AEntity a && a.position().distanceToSqr(viewer)<384*384) planes.add(a);
            if (live && entity instanceof MissileEntity shot && shot.tickCount>0) {
                var id=shot.getUUID();
                if (EXHAUST.size()>=48 && !EXHAUST.containsKey(id)) continue;
                var trace=EXHAUST.computeIfAbsent(id,MissileTrail::new);
                trace.orientation(shot.attitude());
                trace.add(ticks,shot.position());
            }
        }
        if (planes.size()>MAX_AIRCRAFT) planes.sort(Comparator.comparingDouble(a -> a.position().distanceToSqr(viewer)));
        for (int index = 0; index < Math.min(planes.size(), MAX_AIRCRAFT); index++) {
            J35AEntity a = planes.get(index);
            coloredSmoke(a);
            // Replay effects are sampled before drawing, even while paused or
            // exporting fractional ticks. Client ticks cannot rebuild their history.
            if (!live) continue;
            State s = STATES.get(a.getUUID());
            if(s!=null&&s.replay){STATES.remove(a.getUUID());s=null;}
            if (s == null) {
                if (STATES.size() >= MAX_AIRCRAFT) continue;
                s = new State(a); STATES.put(a.getUUID(), s);
            }
            if (s.aircraft != a) { s.wheels.reset(); s.haze=0; }
            s.aircraft = a; s.lastSeen = ticks;
            Vec3 pos = a.position(), velocity = a.getDeltaMovement();
            boolean jump = s.position != null && pos.distanceToSqr(s.position) > 16 * 16;
            if (jump) { s.trail.clear(); s.velocity = null; s.left = s.right = null; s.vapor = s.cloud = 0; ++s.strip; }
            Vec3 forward = FlightController.transform(a.getAttitude(1), new Vec3(0, 0, 1));
            s.touchdown = s.wheels.step(ticks, pos.x, pos.y, pos.z, forward.x, forward.z,
                    a.onGround(), a.isParked(), a.isGearDown() && a.gearProgress(1) > .98f);
            Vec3 up = FlightController.transform(a.getAttitude(1), new Vec3(0, 1, 0));
            double speed = velocity.length(), forwardSpeed = velocity.dot(forward);
            s.aoa = forwardSpeed > .1 ? Math.atan2(-velocity.dot(up), forwardSpeed) : 0;
            double turn = s.velocity == null ? 0 : velocity.subtract(s.velocity).dot(up) / Math.max(.3, speed);
            s.liftTurn += (turn - s.liftTurn) * .3;
            var target = FlightEffectEnvelope.targets(speed, s.aoa, s.liftTurn, a.onGround(), a.isParked(),
                    a.getThrottle(), a.isAfterburner(), preset == Preset.FILMING, true);
            s.oldBurner = s.burner; s.oldVapor = s.vapor; s.oldCloud = s.cloud; s.oldHeat = s.heat;
            s.oldHaze = jump ? 0 : s.haze;
            s.haze = HeatHaze.step(s.oldHaze,a.getThrottle(),a.isAfterburner(),a.isParked());
            s.burner = FlightEffectEnvelope.approach(s.burner, target.burner(), .18f, .25f);
            s.vapor = FlightEffectEnvelope.approach(s.vapor, target.trail(), .14f, .18f);
            s.cloud = FlightEffectEnvelope.approach(s.cloud, target.cloud(), .10f, .20f);
            s.heat = FlightEffectEnvelope.approach(s.heat, target.burner(), .26f, .10f);
            Vec3 l = a.modelToWorld(J35AModel.effectAnchor("wingtip_port", new Vec3(6.02, .025, -3.60)), 1);
            Vec3 r = a.modelToWorld(J35AModel.effectAnchor("wingtip_starboard", new Vec3(-6.02, .025, -3.60)), 1);
            boolean emitting = !a.isParked() && !a.onGround() && !jump && s.vapor > .025f && speed > .55;
            if (emitting) {
                if (!s.emitting) ++s.strip;
                int count = s.left == null ? 1 : Math.max(1, Math.min(12, (int) Math.ceil(Math.max(l.distanceTo(s.left), r.distanceTo(s.right)) / .65)));
                for (int i = 1; i <= count; i++) {
                    double t = (double) i / count;
                    s.trail.addLast(new TrailPoint(s.left == null ? l : s.left.lerp(l, t),
                            s.right == null ? r : s.right.lerp(r, t), ticks - 1 + t,
                            (float) (s.oldVapor + (s.vapor - s.oldVapor) * t), s.strip));
                }
            }
            s.emitting = emitting; s.left = l; s.right = r; s.position = pos; s.velocity = velocity;
        }
        var iterator = STATES.values().iterator();
        while (iterator.hasNext()) {
            State s = iterator.next();
            if(s.replay)continue;
            while (!s.trail.isEmpty() && (ticks - s.trail.getFirst().tick() > TRAIL_LIFETIME || s.trail.size() > MAX_TRAIL_POINTS)) s.trail.removeFirst();
            if (s.lastSeen != ticks) { s.emitting = false; s.oldHaze = s.haze = s.oldHeat = s.heat = s.burner = s.cloud = 0; }
            if (ticks - s.lastSeen > TRAIL_LIFETIME) iterator.remove();
        }
    }
    /** Rebuild only the bounded visible trail window from the immutable recording. */
    public static void prepareReplayFrame() {
        double now=FlashbackGearOverride.frameTick();var mc=Minecraft.getInstance();
        if(!Double.isFinite(now)||mc.level==null||preset==Preset.OFF)return;
        var camera=mc.gameRenderer.getMainCamera().getPosition();
        List<J35AEntity> planes=new ArrayList<>();
        for(var entity:FlightEntities.in(mc.level))if(entity instanceof J35AEntity plane
                &&!plane.isRemoved() &&plane.distanceToSqr(camera)<384*384)planes.add(plane);
        if(planes.size()>MAX_AIRCRAFT)planes.sort(Comparator.comparingDouble(a->a.distanceToSqr(camera)));
        Set<UUID> seen=new HashSet<>();
        for(int index=0;index<Math.min(MAX_AIRCRAFT,planes.size());index++) {
            var plane=planes.get(index);UUID id=plane.getUUID();seen.add(id);
            var value=FlashbackGearTimeline.effects(id,now,preset==Preset.FILMING);
            if(value==null){STATES.remove(id);continue;}
            var state=STATES.computeIfAbsent(id,k->new State(plane));state.aircraft=plane;
            if(state.replay&&state.frameTime==now&&state.replayPreset==preset)continue;
            state.replay=true;state.frameTime=now;state.replayPreset=preset;
            state.touchdown = FlashbackGearTimeline.touchdown(id, now);
            state.oldBurner=state.burner=value.burner();state.oldVapor=state.vapor=value.trail();state.oldCloud=state.cloud=value.cloud();
            state.oldHeat=state.heat=value.heat();
            state.oldHaze=state.haze=value.haze();
            state.emitting=value.emitting();state.trail.clear();
            Vec3 left=J35AModel.effectAnchor("wingtip_port",new Vec3(6.02,.025,-3.60));
            Vec3 right=J35AModel.effectAnchor("wingtip_starboard",new Vec3(-6.02,.025,-3.60));
            TrailPoint previous=null;
            int whole=(int)Math.floor(now),first=Math.max(0,whole-TRAIL_LIFETIME);
            for(int i=first;i<=whole+1;i++) {
                double at=i>whole?now:i;if(i>whole&&now==whole)break;
                var sample=FlashbackGearTimeline.effects(id,at,preset==Preset.FILMING);
                if(sample==null||!sample.emitting()){previous=null;continue;}
                Vec3 l=recordedPoint(id,at,left),r=recordedPoint(id,at,right);
                if(l==null||r==null){previous=null;continue;}
                var point=new TrailPoint(l,r,at,sample.trail(),sample.strip());
                if(previous==null||previous.strip()!=point.strip())state.trail.add(point);
                else {
                    int count=Math.max(1,Math.min(12,(int)Math.ceil(Math.max(l.distanceTo(previous.left()),r.distanceTo(previous.right()))/.65)));
                    for(int j=1;j<=count;j++) {
                        double t=(double)j/count;
                        state.trail.add(new TrailPoint(previous.left().lerp(l,t),previous.right().lerp(r,t),
                                previous.tick()+(at-previous.tick())*t,(float)(previous.strength()+(sample.trail()-previous.strength())*t),sample.strip()));
                    }
                }
                previous=point;
            }
            while(!state.trail.isEmpty()&&(now-state.trail.getFirst().tick()>TRAIL_LIFETIME||state.trail.size()>MAX_TRAIL_POINTS))state.trail.removeFirst();
        }
        STATES.keySet().removeIf(id->!seen.contains(id));
    }
    private static Vec3 recordedPoint(UUID id,double tick,Vec3 point) {
        double[] p=FlashbackGearTimeline.visual(id,RecordedVisualTrack.POSITION,tick),q=FlashbackGearTimeline.visual(id,RecordedVisualTrack.ATTITUDE,tick);
        if(p==null||q==null)return null;
        var mechanics=FlashbackGearTimeline.visual(id,RecordedVisualTrack.MECHANICS,tick);
        float gear=FlashbackGearTimeline.progress(id,tick,1);
        double lift=J35AEntity.GROUND_CLEARANCE-(mechanics==null?0:mechanics[1])*com.example.j35a.visual.AircraftMechanics.downGate(gear);
        var rotation=new Quaternionf((float)q[0],(float)q[1],(float)q[2],(float)q[3]);
        return new Vec3(p[0],p[1]+lift,p[2]).add(FlightController.transform(rotation,point));
    }
    private static void coloredSmoke(J35AEntity a) {
        if (a.getSmoke() <= 0 || a.isParked() || a.getDeltaMovement().lengthSqr() <= .15) return;
        for (int side : new int[]{-1, 1}) for (int i = 0; i < 4; i++) {
            Vec3 anchor = J35AModel.effectAnchor(side > 0 ? "wingtip_port" : "wingtip_starboard", new Vec3(side * 6.02, .025, -3.60));
            Vec3 p = a.modelToWorld(anchor, i / 4f);
            level.addParticle(SMOKE[a.getSmoke()], true, p.x, p.y, p.z, 0, .009, 0);
        }
    }
}
