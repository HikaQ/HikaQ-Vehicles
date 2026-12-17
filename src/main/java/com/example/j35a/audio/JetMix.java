package com.example.j35a.audio;

import com.example.j35a.entity.WeaponBay;
import java.util.Locale;

/** One envelope per aircraft. Inputs are sampled at 20 Hz, speed in blocks per tick.
 * No emitter knows about entities, audio devices or the Flashback API here. */
public final class JetMix {
    public enum Voice {
        CORE, INLET, REHEAT, CABIN, WIND, RUNWAY, RAIN, HYDRAULIC,
        LOCK, LATCH, LIGHTOFF, TOUCHDOWN, BAY_LOCK, RACK, IGNITION;
        public String path() { return "aircraft." + name().toLowerCase(Locale.ROOT); }
        public boolean loop() { return ordinal() < LOCK.ordinal(); }
    }

    public record Input(double range, double front, double speed, double throttle,
                        boolean boost, boolean parked, boolean grounded, boolean cockpit,
                        double canopy, double gear, double wet, double descent,
                        int doorStep, int dropStep, int stores) {}

    public static final double RANGE = 208;
    private final float[] gains = new float[Voice.values().length];
    private final float[] pitches = new float[gains.length];
    private Input prev;
    private boolean gearTransit, glassTransit;
    private double spin, engine, flame, cabin, approach, surface, wind, water, sink;
    private int airborne, lockout, ignitionDelay;

    public float gain(Voice v) { return gains[v.ordinal()]; }
    public float pitch(Voice v) { return pitches[v.ordinal()]; }
    private void set(Voice v, double level, double pitch) {
        gains[v.ordinal()] = (float)clamp(level);
        pitches[v.ordinal()] = (float)Math.max(.51,Math.min(1.88,pitch));
    }
    private static double clamp(double x) { return Math.max(0,Math.min(x,1)); }
    private static double ease(double x) { x=clamp(x); return x*x*(3-2*x); }
    private static double slew(double x,double y,double rise,double fall) {
        return x+(y-x)*(y>x?rise:fall);
    }
    private static boolean moving(double x,double y) {
        return Math.abs(x-y)>.0005 && Math.abs(x-y)<.24;
    }
    private static boolean end(double x) { return x<=.002 || x>=.998; }

    public void step(Input s) {
        boolean first=prev==null;
        if(first) prev=s;
        double power=clamp(s.throttle/100.);
        boolean firing=s.boost && !s.parked && power>=.80;
        double target=s.parked?0:1;
        engine=slew(engine,target,.12,.19);
        spin=slew(first?power:spin,power*target,.166,.092);
        flame=slew(flame,firing?1:0,.33,.16);
        cabin=slew(cabin,s.cockpit?1-.81*ease(s.canopy):0,.42,.38);
        double free=1-cabin;
        // Use the change of range, so a camera tracking the jet hears no spurious pitch bends.
        double closing=prev.range-s.range;
        if (Math.abs(closing)>5 || s.cockpit || prev.cockpit!=s.cockpit) approach=0;
        else approach=slew(approach,closing,.46,.46);
        double shift=1./(1.-Math.clamp(approach,-4.,4.)*20/343.);
        double nose=ease(.5+.5*s.front);
        double fade=ease((RANGE-s.range)/56.);
        double near=1/Math.sqrt(1+Math.pow(s.range/27.,2)) * fade;
        double local=near*ease((65-s.range)/33.);
        double dry=near*free;
        double speed=clamp(s.speed/3.8);
        double roll=s.grounded && !s.parked && s.gear>.97?ease(s.speed/.96):0;
        surface=slew(surface,roll,.36,.18);
        wind=slew(wind,s.parked?0:ease(s.speed/2.7),.18,.19);
        water=slew(water,s.wet,.16,.17);
        double rpm=Math.sqrt(spin);
        // The rear and intake have different spectra, pitch curves and radiation patterns.
        // Let a jet under load carry beyond the near field. Keep the same
        // idle level and leave mechanical sounds and wind on the old curve.
        double load=ease((spin-.22)/.78);
        double exhaust=free*fade/Math.hypot(1,s.range/(27+6*load));
        set(Voice.CORE,exhaust*engine*(.135+.685*spin+.063*load)*(.98-.36*nose),(.78+.36*rpm)*shift);
        set(Voice.INLET,dry*engine*(.119+.26*rpm)*(.48+.52*nose),(.60+.86*rpm)*shift);
        set(Voice.REHEAT,exhaust*flame*(.935-.36*nose),(.93+.07*spin)*shift);
        set(Voice.CABIN,cabin*engine*(.12+.34*spin+.22*flame),.76+.35*rpm);
        set(Voice.WIND,wind*(.34*cabin+.17*dry),(.74+.49*speed)*shift);
        set(Voice.RUNWAY,surface*local*(.31+.12*water)*(1-.52*cabin),(.58+.64*ease(s.speed/2))*shift);
        set(Voice.RAIN,cabin*water*(.235-.11*wind),1+.17*speed);

        boolean gear=moving(s.gear,prev.gear), glass=moving(s.canopy,prev.canopy);
        gearTransit|=gear;
        glassTransit|=glass;
        double mech=local*(.62+.38*cabin);
        // Use synchronized steps, not a per-frame angle or a key press. A new
        // listener or a seek into an open bay must not replay the sequence.
        int doorDelta=s.doorStep-prev.doorStep;
        boolean door=doorDelta!=0 && Math.abs(doorDelta)<=4;
        boolean seated=door && (s.doorStep==0 || s.doorStep==WeaponBay.OPEN_TICKS);
        boolean release=prev.dropStep==0 && s.dropStep>0 && s.doorStep==WeaponBay.OPEN_TICKS;
        boolean fired=prev.stores==s.stores+1 && prev.doorStep==WeaponBay.OPEN_TICKS
                && s.doorStep>=WeaponBay.OPEN_TICKS-1;
        double pump=gear?.27:glass?.18:door?.22:0;
        set(Voice.HYDRAULIC,slew(gain(Voice.HYDRAULIC),mech*pump,.53,.42),
                (gear?(s.gear<prev.gear?1.1:.92):glass?.73:doorDelta>0?1.23:1.02)*shift);
        set(Voice.BAY_LOCK,seated?local*(.49-.17*cabin):0,s.doorStep==0?.87:1.04);
        set(Voice.RACK,release?near*(.62-.18*cabin):0,shift*(1-.07*cabin));
        set(Voice.IGNITION,fired?near*(.91-.53*cabin):0,shift*(1-.16*cabin));
        set(Voice.LOCK,gearTransit && end(s.gear)?.4*mech:0,s.gear>.5?.91:1.07);
        set(Voice.LATCH,glassTransit && end(s.canopy)?.38*mech:0,s.canopy>.5?1.12:.94);
        if(end(s.gear)) gearTransit=false;
        if(end(s.canopy)) glassTransit=false;

        boolean light=firing && !first && (!prev.boost || prev.parked || prev.throttle<80) && ignitionDelay<=0;
        set(Voice.LIGHTOFF,light?near*(.58-.30*cabin):0,shift);
        ignitionDelay=light?12:Math.max(0,ignitionDelay-1);
        boolean land=s.grounded && !s.parked && s.gear>.97 && airborne>=6 && lockout==0
                && s.speed>.28 && sink>.005;
        set(Voice.TOUCHDOWN,land?local*(.27+.31*ease(sink/.19))*(1-.39*cabin):0,shift);
        lockout=land?26:Math.max(0,lockout-1);
        if(s.grounded || s.parked) { airborne=0; sink=0; }
        else { airborne++; sink=Math.max(sink*.78,s.descent); }
        prev=s;
    }
}
