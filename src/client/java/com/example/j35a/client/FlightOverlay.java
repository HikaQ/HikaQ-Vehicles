package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.GuideLayout;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class FlightOverlay {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("j35a-guide.properties");
    private static boolean visible = true;
    private static ControlGuide guide;

    private FlightOverlay() { }

    static J35AEntity pilot(Minecraft mc) {
        if (mc.screen != null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()
                || !(mc.player.getVehicle() instanceof J35AEntity plane)
                || !plane.isAlive() || plane.getFirstPassenger() != mc.player) return null;
        return plane;
    }

    static void toggle(Minecraft mc, KeyMapping key) {
        visible = !visible;
        if (!visible) mc.gui.setOverlayMessage(Component.translatable("hud.j35a.guide.restore",
                key.getTranslatedKeyMessage()), false);
        else mc.gui.setOverlayMessage(Component.empty(), false);
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, "visible=" + visible + "\n");
        } catch (IOException ex) {
            System.err.println("J35A guide preference could not be saved: " + ex);
        }
    }

    public static void register() {
        if (Files.isRegularFile(FILE)) {
            try (var in = Files.newBufferedReader(FILE)) {
                var prefs = new Properties();
                prefs.load(in);
                visible = !"false".equalsIgnoreCase(prefs.getProperty("visible"));
            } catch (IOException | IllegalArgumentException ex) {
                System.err.println("J35A guide preference could not be read: " + ex);
            }
        }
        HudRenderCallback.EVENT.register((gui, timer) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) return;
            var aircraft = pilot(mc);
            if (aircraft == null) return;
            float delta = timer.getGameTimeDeltaPartialTick(false);
            var readout = aircraft.flightReadout(delta);
            boolean ground = GuideLayout.ground(aircraft.onGround(), readout.y);
            status(gui, mc, aircraft, Math.round(readout.x), delta, ground);
            if (!visible) return;
            if (guide == null) guide = new ControlGuide(mc.options);
            guide.draw(gui, mc.font, aircraft, ground);
        });
    }

    private static void status(GuiGraphics gui, Minecraft mc, J35AEntity plane, int speed, float delta, boolean ground) {
        String top = speed + " km/h    " + I18n.get("hud.j35a.power", plane.getThrottle());
        float gear = plane.gearProgress(delta);
        String position = plane.isGearDown() ? (gear < .99f ? "extending" : "down")
                : (gear > .01f ? "retracting" : "up");
        String mode = I18n.get("hud.j35a." + (plane.isParked() ? (ground ? "parked" : "hold") : plane.isAfterburner() ? "boost"
                        : ground ? "ground" : "air"));
        String bottom = mode + "    " + I18n.get("hud.j35a.gear." + position);
        int width = Math.max(mc.font.width(top), mc.font.width(bottom));
        float scale = GuideLayout.statusScale(gui.guiWidth(), gui.guiHeight(), width + 15);
        gui.pose().pushPose();
        gui.pose().translate(10, 9, 0);
        gui.pose().scale(scale, scale, 1);
        gui.fill(0, 0, 15 + width, 30, 0x99101a24);
        gui.fill(0, 0, 2, 30, plane.isAfterburner() ? 0xffffbf6a : 0xff8adfca);
        gui.drawString(mc.font, top, 8, 5, 0xfffafcff, true);
        gui.drawString(mc.font, bottom, 8, 17, 0xffd0e0e8, true);
        gui.pose().popPose();
    }
}
