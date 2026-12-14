package com.example.j35a.visual;

import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** Visual-only wet weather cues. Evaluate directly at the displayed frame,
 * including a fractional tick in a paused or reverse-seeked recording. */
public final class RainEffects {
    public static final int WISPS = 32;
    public static final int DROPS = 44;
    public record Drop(double behind, double across, double height, double slope, double width, double alpha) {}
    public record Motion(float speed, boolean rolling) {}
    public static final Motion STILL = new Motion(0, false);
    public record Wisp(double behind, double lateral, double rise, double width, double height,
                       double angle, double alpha) {}
    private RainEffects() {}

    public static float spray(Motion motion, float gear, float rain, double age) {
        if (!motion.rolling || gear < .98f || !Float.isFinite(motion.speed + rain + gear)
                || motion.speed <= .035f || motion.speed > 5 || rain <= 0 || !(age > 0)) return 0;
        return (float)(smooth(rain) * smooth(age / 3) * smooth((motion.speed - .035) / .18)
                * (.28 + .72 * smooth(motion.speed / 1.15)));
    }

    public static float glass(float rain, double distance, boolean filming) {
        return (float)(smooth(rain) * (1 - smooth((distance - 7) / 12)) * (filming ? 1 : .69));
    }

    // All shader animation periods divide 120 seconds. Reduce before narrowing to float.
    public static float seconds(double tick) {
        return (float)((tick - 2400 * Math.floor(tick / 2400)) / 20);
    }

    /** A few backlit streaks lift away from the contact patch and fall back to the surface. */
    public static Drop drop(double tick, long seed, int wheel, int i, float speed,
                            float amount, boolean filming, double age) {
        long key = random(seed + 347, wheel, i);
        double a = (key & 65535)/65535., b = ((key >>> 16)&65535)/65535.;
        double c = ((key >>> 32)&65535)/65535., d = (key >>> 48)/65535.;
        double life = 2.6 + 1.35*d;
        double phase = tick / life + a;
        double t = (float)(phase - Math.floor(phase));
        double alpha = amount * smooth(t/.09) * (1-smooth((t-.35)/.65)) * smooth(age-t*life)
                * (filming ? .64 : .40);
        if (alpha < .003) return null;
        double scale = (wheel == 0 ? .62 : 1) * (.22+.75*Math.min(speed,1.5));
        double length = (.88+1.85*b)*scale;
        double arc = (.19+.55*c)*scale;
        return new Drop(.13+length*t, (d-.5)*t*scale*1.8, .035+arc*4*t*(1-t),
                (1-2*t)*4*arc/length, .008+.015*a, alpha);
    }

    private static long random(long identity, int wheel, int i) {
        long key = identity + i * 0x9e3779b97f4a7c15L + wheel * 0x632be59bd9b4e019L;
        key = (key ^ key >>> 30) * 0xbf58476d1ce4e5b9L;
        key = (key ^ key >>> 27) * 0x94d049bb133111ebL;
        return key ^ key >>> 31;
    }

    /** Low translucent fan. The front wheel throws a shorter, narrower stream.
     * Stratify the release times to avoid gaps, fading both ends of every cycle. */
    public static Wisp wisp(double tick, long identity, int wheel, int i, float speed,
                            float amount, boolean filming, double age) {
        if (amount <= 0) return null;
        boolean front = wheel == 0;
        long key = random(identity, wheel, i);
        double a = (key & 65535)/65535., b = ((key >>> 16)&65535)/65535.;
        double c = ((key >>> 32)&65535)/65535., d = (key >>> 48)/65535.;
        double life = (front ? 5.4 : 8.2) * (.97 + .06 * d);
        double phase = tick/life + (i+a)/WISPS;
        double t = (float)(phase - Math.floor(phase));
        double fade = smooth(t/.085) * (1 - smooth((t-.12)/.88)) * smooth((age-t*life)/1.5);
        double alpha = amount * fade * (filming ? .215 : .143) * (front ? .63 : 1) * (.74+.42*a);
        if (alpha < .003) return null;
        double s = Math.min(speed, 1.6);
        double behind = .12 + (.13 + .77*s) * life * t * (.5+.5*t);
        double scale = (front ? .66 : 1) * (.53 + .53*s);
        double spread = scale * (.095 + 1.1*t);
        double lateral = (2*b-1 + wheel*.26)*spread;
        double rise = .046 + (.38 + .42*c) * scale * Math.pow(t,.74);
        return new Wisp(behind, lateral, rise, (.21+.99*t)*scale*(.78+.54*a),
                (.12+.70*t)*scale*(.75+.48*b), (d-.5)*.83, alpha);
    }
}
