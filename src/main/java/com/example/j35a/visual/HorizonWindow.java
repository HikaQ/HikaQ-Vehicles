package com.example.j35a.visual;

/** Cut-corner main display, in local screen units before the panel aspect transform. */
public final class HorizonWindow {
    public static final int HALF_WIDTH = 54, HALF_HEIGHT = 39, CUT = 9;
    private static final int W = HALF_WIDTH, H = HALF_HEIGHT;
    private static final int[] X = {-W+CUT, W-CUT, W, W, W-CUT, -W+CUT, -W, -W};
    private static final int[] Y = {-H, -H, -H+CUT, H-CUT, H, H, H-CUT, -H+CUT};
    public static final int SIDES = X.length;
    public static int x(int corner) { return X[corner]; }
    public static int y(int corner) { return Y[corner]; }
    private HorizonWindow() {}

    @FunctionalInterface
    public interface Triangle {
        void draw(float px, float py, float ax, float ay, float bx, float by, boolean sky);
    }

    @FunctionalInterface
    public interface Chord {
        void draw(float ax, float ay, float bx, float by);
    }

    /** The pivot lies on the horizon and inside the window at every pitch.
     * Fan out to the fixed edges, sharing the same crossing points for both fills
     * and the dividing line. This needs at most ten triangles per frame. */
    public static void draw(float fraction, float bank, Triangle fill, Chord line) {
        double angle = Math.toRadians(bank);
        float nx = (float)Math.sin(angle), ny = (float)Math.cos(angle);
        float shift = H * fraction, px = shift * nx, py = shift * ny;
        float ax = X[SIDES-1], ay = Y[SIDES-1], da = ax*nx + ay*ny - shift;
        float firstX = 0, firstY = 0, lastX = 0, lastY = 0;
        boolean found = false;
        for (int i=0; i<SIDES; i++) {
            float bx = X[i], by = Y[i], db = bx*nx + by*ny - shift;
            if ((da < 0) != (db < 0)) {
                float t = da / (da - db);
                float x = ax + (bx-ax)*t, y = ay + (by-ay)*t;
                if (t > 0) fill.draw(px, py, ax, ay, x, y, da < 0);
                if (t < 1) fill.draw(px, py, x, y, bx, by, db < 0);
                if (!found) {
                    firstX = x; firstY = y; found = true;
                } else {
                    lastX = x; lastY = y;
                }
            } else {
                fill.draw(px, py, ax, ay, bx, by, da < 0);
            }
            ax = bx; ay = by; da = db;
        }
        line.draw(firstX, firstY, lastX, lastY);
    }
}
