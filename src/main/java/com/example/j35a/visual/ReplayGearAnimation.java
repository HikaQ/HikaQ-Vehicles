package com.example.j35a.visual;

import java.util.Objects;
import java.util.UUID;

/** A visual edit evaluated from absolute replay time, independent of seek history. */
public record ReplayGearAnimation(UUID replay,UUID aircraft,double startTick,double durationTicks,double untilTick) {
    public ReplayGearAnimation {
        Objects.requireNonNull(replay);Objects.requireNonNull(aircraft);
        if(!Double.isFinite(startTick)||!Double.isFinite(durationTicks)||!Double.isFinite(untilTick)
                ||startTick<0||durationTicks<=0||untilTick<startTick+durationTicks)
            throw new IllegalArgumentException("Invalid replay gear timing");
    }
    public float progress(UUID currentReplay,UUID currentAircraft,double tick,float recorded) {
        if(!replay.equals(currentReplay)||!aircraft.equals(currentAircraft)||!Double.isFinite(tick)
                ||tick<startTick||tick>=untilTick)return recorded;
        double u=Math.min(1,(tick-startTick)/durationTicks);
        return (float)(1-u*u*(3-2*u));
    }
}
