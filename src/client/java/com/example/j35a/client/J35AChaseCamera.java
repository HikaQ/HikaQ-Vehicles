package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Camera state only: CameraMixin applies an interpolated aircraft frame on every rendered frame. */
public final class J35AChaseCamera {
    public static int mode; // cockpit, body-relative chase, world-relative orbit
    private static J35AEntity mounted;
    private static float yawOrigin, pitchOrigin;
    public static float lookYaw, lookPitch;
    public static float orbitHeading, distance = 23;
    public static Float previewYaw, previewPitch;
    public static net.minecraft.world.phys.Vec3 previewTarget = net.minecraft.world.phys.Vec3.ZERO;
    private J35AChaseCamera() { }
    public static boolean inPilotView(Minecraft mc) {
        return mode == 0 && mc.options.getCameraType().isFirstPerson() && mc.player != null
                && mc.getCameraEntity() == mc.player && !mc.player.isSpectator()
                && mc.player.getVehicle() instanceof J35AEntity plane && plane.getFirstPassenger() == mc.player;
    }
    public static void register() {
        KeyMapping toggle = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.j35a.chase_camera", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, "key.categories.j35a"));
        KeyMapping center = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.j35a.center_camera", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.j35a"));
        KeyMapping closer = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.j35a.zoom_in", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_EQUAL, "key.categories.j35a"));
        KeyMapping farther = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.j35a.zoom_out", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_MINUS, "key.categories.j35a"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            J35AEntity aircraft = client.player != null && client.player.getVehicle() instanceof J35AEntity a ? a : null;
            if (aircraft != mounted) { mounted = aircraft; resetLook(); if (aircraft != null) orbitHeading = aircraft.getYRot(); }
            while (toggle.consumeClick()) if (aircraft != null && client.screen == null) {
                mode = (mode + 1) % 3; resetLook();
                if (mode == 2) orbitHeading = aircraft.getYRot();
                client.player.displayClientMessage(Component.literal("视角：" + new String[]{"座舱", "机身跟随", "环绕拍摄"}[mode]), true);
            }
            while (center.consumeClick()) resetLook();
            if (aircraft != null && client.screen == null) distance = net.minecraft.util.Mth.clamp(distance + (farther.isDown() ? .4f : 0) - (closer.isDown() ? .4f : 0), Boolean.getBoolean("j35a.preview") ? 2 : 12, 60);
        });
    }
    public static void resetLook() {
        J35APilotLook.center();
        var player = Minecraft.getInstance().player;
        if (player != null) { yawOrigin = player.getYRot(); pitchOrigin = player.getXRot(); }
        lookYaw = lookPitch = 0;
    }
    public static void updateLook(float partial) {
        if (Boolean.getBoolean("j35a.preview") && previewYaw != null) {
            lookYaw = previewYaw; lookPitch = previewPitch; return;
        }
        var p = Minecraft.getInstance().player;
        if (p != null) {
            lookYaw = net.minecraft.util.Mth.wrapDegrees(p.getViewYRot(partial) - yawOrigin);
            lookPitch = net.minecraft.util.Mth.clamp(p.getViewXRot(partial) - pitchOrigin, -80, 80);
        }
    }
}
