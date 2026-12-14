package com.example.j35a.visual;

/** Stateless readouts so the HUD and both instrument panels also agree after replay seeks. */
public final class CockpitDisplay {
    private CockpitDisplay() {}

    public static String digits(int value, int width) {
        String s=Integer.toString(value);
        return s.length()>=width ? s : "0".repeat(width-s.length())+s;
    }

    public static String heading(float degrees) {
        return digits(Math.floorMod(Math.round(degrees),360),3);
    }

    public static String clearance(float metres) {
        return Float.isFinite(metres) && metres>=0 ? digits(Math.round(metres),4) : "----";
    }

    /** Fit the readout just above the hotbar in narrow views. The eye position,
     * field of view, pilot pose and the two ends of free look stay unchanged. */
    public static float viewPitch(float look, int verticalFov) {
        if (verticalFov >= 85 || Math.abs(look) >= 80) return look;
        // Main glass lower edge is .531 below the eye and .753 forward.
        double available = Math.atan(.78 * Math.tan(Math.toRadians(verticalFov * .5)));
        double trim = Math.clamp(Math.toDegrees(Math.atan2(.531, .753) - available), 0, 8);
        float t = look / 80;
        return look + (float)trim * (1 - t*t);
    }

    public static String signed(float value, int width) {
        int n=Math.round(Math.abs(value));
        return (n>0 && value<0 ? "-" : "+")+digits(n,width);
    }

    /** The main and standby displays use the same normalized vertical offset. */
    public static float horizonFraction(float pitch) {
        return Math.max(-.94f,Math.min(.94f,pitch/65f));
    }
}
