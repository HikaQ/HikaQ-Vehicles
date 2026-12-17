package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.network.J35ANetworking;
import com.example.j35a.network.ToggleStateC2SPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class J35AKeyBindings {
    private static final String CATEGORY = "key.categories.j35a";

    private J35AKeyBindings() {
    }

    public static void register() {
        KeyMapping guide = registerKey("guide", GLFW.GLFW_KEY_N);
        KeyMapping cabin = registerKey("cabin", GLFW.GLFW_KEY_I);
        KeyMapping gear = registerKey("gear", GLFW.GLFW_KEY_G);
        KeyMapping canopy = registerKey("canopy", GLFW.GLFW_KEY_C);
        KeyMapping bay = registerKey("bay", GLFW.GLFW_KEY_J);
        KeyMapping missile = registerKey("missile", GLFW.GLFW_KEY_M);
        KeyMapping smoke = registerKey("smoke", GLFW.GLFW_KEY_V);
        KeyMapping parked = registerKey("parked", GLFW.GLFW_KEY_P);
        KeyMapping lights = registerKey("lights", GLFW.GLFW_KEY_B);
        // K is Iris's default shader toggle; U keeps the two features independent.
        KeyMapping effects = registerKey("effects", GLFW.GLFW_KEY_U);

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            // Local UI only. Drain even while outside the seat so a previous click cannot toggle on mount.
            if ((drainClicks(guide) & 1) != 0 && FlightOverlay.pilot(client) != null && !client.options.hideGui)
                FlightOverlay.toggle(client, guide);
            J35AEntity aircraft = getControlledAircraft(client);
            sendClicks(client, aircraft, gear, J35ANetworking.TOGGLE_GEAR);
            sendClicks(client, aircraft, canopy, J35ANetworking.TOGGLE_CANOPY);
            sendClicks(client, aircraft, bay, J35ANetworking.TOGGLE_BAY);
            if (drainClicks(missile)>0 && aircraft != null)
                ClientPlayNetworking.send(new ToggleStateC2SPacket(aircraft.getId(), J35ANetworking.FIRE_MISSILE));
            sendClicks(client, aircraft, smoke, J35ANetworking.CYCLE_SMOKE);
            sendClicks(client, aircraft, parked, J35ANetworking.TOGGLE_PARKED);
            sendClicks(client, aircraft, lights, J35ANetworking.CYCLE_LIGHTS);
            while (cabin.consumeClick()) if (aircraft!=null) client.setScreen(new CabinScreen(aircraft));
            while (effects.consumeClick()) if (aircraft != null)
                client.player.displayClientMessage(net.minecraft.network.chat.Component.translatable(AircraftEffects.cyclePreset()), true);
        });
    }

    private static KeyMapping registerKey(String name, int keyCode) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.j35a." + name, InputConstants.Type.KEYSYM, keyCode, CATEGORY));
    }

    private static J35AEntity getControlledAircraft(Minecraft client) {
        if (client.screen != null || client.player == null || !client.player.isAlive()
                || client.player.isSpectator()
                || !(client.player.getVehicle() instanceof J35AEntity aircraft)
                || aircraft.getFirstPassenger() != client.player || !aircraft.isAlive()
                || !ClientPlayNetworking.canSend(ToggleStateC2SPacket.TYPE)) {
            return null;
        }
        return aircraft;
    }

    private static void sendClicks(Minecraft client, J35AEntity aircraft, KeyMapping key, int action) {
        int clicks = drainClicks(key);
        // C and P overlap vanilla defaults. A single physical press can populate both
        // mappings; use the larger count instead of summing so it never toggles twice.
        if (key.same(client.options.keySaveHotbarActivator)) {
            clicks = Math.max(clicks, drainClicks(client.options.keySaveHotbarActivator));
        }
        if (aircraft == null) {
            return;
        }
        if (key.same(client.options.keySocialInteractions)) {
            // START_CLIENT_TICK runs before vanilla can open the social screen while riding.
            clicks = Math.max(clicks, drainClicks(client.options.keySocialInteractions));
        }

        for (int i = 0; i < clicks; i++) {
            ClientPlayNetworking.send(new ToggleStateC2SPacket(aircraft.getId(), action));
        }
    }

    private static int drainClicks(KeyMapping key) {
        int clicks = 0;
        while (key.consumeClick()) {
            clicks++;
        }
        return clicks;
    }
}
