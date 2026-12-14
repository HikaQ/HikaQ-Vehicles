package com.example.j35a.entity;

import com.google.gson.JsonArray;
import net.minecraft.world.phys.Vec3;

/** Position-packet evidence for the opt-in QA harness; inactive in ordinary games. */
public final class FlightMotionDiagnostics {
    private static final boolean ENABLED = Boolean.getBoolean("j35a.preview");
    private static JsonArray packets;
    private static long start;
    private FlightMotionDiagnostics() { }
    public static void start() {
        if (!ENABLED) return;
        packets = new JsonArray(); start = System.nanoTime();
    }
    public static void position(Vec3 current, Vec3 target, int steps, boolean snap) {
        if (packets == null || packets.size() >= 20000) return;
        JsonArray row = new JsonArray(); row.add((System.nanoTime()-start)/1_000_000.0);
        for (double v : new double[]{current.x,current.y,current.z,target.x,target.y,target.z}) row.add(v);
        row.add(steps); row.add(snap); packets.add(row);
    }
    public static JsonArray finish() { JsonArray result = packets; packets = null; return result; }
}
