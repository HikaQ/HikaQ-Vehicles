package com.example.j35a.visual;

import com.example.j35a.entity.WeaponBay;

import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** Cosmetic timing in game ticks. Re-sampling a paused or rewound frame is stateless. */
public final class MissilePlume {
    public static final double EXIT = WeaponBay.NOSE + 1.881;
    private MissilePlume() {}

    public record Frame(double time, double spark, double gain, double length, double width) {}
    public record Row(double offset, double radius, double light) {}

    public static Frame at(double age,int seed,boolean filming) {
        if (!Double.isFinite(age) || age<=0) return null;
        double time = age*1.87 + (seed & 65535)*(Math.PI*2/65536);
        double start = smooth(age/.48);
        double spark = start*(1-smooth((age-.55)/1.65));
        double stretch = smooth((age-.12)/1.52);
        double pulse = .045*Math.sin(time) + .024*Math.sin(2.27*time);
        double length = .10*start + stretch*(1.57 + .65*spark + pulse);
        return new Frame(time,spark,start*(1+.24*spark+pulse)*(filming?1.12:1),
                length*(filming?1.08:1),1+.52*spark);
    }

    /** Continuous section across the three colour layers, including a feathered last edge. */
    public static Row row(Frame f, double u) {
        double a=13*u-f.time, b=31*u-1.67*f.time;
        double ripple=.65*Math.sin(a)+.35*Math.sin(b);
        double r=(.087+.061*smooth(u/.18))*(1-.67*u)*f.width*(1+.14*u*ripple);
        double fade=1-smooth((u-.06)/.94);
        double intensity=f.gain*fade*(1+.16*u*ripple);
        return new Row(.028*u*u*ripple,r,intensity);
    }
}
