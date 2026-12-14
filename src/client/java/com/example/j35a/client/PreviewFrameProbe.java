package com.example.j35a.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.FlightMotionDiagnostics;
import net.minecraft.client.Minecraft;
import java.nio.file.Files;
import java.nio.file.Path;

/** Inert outside the opt-in QA client. Samples completed-frame intervals in memory. */
public final class PreviewFrameProbe {
    private static long previous, end, start;
    private static String name;
    private static JsonArray frames, motion;
    public static void start(String label, int seconds) {
        if (!Boolean.getBoolean("j35a.preview")) return;
        name = label.replaceAll("[^a-zA-Z0-9_-]", "_");
        frames = new JsonArray(); motion = new JsonArray(); previous = 0;
        start = System.nanoTime();
        end = start + Math.max(5, Math.min(45, seconds)) * 1_000_000_000L;
        FlightMotionDiagnostics.start();
    }
    public static void frame() {
        if (frames == null) return;
        long now = System.nanoTime();
        if (previous != 0) frames.add((now - previous) / 1_000_000.0);
        previous = now;
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getVehicle() instanceof J35AEntity plane) {
            float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
            var p = plane.getPosition(partial); var c = mc.gameRenderer.getMainCamera().getPosition();
            JsonArray row = new JsonArray(); row.add((now-start)/1_000_000.0);
            for (double v : new double[]{p.x,p.y,p.z,c.x,c.y,c.z}) row.add(v);
            row.add(partial); row.add(plane.tickCount);
            row.add(mc.getSingleplayerServer() == null ? -1 : mc.getSingleplayerServer().getAverageTickTimeNanos()/1_000_000.0);
            motion.add(row);
        }
        if (now < end && frames.size() < 12000) return;
        JsonObject result = new JsonObject();
        result.addProperty("measurement", "completed-frame intervals; milliseconds; includes frame pacing");
        result.add("milliseconds", frames); frames = null;
        result.addProperty("motion_columns", "elapsed_ms,plane_x,plane_y,plane_z,camera_x,camera_y,camera_z,partial_tick,client_tick,server_average_ms");
        result.add("motion", motion); motion = null;
        result.addProperty("packet_columns", "elapsed_ms,current_x,current_y,current_z,target_x,target_y,target_z,steps,snap");
        result.add("position_packets", FlightMotionDiagnostics.finish());
        try {
            Path folder = Path.of("../artifacts/game"); Files.createDirectories(folder);
            Files.writeString(folder.resolve(name + "-frames.json"), result.toString());
        } catch (Exception error) { throw new IllegalStateException("Cannot save QA frame timings", error); }
    }
}
