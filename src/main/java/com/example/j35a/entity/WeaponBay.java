package com.example.j35a.entity;

/** Model-space positions and timings for the four-slot game loadout. */
public final class WeaponBay {
    public static final int CAPACITY = 4, OPEN_TICKS = 18, DROP_TICKS = 6, RELOAD_TICKS = 60;
    // The skin ends at .800. A small outboard pivot offset lifts the aft
    // bevel clear of the curved fuselage for the entire opening arc.
    public static final float HINGE_X = .806f, FLOOR = -.835f, CENTER_Z = .165f, RACK_Y = -.533f;
    public static final float NOSE = 1.89f;
    private WeaponBay() {}

    public static int advance(int step, boolean open) {
        return Math.clamp(step + (open ? 1 : -1), 0, OPEN_TICKS);
    }

    public static float angle(float step) {
        float t = Math.clamp(step / OPEN_TICKS, 0f, 1f);
        return 1.60f * t * t * (3 - 2*t);
    }

    // Alternate sides, emptying the centre pair first.
    public static float slot(int index) {
        if (index < 0 || index >= CAPACITY) throw new IllegalArgumentException("Invalid bay slot");
        return (index % 2 == 0 ? 1 : -1) * (index < 2 ? .187f : .561f);
    }

    public static float height(float step) {
        float t = Math.clamp(step / DROP_TICKS, 0f, 1f);
        return RACK_Y - 1.04f * t * (.65f + .35f*t);
    }

    public static boolean mayBreakBlocks(boolean atLaunch, boolean atImpact) {
        return atLaunch && atImpact;
    }
}
