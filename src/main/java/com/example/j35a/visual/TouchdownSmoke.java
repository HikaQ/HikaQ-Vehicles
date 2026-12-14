package com.example.j35a.visual;

import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** A short, world-anchored visual cue for the two main wheels. Time is in game ticks. */
public final class TouchdownSmoke {
    public static final int LIFETIME = 28;
    public static final int PUFFS = 14; // per wheel
    private static final double TRACK = LandingGearPose.wheelCenter(false, 1).x;
    private static final double AXLE = LandingGearPose.wheelCenter(false, 1).z;
    private TouchdownSmoke() {}

    public record Burst(int tick, double x, double y, double z, double fx, double fz,
                        double speed, double strength) {
        public boolean active(double now) { return now >= tick && now < tick + (double)LIFETIME; }
    }

    /** One detector per live aircraft or per replay index build, never per rendered frame. */
    public static final class Detector {
        private int lastTick, airborne;
        private boolean initialized;
        private double lastX, lastY, lastZ, descent;
        private Burst burst;

        public void reset() {
            initialized = false;
            airborne = 0;
            descent = 0;
            burst = null;
        }

        public Burst step(int tick, double x, double y, double z, double fx, double fz,
                          boolean grounded, boolean parked, boolean wheelsDown) {
            if (!Double.isFinite(x + y + z + fx + fz)) {
                reset();
                return null;
            }
            double dx = x - lastX, dy = y - lastY, dz = z - lastZ;
            double travel2 = dx * dx + dz * dz;
            if (!initialized || tick != lastTick + 1 || travel2 + dy * dy > 25) {
                reset();
            } else {
                if (burst != null && !burst.active(tick)) burst = null;
                // Require a sustained approach. A ground flag flicker, a bumpy taxiway,
                // a stationary spawn or a short bounce must not create another plume.
                if (!grounded && !parked) {
                    airborne++;
                    descent = .78 * descent - .22 * dy;
                } else {
                    if (grounded && !parked && wheelsDown && burst == null && airborne >= 6
                            && descent > .006 && dy <= .04 && travel2 > .28 * .28) {
                        double length = Math.sqrt(fx * fx + fz * fz);
                        if (length > .5 && dx * fx + dz * fz > .18 * length) {
                            double speed = Math.min(1.7, Math.sqrt(travel2));
                            double strength = (.32 + .68 * smooth((speed - .28) / .85))
                                    * (.67 + .33 * smooth(descent / .15));
                            // The displayed origin can still be settling on a runway or
                            // bottom slab when the synchronized ground bit is received.
                            double floor = Math.floor(y * 2 + 1e-5) * .5;
                            burst = new Burst(tick, x, y - floor < .21 ? floor : y, z,
                                    fx / length, fz / length, speed, strength);
                        }
                    }
                    airborne = 0;
                    descent = 0;
                }
            }
            lastTick = tick;
            lastX = x;
            lastY = y;
            lastZ = z;
            initialized = true;
            return burst;
        }
    }

    public record Puff(double x, double y, double z, double width, double height,
                       double angle, double alpha, double shade) {}

    /** Evaluate each wisp from its release time, including sub-tick and reverse playback. */
    public static Puff puff(Burst hit, double now, long identity, int side, int index, boolean filming) {
        if (!hit.active(now)) return null;
        double fraction = index / (double)(PUFFS - 1);
        double release = 2.8 * fraction;
        // Flashback adds a fractional frame to the export's start tick. The same
        // frame can differ by one double ULP between two export ranges. Narrow
        // only the small elapsed interval, never the absolute timeline clock.
        double age = (float)(now - hit.tick) - release;
        if (age <= 0) return null;
        // The seed is independent of render order, frame rate, preset and camera.
        long seed = mix(identity + side * 0x632be59bd9b4e019L + index * 0x9e3779b97f4a7c15L);
        double a = (seed & 65535) / 65535.0, b = ((seed >>> 16) & 65535) / 65535.0;
        double c = ((seed >>> 32) & 65535) / 65535.0, d = (seed >>> 48) / 65535.0;
        double progress = age / (LIFETIME - release);
        double fade = smooth(age / 1.55) * (1 - smooth((progress - .09) / .91));
        double alpha = hit.strength * fade * (filming ? .47 : .31)
                * (1 - .45 * fraction) * (.72 + .45 * b) / (1 + age * .048);
        if (alpha < .003) return null;
        double spread = Math.sqrt(age);
        double drift = (1 - Math.exp(-age * .19)) * hit.speed;
        double along = AXLE + hit.speed * release + drift * (.15 + 1.38 * c) + (a - .5) * .32 * spread;
        double across = side * (TRACK + age * (.008 + .017 * d)) + (b - .5) * .28 * spread;
        double rise = .055 + .064 * spread + age * (.011 + .032 * a);
        double size = (.22 + .26 * spread + .018 * age) * (.82 + .36 * d);
        return new Puff(hit.x + hit.fx * along + hit.fz * across, hit.y + rise,
                hit.z + hit.fz * along - hit.fx * across, size * 1.24, size * (.53 + .25 * c),
                (d - .5) * (.54 + .04 * age), alpha, .77 + .18 * a);
    }

    private static long mix(long x) {
        x = (x ^ x >>> 30) * 0xbf58476d1ce4e5b9L;
        x = (x ^ x >>> 27) * 0x94d049bb133111ebL;
        return x ^ x >>> 31;
    }
}
