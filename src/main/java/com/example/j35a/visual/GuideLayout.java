package com.example.j35a.visual;

/** Dimensions in Minecraft GUI units. Leave the speed readout and hotbar clear at every GUI scale. */
public record GuideLayout(float x, float y, float scale) {
    public static final int STEP = 17, EXTRA = 7;
    public static int height(int rows) { return rows * STEP + EXTRA; }

    public static GuideLayout fit(int width, int height, int rows, int contentWidth) {
        // Reserve the middle of the picture for the cockpit, including in a narrow window.
        int needed = height(rows);
        float available = Math.min(width * .22f, height * .38f) - 10;
        float scale = Math.min(1f, Math.min(height * .55f / needed, available / contentWidth));
        return new GuideLayout(10, Math.round((height - needed * scale) / 2), scale);
    }

    public static float statusScale(int width, int height, int contentWidth) {
        return Math.min(1, Math.min(height / 355f, width * .30f / contentWidth));
    }

    // A stationary aircraft can have a false onGround flag, even when parked on the runway.
    // A negative height indicates unavailable terrain data.
    public static boolean ground(boolean contact, float aboveGround) {
        return contact || (aboveGround >= 0 && aboveGround < .12f);
    }
}
