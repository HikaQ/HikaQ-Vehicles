package com.example.j35a.entity;

import net.minecraft.world.phys.Vec3;

/** Smooth authoritative positions without mistaking interpolation lag for a teleport. */
public final class FlightPositionInterpolator {
    private static final double DISCONTINUITY_DISTANCE = 64;
    private Vec3 target;
    private int remaining;
    private boolean cruising;
    // Vanilla sends one aircraft update per tick. Allow up to two extra
    // updates drained in one client tick, without accumulating an unbounded lag.
    private static final int MAX_PENDING = 5;

    /** Returns true only when the entity must adopt the new position immediately. */
    public boolean accept(Vec3 current, Vec3 next, int steps) {
        return accept(current, next, steps, false);
    }

    public boolean accept(Vec3 current, Vec3 next, int steps, boolean localFlight) {
        // The eight-block limit belongs to relative packet encoding. A rendered
        // aircraft can legitimately trail its network position by more than that.
        // Compare successive authoritative positions to detect an actual jump.
        Vec3 delta = next.subtract(target == null ? current : target);
        boolean immediate = steps <= 0 || Math.abs(delta.x) >= DISCONTINUITY_DISTANCE
                || Math.abs(delta.y) >= DISCONTINUITY_DISTANCE || Math.abs(delta.z) >= DISCONTINUITY_DISTANCE;
        // A second consecutive update drained before the next tick adds one
        // tick of travel. Resetting both to a fresh three-tick window makes
        // the first step 4/3 speed, followed by a visible slowdown. Account for
        // unconsumed travel instead. Never extrapolate past the newest sample.
        double stride2 = delta.lengthSqr();
        boolean fast = localFlight && steps == 3 && target != null
                && stride2 >= 1.2 * 1.2 && stride2 <= 3.81 * 3.81;
        if (fast && cruising) remaining = Math.min(MAX_PENDING, remaining + 1);
        else remaining = immediate ? 0 : Math.min(3, steps);
        cruising = fast && !immediate;
        target = next;
        return immediate;
    }

    public Vec3 tick(Vec3 current) {
        if (remaining <= 0) {
            // The buffer really underflowed. Restart at the normal delay once
            // movement resumes. Two missed deliveries alone still fit exactly.
            cruising = false;
            return current;
        }
        Vec3 next = current.lerp(target, 1.0 / remaining);
        --remaining;
        return next;
    }
}
