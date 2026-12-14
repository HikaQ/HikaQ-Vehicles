package com.example.j35a.visual;

/** Authored inlet-strake wisps and an upper-wing veil, evaluated at absolute visual time.
 * Positions follow the current model, not measured aerodynamic flow. No particles or history. */
public final class WingCondensation {
    public static final int SPAN = 16, CHORD = 12, ROOT_STEPS = 40;
    public record Point(double x, double y, double z, double alpha) { }
    public record Wisp(double x, double y, double z, double width, double alpha) { }
    private WingCondensation() { }

    public static double span(double u) { return 1.80 + 2.70 * u; }
    public static double chord(double u, double v) { return (.35 - 2.16 * u) * (1 - v) + (-3.95 + .40 * u) * v; }

    /** Bilinear samples baked from the actual OBJ upper skin, including the wing/body blend. */
    public static double height(double u, double v) {
        u = clamp(u) * SPAN; v = clamp(v) * CHORD;
        int i = Math.min(SPAN - 1, (int) u), j = Math.min(CHORD - 1, (int) v);
        double a = u - i, b = v - j;
        var h = WingCondensationProfile.HEIGHT;
        return (h[i][j] * (1 - a) + h[i + 1][j] * a) * (1 - b)
                + (h[i][j + 1] * (1 - a) + h[i + 1][j + 1] * a) * b;
    }

    public static Point sheet(double u, double v, int layer, double strength, double time, long identity) {
        if (!valid(u, v, strength, time) || layer < 0 || layer > 1) return new Point(0, 0, 0, 0);
        double phase = phase(identity), wave = v * 17 - time * .28 + u * 5 + phase;
        double edges = Math.sin(Math.PI * u) * Math.sin(Math.PI * v);
        // Broad but faint veil: the concentrated root wisp carries most of the white detail.
        double spread = Math.exp(-1.6 * u), patch = .66 + .22 * Math.sin(wave) + .12 * Math.sin(wave * 1.73 + u * 16);
        double y = height(u, v) + .075 + edges * (.055 + .028 * Math.sin(wave)) + layer * .065;
        double alpha = clamp(strength) * edges * edges * spread * patch * (layer == 0 ? .20 : .09);
        return new Point(span(u), y, chord(u, v), Math.max(0, alpha));
    }

    public static Wisp root(double t, int strand, double strength, double time, long identity) {
        if (!valid(t, 0, strength, time) || strand < 0 || strand > 1) return new Wisp(0, 0, 0, 0, 0);
        // The actual outer upper inlet corner is (1.616928, .299650, 3.859448).
        // Begin just above/inboard of it, then separate gradually along the strake.
        // Do not clamp the new forward section to the much farther-aft wing sheet.
        double wave = t * 21 - time * .35 + phase(identity) + strand * 2.3;
        double form = FlightEffectEnvelope.smooth(t / .065);
        double aft = FlightEffectEnvelope.smooth((t - .20) / .40);
        double x = 1.59 + .85 * t + (.006 + .012 * strand) * aft * Math.sin(wave);
        double z = 3.82 - 7.62 * t;
        // A smooth lifted path clears the inlet lip and wing/body junction. It is
        // an authored visible streamline, not a coating following every skin dip.
        double y = .35 + .19 * FlightEffectEnvelope.smooth(t) + .020 * aft * Math.cos(wave);
        double fade = form * (.42 + .58 * aft) * Math.pow(1 - t, .60)
                * FlightEffectEnvelope.smooth((1 - t) / .22);
        double patch = .78 + .22 * Math.sin(wave * 1.41 + strand);
        double width = (.018 + .18 * FlightEffectEnvelope.smooth(t)) * (strand == 0 ? 1 : 1.8);
        double diffuse = strand == 0 ? .64 : .16 * FlightEffectEnvelope.smooth(t / .35);
        return new Wisp(x, y, z, width, clamp(strength) * fade * patch * diffuse);
    }

    /** Long shots keep the root core; the fine veil fades away before it is omitted. */
    public static double detail(double distance) { return 1 - FlightEffectEnvelope.smooth((distance - 70) / 100); }
    private static double phase(long identity) { return ((identity ^ (identity >>> 32)) & 65535) * (Math.PI * 2 / 65536); }
    private static double clamp(double value) { return Math.max(0, Math.min(1, value)); }
    private static boolean valid(double u, double v, double strength, double time) {
        return Double.isFinite(u + v + strength + time) && u >= 0 && u <= 1 && v >= 0 && v <= 1 && strength > 0;
    }
}
