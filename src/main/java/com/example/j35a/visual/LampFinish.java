package com.example.j35a.visual;

/** Camera and world-time dependent artwork. All inputs can be replayed in any order. */
public final class LampFinish {
    private LampFinish() {}

    private static float ramp(double start, double end, double value) {
        double t = Math.max(0, Math.min(1, (value - start) / (end - start)));
        return (float)(t * t * (3 - 2 * t));
    }

    public static float night(float sunAngle) {
        return 1 - ramp(-.32, .32, Math.cos(sunAngle));
    }

    public static float headOn(double cosine) {
        return ramp(.10, .95, cosine);
    }

    public static float aboveWing(double cosine) {
        return ramp(-.085, .132, cosine);
    }

    /** Leave the shader pack headroom for bloom without losing the two gel colours. */
    public static int navTint(boolean port, float night) {
        int main = Math.round(166 + 65 * night);
        int other = Math.round(110 + 104 * night);
        int blue = Math.round((port ? 114 : 134) + (port ? 100 : 80) * night);
        return 0xff000000 | ((port ? main : other) << 16) | ((port ? other : main) << 8) | blue;
    }

    public static float visibility(double distance) {
        return 1 - ramp(110, 155, distance);
    }

    /** The footprint is a decal on loaded horizontal block tops, in game units.
     * Its near end follows the interpolated lamp, including on replay seeks. */
    public record Footprint(double x, double z, double dx, double dz) {
        private static final double LENGTH = 13.5, WIDTH = 8.5;

        public static Footprint project(double x, double z, double forwardX, double forwardZ) {
            double len = Math.hypot(forwardX,forwardZ);
            if (!Double.isFinite(x) || !Double.isFinite(z) || !(len > .85 && len <= 1.01)) return null;
            return new Footprint(x, z, forwardX/len, forwardZ/len);
        }

        public float u(double bx, double bz) {
            return (float)(.5 + ((bx-x)*dz - (bz-z)*dx)/WIDTH);
        }

        public float v(double bx, double bz) {
            return (float)(((bx-x)*dx + (bz-z)*dz)/LENGTH);
        }

        private boolean touches(int bx, int bz) {
            // Project the half-extents of a block onto the two decal axes.
            double pad = .5*(Math.abs(dx)+Math.abs(dz));
            return Math.abs(u(bx+.5,bz+.5)-.5) <= .5+pad/WIDTH
                    && Math.abs(v(bx+.5,bz+.5)-.5) <= .5+pad/LENGTH;
        }

        public void spans(Surface surface, Span sink) {
            double halfX = WIDTH*.5*Math.abs(dz), halfZ = WIDTH*.5*Math.abs(dx);
            int x0 = (int)Math.floor(x + Math.min(0, LENGTH*dx) - halfX);
            int x1 = (int)Math.ceil(x + Math.max(0, LENGTH*dx) + halfX);
            int z0 = (int)Math.floor(z + Math.min(0, LENGTH*dz) - halfZ);
            int z1 = (int)Math.ceil(z + Math.max(0, LENGTH*dz) + halfZ);
            for (int bz=z0;bz<z1;bz++) {
                int start = x0;
                for (int bx=x0;bx<=x1;bx++) {
                    if (bx<x1 && touches(bx,bz) && surface.exposed(bx,bz)) continue;
                    if (start<bx) sink.emit(start,bx,bz);
                    start=bx+1;
                }
            }
        }
    }

    @FunctionalInterface public interface Surface { boolean exposed(int x, int z); }
    @FunctionalInterface public interface Span { void emit(int left, int right, int z); }

    public static float pavement(float night, double distance, double height, double upY) {
        if (!(night > 0 && height > .4 && height < 2.1 && distance < 74 && upY > .88)) return 0;
        return .42f * night * (1-ramp(42,74,distance)) * ramp(.4,.83,height)
                * (1-ramp(1.08,2.1,height)) * ramp(.88,.99,upY);
    }
}
