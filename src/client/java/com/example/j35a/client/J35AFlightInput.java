package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.network.FlightInputC2SPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

public final class J35AFlightInput {
    private static boolean throttleWasDown;
    private static boolean previewThrottleWasDown;

    private J35AFlightInput() {
    }

    public static void register() {
        KeyMapping pitchUp = registerKey("nose_up", GLFW.GLFW_KEY_DOWN);
        KeyMapping pitchDown = registerKey("nose_down", GLFW.GLFW_KEY_UP);
        KeyMapping rollLeft = registerKey("roll_left", GLFW.GLFW_KEY_LEFT);
        KeyMapping rollRight = registerKey("roll_right", GLFW.GLFW_KEY_RIGHT);

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            // Reuse vanilla movement/jump mappings, avoiding duplicate WASD/Space bindings.
            boolean throttleDown = client.options.keyUp.isDown();
            boolean requestUnpark = throttleDown && !throttleWasDown;
            throttleWasDown = throttleDown;
            if (client.player == null || !client.player.isAlive() || client.player.isSpectator()
                    || !(client.player.getVehicle() instanceof J35AEntity aircraft)
                    || aircraft.getFirstPassenger() != client.player || !aircraft.isAlive()
                    || !ClientPlayNetworking.canSend(FlightInputC2SPacket.TYPE)) {
                return;
            }

            boolean active = client.screen == null && client.isWindowActive();
            int throttle = active ? axis(client.options.keyUp, client.options.keyDown) : 0;
            FlightInputC2SPacket packet = new FlightInputC2SPacket(aircraft.getId(), throttle,
                    active ? axis(pitchDown, pitchUp) : 0,
                    active ? axis(client.options.keyRight, client.options.keyLeft) : 0,
                    active ? axis(rollRight, rollLeft) : 0,
                    active && client.options.keyJump.isDown(), active && requestUnpark && throttle > 0);
            if (Boolean.getBoolean("j35a.preview")) {
                var c = J35APreviewHarness.controls;
                boolean pressed = c.throttleDelta() > 0;
                packet = new FlightInputC2SPacket(aircraft.getId(), c.throttleDelta(), c.pitch(), c.yaw(), c.roll(), c.afterburner(), pressed && !previewThrottleWasDown);
                previewThrottleWasDown = pressed;
            }
            // Send neutral controls while a screen is open, so held controls/afterburner cannot stick.
            ClientPlayNetworking.send(packet);
        });
    }

    private static int axis(KeyMapping positive, KeyMapping negative) {
        return (positive.isDown() ? 1 : 0) - (negative.isDown() ? 1 : 0);
    }

    private static KeyMapping registerKey(String name, int keyCode) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.j35a." + name, InputConstants.Type.KEYSYM, keyCode, "key.categories.j35a"));
    }
}
