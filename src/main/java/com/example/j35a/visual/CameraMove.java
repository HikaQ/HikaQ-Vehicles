package com.example.j35a.visual;

/** Shots in the same local frame as AirframeCamera. Flashback interpolates the baked keys. */
public enum CameraMove {
    ORBIT("orbit"), NOSE("nose"), PUSH("push"), TAIL("tail"), GEAR("gear"), LANDING("landing");

    public static final int DURATION = 80;
    public static final int SPACING = 4;
    // Flashback's position offset is the pivot. Positive view Z pulls the eye
    // back from that pivot, keeping it centred even between the baked keys.
    public record Sample(double x, double y, double z, float yaw, float pitch, double pullback) {
        public Sample(double x, double y, double z, float yaw, float pitch) {
            this(x, y, z, yaw, pitch, 0);
        }
    }
    static final double TAIL_Y = -.06, TAIL_Z = -7.45;
    // Leave room behind the near tyre for the puff at contact.
    static final double LANDING_X = 1.37, LANDING_Y = -1.59, LANDING_Z = -1.62;
    static final double ROLLOUT_X = .78, ROLLOUT_Y = .27, ROLLOUT_Z = -3.10;
    public static final int INTERVALS = DURATION / SPACING;
    public static final Options DEFAULT = new Options(4, false, false);
    /** Twenty equal intervals at 20 ticks/second, even for 1 s moves. */
    public record Options(int seconds,boolean mirror,boolean reverse) {
        public Options {
            if(seconds<1 || seconds>20) throw new IllegalArgumentException("duration");
        }
        public int ticks() { return seconds*INTERVALS; }
        public boolean fits(int start,int last,Integer next) {
            return start>=0 && last>=start && last-start>=ticks() && (next==null || next>start+ticks());
        }
        public Sample key(CameraMove move,int index) {
            if(index<0 || index>INTERVALS) throw new IllegalArgumentException("key");
            Sample p=move.sample((reverse?INTERVALS-index:index)*SPACING);
            // Mirror position and unwrapped yaw together so a pass through 180 stays continuous.
            return mirror?new Sample(-p.x,p.y,p.z,-p.yaw,p.pitch,p.pullback):p;
        }
        /** Keep a selected key between regular samples on the same linear path. */
        public Sample at(CameraMove move, int elapsed) {
            if (elapsed<0 || elapsed>ticks()) throw new IllegalArgumentException("Outside camera move");
            int i=elapsed/seconds;
            Sample a=key(move,i);
            if (elapsed%seconds==0) return a;
            Sample b=key(move,i+1);
            double f=(double)(elapsed%seconds)/seconds;
            return new Sample(a.x+(b.x-a.x)*f,a.y+(b.y-a.y)*f,a.z+(b.z-a.z)*f,
                    (float)(a.yaw+(b.yaw-a.yaw)*f),(float)(a.pitch+(b.pitch-a.pitch)*f),
                    a.pullback+(b.pullback-a.pullback)*f);
        }
    }
    public final String label;

    CameraMove(String id) {
        label = "j35a.flashback.move." + id;
    }

    /** The end tick must be free too. Only the selected start key may be replaced. */
    public static boolean fits(int start, int lastTick, Integer nextKey) {
        return DEFAULT.fits(start,lastTick,nextKey);
    }

    public Sample sample(int elapsed) {
        if (elapsed < 0 || elapsed > DURATION) throw new IllegalArgumentException("Outside camera move");
        double t = (double) elapsed / DURATION;
        double s = t * t * (3 - 2 * t);
        return switch (this) {
            case ORBIT -> orbit(1.027, 4.916, 1.67 - .13 * Math.sin(Math.PI * s), 68 + 78 * s, 6 + 12 * s);
            case PUSH -> orbit(.985, 4.475, 3.08 - 2.14 * s, 109 + 38 * s, 10 - 2 * s);
            // Leave room for the nearer fin at 56 degrees, then close in as the two tips align.
            case TAIL -> new Sample(0, TAIL_Y, TAIL_Z, (float)(-62 * (1-s)),
                    (float)(-7 - 1.5*s), 8.45 - 2.75*s);
            // Store the resting hub as the pivot. Only the orbit is timed by
            // these keys. The subject follows the actual animation at playback.
            case GEAR -> {
                var wheel=LandingGearPose.wheelCenter(false,-1);
                yield new Sample(wheel.x,wheel.y,wheel.z,(float)(-116+73*s),
                        (float)(-42-18*s),1.50+.86*s);
            }
            case LANDING -> {
                // Ease into the close-up at the midpoint and linger through
                // compression before pulling back to the rear quarter.
                double approach = Math.max(0, 1 - 2*t);
                double rollout = Math.max(0, (t - .55) / .45);
                double in = approach*approach*(3 - 2*approach);
                double out = rollout*rollout*(3 - 2*rollout);
                // Ease the apparent change in scale. Raise the aim towards
                // the tail as it comes into view, keeping the eye near the strip.
                double distance = 2.42*Math.pow(12.65/2.42, out);
                double pan = (distance-2.42)/(12.65-2.42);
                double lift = (ROLLOUT_Y-LANDING_Y)*pan;
                double pitch = 1 - out + 11*in - Math.toDegrees(Math.asin(lift/distance));
                yield new Sample(-LANDING_X+(LANDING_X-ROLLOUT_X)*pan, LANDING_Y+lift,
                        LANDING_Z+(ROLLOUT_Z-LANDING_Z)*pan, (float)(-117+100*s),
                        (float)pitch, distance+2.98*in);
            }
            case NOSE -> {
                double x = 4.65 * (1 - 2 * s);
                double y = .84 + .72 * Math.sin(Math.PI * s);
                double z = 10.45 + .65 * Math.sin(Math.PI * s);
                // Pan around a point farther aft to keep both wingtips in frame.
                // Keep the tilt on the nose, and pass through 180 without wrapping.
                double yaw = 180 - Math.toDegrees(Math.atan2(x, z - 3.45));
                double pitch = Math.toDegrees(Math.atan2(y - .35, Math.hypot(x, z - 6.95)));
                yield new Sample(x, y, z, (float) yaw, (float) pitch);
            }
        };
    }

    private static Sample orbit(double aimY, double aimZ, double radius, double yaw, double pitch) {
        double angle = Math.toRadians(yaw);
        return new Sample(radius * Math.sin(angle), aimY + radius * Math.tan(Math.toRadians(pitch)),
                aimZ - radius * Math.cos(angle), (float) yaw, (float) pitch);
    }
}
