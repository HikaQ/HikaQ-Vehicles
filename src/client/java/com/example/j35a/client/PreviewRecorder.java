package com.example.j35a.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.BufferedOutputStream;
import java.util.concurrent.ArrayBlockingQueue;

/** Development-only real framebuffer capture. It is never enabled in an ordinary mod installation. */
public final class PreviewRecorder {
    private static Process process;
    private static ArrayBlockingQueue<byte[]> queue;
    private static long started, nextFrame, end;
    private static int frames, width, height;
    private static final byte[] END = new byte[0];
    public static void register() {
        // The GameRenderer tail hook captures after shader post-processing.
    }
    public static void start(String name, int seconds) {
        if (!Boolean.getBoolean("j35a.preview") || process != null) return;
        try {
            var target = Minecraft.getInstance().getMainRenderTarget(); width = target.width; height = target.height;
            Path dir = Path.of("../artifacts/video"); Files.createDirectories(dir);
            String safe = name.replaceAll("[^a-zA-Z0-9_-]", "_");
            process = new ProcessBuilder("ffmpeg", "-y", "-hide_banner", "-loglevel", "warning",
                    "-f", "rawvideo", "-pix_fmt", "rgba", "-s", width+"x"+height, "-r", "30", "-i", "-",
                    "-an", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "20", "-threads", "4", "-pix_fmt", "yuv420p",
                    "-movflags", "+faststart", dir.resolve(safe+".mp4").toString())
                    .redirectError(dir.resolve(safe+".log").toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            queue = new ArrayBlockingQueue<>(4); var activeQueue = queue; var activeProcess = process;
            Thread writer = new Thread(() -> {
                try (var out = new BufferedOutputStream(activeProcess.getOutputStream(), 1024*1024)) {
                    while (true) { byte[] frame = activeQueue.take(); if (frame == END) break; out.write(frame); }
                } catch (Exception ex) { System.err.println("J35A recorder: "+ex); }
            }, "j35a-preview-video");
            writer.setDaemon(true); writer.start();
            started = nextFrame = System.nanoTime(); end = started + Math.max(1, Math.min(60, seconds)) * 1_000_000_000L; frames = 0;
        } catch (Exception ex) { process=null; System.err.println("J35A recorder: "+ex); }
    }
    public static void capture() {
        if (process == null) return;
        if (!process.isAlive()) { System.err.println("J35A recorder exited: " + process.exitValue()); process = null; return; }
        long now = System.nanoTime();
        if (now >= end) {
            if (queue.offer(END)) { System.out.println("J35A_VIDEO frames="+frames+" seconds="+(now-started)/1e9); process=null; }
            return;
        }
        if (now < nextFrame || queue.remainingCapacity() == 0) return;
        try (var image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            if (image.getWidth()!=width || image.getHeight()!=height) { end=now; return; }
            ByteBuffer bytes = ByteBuffer.allocate(width*height*4).order(ByteOrder.LITTLE_ENDIAN);
            bytes.asIntBuffer().put(image.getPixelsRGBA());
            int copies = 0;
            while (nextFrame <= now && copies++ < 3 && queue.offer(bytes.array())) { frames++; nextFrame += 33_333_333L; }
        }
    }
}
