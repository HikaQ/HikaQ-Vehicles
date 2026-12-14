package com.example.j35a.entity;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Assisted filming flight, in blocks/tick; not a simulation of real aircraft performance. */
public final class FlightController {
    public record Input(int throttleDelta, int pitch, int yaw, int roll, boolean afterburner) {
        public static final Input NONE = new Input(0, 0, 0, 0, false);
    }
    public record State(Vec3 velocity, Quaternionf attitude, Vec3 rates, int throttle) { }
    public record Result(Vec3 velocity, Quaternionf attitude, Vec3 rates, int throttle, boolean afterburner) { }
    private FlightController() { }

    public static Result step(State state, Input input, boolean grounded) {
        Quaternionf q = safeAttitude(state.attitude());
        Vec3 v = capSpeed(state.velocity());
        int throttle = Math.max(0, Math.min(100, state.throttle() + axis(input.throttleDelta()) * 2));
        boolean burner = input.afterburner() && throttle >= 80;
        double authority = Math.max(.25, Math.min(1, v.length() / .9));
        Vec3 desired = new Vec3(axis(input.pitch()) * 2.4, -axis(input.yaw()) * .85, axis(input.roll()) * 5.2);
        Vec3 rates = finite(state.rates()) ? state.rates().lerp(desired.scale(authority), .24) : Vec3.ZERO;
        if (grounded) {
            float yaw = yaw(q) + axis(input.yaw()) * (float) Math.min(1.8, .3 + v.length() * 1.5);
            float pitch = (float) Math.max(-12, Math.min(0, pitch(q) + axis(input.pitch()) * 1.3));
            if (input.pitch() == 0) pitch *= .85f;
            q.rotationY((float) Math.toRadians(-yaw)).rotateX((float) Math.toRadians(pitch));
            rates = Vec3.ZERO;
            Vec3 f = transform(q, new Vec3(0, 0, 1)).multiply(1, 0, 1).normalize();
            double speed = Math.max(0, v.dot(f)) + throttle / 100.0 * .032 * (burner ? 1.5 : 1);
            speed *= throttle == 0 ? .86 : input.throttleDelta() < 0 ? .96 : .992;
            v = f.scale(speed);
        } else {
            q.rotateX(rad(rates.x)).rotateY(rad(rates.y)).rotateZ(rad(rates.z)).normalize();
            double bank = transform(q, new Vec3(1, 0, 0)).y;
            q.premul(new Quaternionf().rotationY((float) (-bank * .009 * authority))).normalize();
            Vec3 f = transform(q, new Vec3(0, 0, 1));
            Vec3 up = transform(q, new Vec3(0, 1, 0));
            double speed = v.length();
            v = v.lerp(f.scale(speed), .065 * authority);
            double thrust = throttle / 100.0 * .038 * (burner ? 1.55 : 1);
            double drag = .010 + speed * .0035 + (input.throttleDelta() < 0 ? .018 : 0);
            double lift = .018 * Math.min(1, speed * speed / (.8 * .8));
            v = v.scale(1 - drag).add(f.scale(thrust)).add(up.scale(lift)).add(0, -.018, 0);
        }
        return new Result(capSpeed(v), q, rates, throttle, burner);
    }

    public static boolean canTakeOff(Result r, boolean gear) {
        return gear && r.velocity().horizontalDistance() >= .8 && pitch(r.attitude()) < -7;
    }
    public static Quaternionf safeAttitude(Quaternionf q) {
        if (q == null || !q.isFinite() || q.lengthSquared() < 1e-8f) return new Quaternionf();
        return new Quaternionf(q).normalize();
    }
    public static Vec3 transform(Quaternionf q, Vec3 v) {
        Vector3f result = q.transform(new Vector3f((float) v.x, (float) v.y, (float) v.z));
        return new Vec3(result.x, result.y, result.z);
    }
    public static float yaw(Quaternionf q) {
        Vec3 f = transform(q, new Vec3(0, 0, 1));
        return (float) Math.toDegrees(Math.atan2(-f.x, f.z));
    }
    public static float pitch(Quaternionf q) {
        return (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, transform(q, new Vec3(0, 0, 1)).y))));
    }
    public static double bank(Quaternionf q) {
        return Math.toDegrees(Math.atan2(transform(q, new Vec3(1, 0, 0)).y,
                transform(q, new Vec3(0, 1, 0)).y));
    }
    public static Vec3 capSpeed(Vec3 v) {
        if (!finite(v)) return Vec3.ZERO;
        double speed = Math.hypot(Math.hypot(v.x, v.y), v.z);
        return speed > 3.8 ? v.scale(3.8 / speed) : v;
    }
    private static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }
    private static int axis(int value) { return Math.max(-1, Math.min(1, value)); }
    private static float rad(double degrees) { return (float) Math.toRadians(degrees); }
}
