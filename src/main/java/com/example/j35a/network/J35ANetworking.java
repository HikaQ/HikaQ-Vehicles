package com.example.j35a.network;

import com.example.j35a.entity.J35AEntity;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class J35ANetworking {
    public static final int TOGGLE_GEAR = 0;
    public static final int TOGGLE_CANOPY = 1;
    public static final int TOGGLE_BAY = 2;
    public static final int CYCLE_SMOKE = 3;
    public static final int TOGGLE_PARKED = 4;
    public static final int CINEMATIC_EXIT = 6;
    public static final int CYCLE_LIGHTS = 5;
    // 8, 9 and 12 are retired. Old clients must not trigger new actions with those IDs.
    public static final int FIRE_MISSILE = 13;

    private J35ANetworking() {
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(ToggleStateC2SPacket.TYPE, ToggleStateC2SPacket.CODEC);
        PayloadTypeRegistry.playC2S().register(FlightInputC2SPacket.TYPE, FlightInputC2SPacket.CODEC);
        PayloadTypeRegistry.playC2S().register(PilotLookC2SPacket.TYPE, PilotLookC2SPacket.CODEC);
        PayloadTypeRegistry.playC2S().register(PilotSkinC2SPacket.TYPE,PilotSkinC2SPacket.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PilotSkinC2SPacket.TYPE,(packet,context)->{
            var aircraft=pilotedAircraft(context.player(),packet.entityId());
            if(aircraft!=null)aircraft.acceptPilotSkin(context.player(),packet.slim(),packet.pixels());
        });
        ServerPlayNetworking.registerGlobalReceiver(PilotLookC2SPacket.TYPE,(packet,context)->{
            var aircraft=pilotedAircraft(context.player(),packet.entityId());
            if(aircraft!=null)aircraft.acceptPilotLook(context.player(),packet.yaw()/10f,packet.pitch()/10f);
        });
        // Fabric invokes typed play handlers on the server thread.
        ServerPlayNetworking.registerGlobalReceiver(ToggleStateC2SPacket.TYPE, (packet, context) -> {
            ServerPlayer player = context.player();
            J35AEntity aircraft = pilotedAircraft(player, packet.entityId());
            if (aircraft == null) return;
            switch (packet.action()) {
                case TOGGLE_GEAR -> {
                    if (!aircraft.toggleGear()) {
                        player.displayClientMessage(Component.translatable("status.j35a.gear.ground",
                                Component.keybind("key.j35a.gear")), true);
                        return;
                    }
                }
                case CINEMATIC_EXIT -> {
                    if(!aircraft.beginExit(player))
                        player.displayClientMessage(Component.translatable("cabin.j35a.park"),true);
                    return;
                }
                case TOGGLE_CANOPY -> aircraft.toggleCanopy();
                case TOGGLE_BAY -> {
                    aircraft.toggleBay();
                    player.displayClientMessage(aircraft.isBayOpen() ?
                            Component.translatable("missile.j35a.bay",aircraft.missiles()) :
                            Component.translatable("missile.j35a.shut"),true);
                    return;
                }
                case FIRE_MISSILE -> {
                    player.displayClientMessage(aircraft.requestLaunch(player),true);
                    return;
                }
                case CYCLE_SMOKE -> aircraft.cycleSmoke();
                case TOGGLE_PARKED -> aircraft.toggleParked();
                case CYCLE_LIGHTS -> aircraft.cycleLights();
                default -> { return; }
            }
            player.displayClientMessage(statusText(aircraft, packet.action()), true);
        });
        ServerPlayNetworking.registerGlobalReceiver(FlightInputC2SPacket.TYPE, (packet, context) -> {
            ServerPlayer player = context.player();
            J35AEntity aircraft = pilotedAircraft(player, packet.entityId());
            if (aircraft != null) {
                // Physics advances once per entity tick regardless of input packet frequency.
                aircraft.acceptFlightInput(player, packet.input(), packet.unpark() && packet.throttleDelta() > 0);
            }
        });
    }

    private static J35AEntity pilotedAircraft(ServerPlayer player, int entityId) {
        if (player.connection.isAcceptingMessages() && player.isAlive() && !player.isSpectator()
                && player.getVehicle() instanceof J35AEntity aircraft && aircraft.isAlive()
                && aircraft.getId() == entityId && aircraft.getFirstPassenger() == player) {
            return aircraft;
        }
        return null;
    }

    private static Component statusText(J35AEntity aircraft, int action) {
        return Component.translatable(switch (action) {
            case TOGGLE_GEAR -> aircraft.isGearDown() ? "hud.j35a.gear.extending" : "hud.j35a.gear.retracting";
            case TOGGLE_CANOPY -> aircraft.isCanopyOpen() ? "status.j35a.canopy.open" : "status.j35a.canopy.closed";
            case CYCLE_SMOKE -> "status.j35a.smoke." + aircraft.getSmoke();
            case TOGGLE_PARKED -> !aircraft.isParked() ? "status.j35a.resume" :
                    aircraft.onGround() ? "hud.j35a.parked" : "hud.j35a.hold";
            case CYCLE_LIGHTS -> "status.j35a.lights." + aircraft.lightMode();
            default -> "entity.j35a.j35a";
        });
    }
}
