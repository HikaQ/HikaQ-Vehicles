package com.example.j35a.visual;

/** Visual cues for the assisted game flight model, not physical humidity or G measurements. */
public final class FlightEffectEnvelope {
    public record Targets(float burner, float trail, float cloud) { }
    private FlightEffectEnvelope() { }
    public static Targets targets(double speed, double aoa, double liftTurn, boolean grounded,
                                  boolean parked, int throttle, boolean afterburner, boolean filming, boolean enabled) {
        if (!enabled || parked || !Double.isFinite(speed) || !Double.isFinite(aoa)
                || !Double.isFinite(liftTurn)) return new Targets(0, 0, 0);
        float burner = afterburner && throttle >= 80 ? (float) (.7 + .3 * smooth((throttle - 80) / 20.0)) : 0;
        if (grounded) return new Targets(burner, 0, 0);
        double flight = smooth((speed - .55) / .65);
        double effort = Math.max(Math.max(0, aoa) / .25, Math.max(0, liftTurn) / .030);
        return new Targets(burner, (float) (flight * smooth((effort - (filming ? .10 : .23)) / .75)),
                (float) (flight * smooth((effort - (filming ? .40 : .65)) / .85)));
    }
    public static float approach(float old, float target, float rise, float fall) {
        return old + (target - old) * (target > old ? rise : fall);
    }
    public static double smooth(double value) {
        double t = Math.max(0, Math.min(1, value)); return t * t * (3 - 2 * t);
    }
}
