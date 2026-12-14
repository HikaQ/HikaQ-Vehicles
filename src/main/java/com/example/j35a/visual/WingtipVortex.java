package com.example.j35a.visual;

/** Small visual condensation filaments, evaluated from emission time instead of frame history. */
public final class WingtipVortex {
    // Maximum displacement from the sample plus ribbon half-width, rounded up.
    public static final double BOUNDS_PADDING = 1.5;
    public static final int LIFETIME = 44;
    public static final int STRANDS = 3; // white core and two sparse wisps

    public record Frame(double sx, double sy, double sz, double ux, double uy, double uz,
                        double tx, double ty, double tz) { }
    public record Section(double span, double up, double width, double alpha) { }

    private WingtipVortex() { }

    /** Use the span and trajectory at emission, never the aircraft's current rotation or camera. */
    public static Frame frame(double sx, double sy, double sz, double tx, double ty, double tz) {
        double t = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (!(t > 1e-8) || !Double.isFinite(t)) { tx = 0; ty = 0; tz = 1; }
        else { tx /= t; ty /= t; tz /= t; }
        double dot = sx * tx + sy * ty + sz * tz;
        sx -= dot * tx; sy -= dot * ty; sz -= dot * tz;
        double s = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (!(s > 1e-8) || !Double.isFinite(s)) {
            // A trajectory nearly along the span can occur during a cut or extreme roll.
            sx = Math.abs(tx) < .8 ? 1 : 0; sy = Math.abs(tx) < .8 ? 0 : 1; sz = 0;
            dot = sx * tx + sy * ty;
            sx -= dot * tx; sy -= dot * ty; sz -= dot * tz;
            s = Math.sqrt(sx * sx + sy * sy + sz * sz);
        }
        sx /= s; sy /= s; sz /= s;
        return new Frame(sx, sy, sz, ty * sz - tz * sy, tz * sx - tx * sz, tx * sy - ty * sx, tx, ty, tz);
    }

    public static Section section(double age, double emittedAt, long identity, int side, int strand,
                                  double strength, boolean filming) {
        if (!Double.isFinite(age) || !Double.isFinite(emittedAt) || !Double.isFinite(strength)
                || age < 0 || age >= LIFETIME || strength <= 0 || strand < 0 || strand >= STRANDS)
            return new Section(0, 0, 0, 0);
        double a = age / LIFETIME, fade = Math.pow(1 - a, 1.7);
        double phase = ((identity ^ (identity >>> 32)) & 65535) * (Math.PI * 2 / 65536);
        double sign = side == 0 ? 1 : -1;
        double span = sign * (.10 * a * a + .025 * a * Math.sin(emittedAt * .13 + phase));
        double up = -.14 * a * a + .018 * a * Math.sin(emittedAt * .09 + phase);
        double alpha = Math.min(1, strength) * fade * (filming ? .62 : .44);
        if (strand == 0) return new Section(span, up, .026 + .0018 * age + .07 * a * a, alpha);

        double form = FlightEffectEnvelope.smooth(age / 6);
        double radius = (.035 + .70 * Math.pow(a, .8)) * form;
        double angle = phase + emittedAt * .11 + age * (.50 + (strand - 1) * .07) + .28 * Math.sin(emittedAt * .27)
                + (strand - 1) * 2.65;
        // Mirroring the transverse component gives opposite rotation on the two sides.
        span += sign * radius * Math.cos(angle);
        up += radius * Math.sin(angle);
        double patch = .14 + .86 * FlightEffectEnvelope.smooth((Math.sin(emittedAt * .31 + phase + strand * 2.1) + .4) / 1.4);
        return new Section(span, up, .05 + .004 * age + .08 * a * a,
                alpha * .64 * form * patch);
    }

    /** Only the thin core survives in long shots; wisps fade out before skipping their vertices. */
    public static double detail(int strand, double distance) {
        if (strand == 0) return 1;
        return 1 - FlightEffectEnvelope.smooth((distance - (strand == 1 ? 140 : 72)) / (strand == 1 ? 100 : 72));
    }
}
