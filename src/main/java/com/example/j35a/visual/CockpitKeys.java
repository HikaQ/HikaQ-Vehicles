package com.example.j35a.visual;

/** Paired game indicators on the brow and consoles. Resolve each frame from
 * the same data as the screens so seeking needs no timers or retained state. */
public record CockpitKeys(boolean parked, AircraftLights.State lights, int power, boolean boost,
                          float gear, float canopy) {
    public enum Lamp {
        // The lens adds these channels to a cool grey key, including a soft spill.
        OFF(0), MINT(0x38d674), ICE(0x3a8ced), AMBER(0xee7919);
        public final int rgb;
        Lamp(int rgb) { this.rgb = rgb; }
    }

    // Order matches the six pictograms in tools/CockpitKeyAtlas.java.
    public enum Key { HOLD, LANDING, NAV, POWER, GEAR, GLASS }
    private static final Key[] LEFT = {Key.HOLD, Key.LANDING, Key.NAV};
    private static final Key[] RIGHT = {Key.POWER, Key.GEAR, Key.GLASS};

    /** Index zero is nearest the main display on both panels. */
    public static Key at(int side, int index) {
        return (side > 0 ? LEFT : RIGHT)[index];
    }

    public Lamp lamp(Key key) {
        return switch (key) {
            case HOLD -> parked ? Lamp.AMBER : Lamp.OFF;
            case LANDING -> lights.landing() ? Lamp.ICE : Lamp.OFF;
            case NAV -> lights.navigation() ? Lamp.MINT : Lamp.OFF;
            case POWER -> boost ? Lamp.AMBER : power > 0 ? Lamp.ICE : Lamp.OFF;
            case GEAR -> !Float.isFinite(gear) || gear < .001f ? Lamp.OFF
                    : gear > .999f ? Lamp.MINT : Lamp.AMBER;
            case GLASS -> canopy > .001f ? Lamp.AMBER : Lamp.OFF;
        };
    }

    /** Printed legends remain visible even when the adjacent lamp is off. */
    public static int ink(float night) {
        return CockpitLighting.mix(0xffc3d3dc, 0xff86c8e6, night);
    }
}
