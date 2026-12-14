package com.example.j35a.client.renderer;

import com.example.j35a.client.AircraftEffects;
import com.example.j35a.client.compat.FlashbackGearTimeline;
import com.example.j35a.client.model.AircraftRenderTypes;
import com.example.j35a.client.model.J35AModel;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.LandingGearPose;
import com.example.j35a.visual.RainEffects;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** Local precipitation, sampled once at the displayed pose. No world particles or timers. */
public final class RainRenderer {
    private static final Vec3 GLASS = new Vec3(0, 1.45, 5);
    private static final double AXLE = LandingGearPose.wheelCenter(false, 1).z;
    private static final double TRACK = LandingGearPose.wheelCenter(false, 1).x;
    private static final double NOSE = LandingGearPose.wheelCenter(true, 1).z;
    private static final ArrayList<Frame> wet = new ArrayList<>();
    private RainRenderer() {}

    private record Frame(J35AEntity plane, long seed, double time, double age, boolean filming,
                         float speed, float glass, float spray, int wheels, Vec3 ground, Vec3 forward) {
        RainEffects.Wisp wisp(int side, int i) {
            return RainEffects.wisp(time, seed, side, i, speed, spray, filming, age);
        }
        RainEffects.Drop drop(int side, int i) {
            return RainEffects.drop(time, seed, side, i, speed, spray, filming, age);
        }
    }

    static void clear() { wet.clear(); }
    static boolean visible() { return !wet.isEmpty(); }

    static void collect(J35AEntity plane, float partial, Vec3 camera, double now) {
        Frame frame = sample(plane, partial, camera, now);
        if (frame != null) wet.add(frame);
    }

    static boolean exposed(Level level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        return level.hasChunkAt(pos) && level.canSeeSky(pos)
                && level.getBiome(pos).value().getPrecipitationAt(pos) == Biome.Precipitation.RAIN;
    }

    private static RainEffects.Motion motion(AircraftEffects.State state, double now, Vec3 forward) {
        J35AEntity plane = state.aircraft;
        if (state.replay) return FlashbackGearTimeline.rain(plane.getUUID(), now);
        if (plane.isParked() || state.velocity == null) return RainEffects.STILL;
        return new RainEffects.Motion((float)state.velocity.length(),
                plane.onGround() && state.velocity.dot(forward) > .01);
    }

    private static Frame sample(J35AEntity plane, float partial, Vec3 camera, double now) {
        Level level = plane.level();
        float rain = level.getRainLevel(partial);
        if (rain < .01f || AircraftEffects.preset() == AircraftEffects.Preset.OFF) return null;
        Vec3 ground = plane.getPosition(partial);
        double distance = ground.distanceTo(camera);
        if (distance > 80) return null;
        boolean filming = AircraftEffects.preset() == AircraftEffects.Preset.FILMING;
        float glass = 0;
        if (distance < 26) {
            Vec3 centre = plane.modelToWorld(GLASS, partial);
            if (exposed(level, centre)) glass = RainEffects.glass(rain, centre.distanceTo(camera), filming);
        }
        var direction = plane.getAttitude(partial).transform(new org.joml.Vector3f(0, 0, 1));
        Vec3 forward = new Vec3(direction.x, 0, direction.z).normalize();
        var state = AircraftEffects.state(plane);
        var motion = state == null || state.aircraft != plane ? RainEffects.STILL : motion(state, now, forward);
        double age = state == null || state.touchdown == null ? 100 : now - state.touchdown.tick();
        float spray = RainEffects.spray(motion, plane.gearProgress(partial), rain, age)
                * (float)(1 - smooth((distance - 45)/35));
        int wheels = 0;
        if (spray > .003f && forward.lengthSqr() > .9) {
            for (int side = -1; side <= 1; side++) {
                Vec3 wheel = contact(ground, forward, side);
                if (exposed(level, wheel.add(0,.25,0))) wheels |= 1 << (side+1);
            }
        }
        if (glass < .002f && wheels == 0) return null;
        var id = plane.getUUID();
        return new Frame(plane, id.getMostSignificantBits() ^ id.getLeastSignificantBits(), now,
                age, filming, motion.speed(), glass, wheels == 0 ? 0 : spray, wheels, ground, forward);
    }

    private static Vec3 contact(Vec3 ground, Vec3 forward, int side) {
        return ground.add(forward.scale(side == 0 ? NOSE : AXLE))
                .add(forward.z * side * TRACK, 0, -forward.x * side * TRACK);
    }

    static void spray(PoseStack.Pose pose, Vec3 camera, MultiBufferSource buffers) {
        for (Frame frame : wet) {
            if (frame.wheels == 0) continue;
            Vec3 f = frame.forward;
            var out = buffers.getBuffer(AircraftRenderTypes.flightEffect(FlightEffectRenderer.SMOKE, false));
            for (int side = -1; side <= 1; side++) {
                if ((frame.wheels & 1 << (side+1)) == 0) continue;
                Vec3 at = contact(frame.ground, f, side);
                int light = LevelRenderer.getLightColor(frame.plane.level(), BlockPos.containing(at.add(0,.25,0)));
                Vec3 start = at.subtract(camera);
                for (int i=0; i<RainEffects.WISPS; i++) {
                    var w = frame.wisp(side, i);
                    if (w == null) continue;
                    Vec3 p = start.add(f.z*w.lateral() - f.x*w.behind(), w.rise(),
                            -f.x*w.lateral() - f.z*w.behind());
                    FlightEffectRenderer.mist(out,pose,p,w.rise(),w.width(),w.height(),w.angle(),
                            .99f,(float)w.alpha(),light);
                }
            }
            if (frame.ground.distanceToSqr(camera) > 24*24) continue;
            var drops = buffers.getBuffer(AircraftRenderTypes.flightEffect(FlightEffectRenderer.SOFT, false));
            for (int side = -1; side <= 1; side++) {
                if ((frame.wheels & 1 << (side+1)) == 0) continue;
                Vec3 at = contact(frame.ground, f, side);
                int light = LevelRenderer.getLightColor(frame.plane.level(), BlockPos.containing(at.add(0,.25,0)));
                Vec3 start = at.subtract(camera);
                for (int i=0; i<RainEffects.DROPS; i++) {
                    var d = frame.drop(side,i);
                    if (d == null) continue;
                    double dx = f.z*d.across() - f.x*d.behind(), dz = -f.x*d.across() - f.z*d.behind();
                    Vec3 p = start.add(dx,d.height(),dz);
                    Vec3 along = new Vec3(dx,d.slope()*d.behind(),dz).normalize().scale(Math.min(.11,d.height()*.85));
                    Vec3 half = along.cross(p).normalize().scale(d.width());
                    Vec3 a = p.subtract(along), b = p.add(along);
                    FlightEffectRenderer.quad(drops,pose,a.subtract(half),a.add(half),b.add(half),b.subtract(half),
                            .85f,.94f,1,(float)d.alpha(),light);
                }
            }
        }
    }

    static void glazing(PoseStack pose, Vec3 camera, float partial, MultiBufferSource.BufferSource buffers) {
        for (Frame frame : wet) {
            if (frame.glass < .002f) continue;
            Vec3 at = frame.ground.subtract(camera);
            pose.pushPose();
            pose.translate(at.x,at.y,at.z);
            J35AModel.renderRain(frame.plane, pose, buffers, partial, RainEffects.seconds(frame.time),
                    frame.glass, frame.speed, (frame.seed & 65535) / 65536f);
            pose.popPose();
        }
    }

    public static void audit(com.google.gson.JsonObject dst, J35AEntity plane, float partial) {
        if (!plane.level().isClientSide) return;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var f = sample(plane, partial, camera, AircraftEffects.trailTime(partial));
        dst.addProperty("fxRain", plane.level().getRainLevel(partial));
        dst.addProperty("fxGlass", f == null ? 0 : f.glass);
        dst.addProperty("fxSpray", f == null ? 0 : f.spray);
        dst.addProperty("fxWheels", f == null ? 0 : f.wheels);
        if (f == null) return;
        dst.addProperty("fxRainClock", RainEffects.seconds(f.time));
        dst.addProperty("fxRainSpeed", f.speed);
        long hash = 1;
        for (int side=-1; side<=1; side++) if ((f.wheels & 1 << (side+1)) != 0) {
            for (int i=0; i<RainEffects.WISPS; i++) {
                var w = f.wisp(side,i);
                hash = 31*hash + (w==null ? 0 : w.hashCode());
            }
            for (int i=0; i<RainEffects.DROPS; i++) {
                var d = f.drop(side,i);
                hash = 31*hash + (d==null ? 0 : d.hashCode());
            }
        }
        dst.addProperty("fxSprayHash", Long.toUnsignedString(hash,16));
    }
}
