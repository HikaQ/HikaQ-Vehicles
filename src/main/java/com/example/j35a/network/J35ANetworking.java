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
                        player.displayClientMessage(Component.literal("飞机仍在地面，不能收起起落架；离地后再按 G。"), true);
                        return;
                    }
                }
                case CINEMATIC_EXIT -> {
                    if(!aircraft.beginExit(player))
                        player.displayClientMessage(Component.translatable("cabin.j35a.park"),true);
                    return;
                }
                case TOGGLE_CANOPY -> aircraft.toggleCanopy();
                case TOGGLE_BAY -> aircraft.toggleBay();
                case CYCLE_SMOKE -> aircraft.cycleSmoke();
                case TOGGLE_PARKED -> aircraft.toggleParked();
                case CYCLE_LIGHTS -> aircraft.cycleLights();
                default -> { return; }
            }
            player.displayClientMessage(Component.literal(statusText(aircraft, packet.action())), true);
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

    private static String statusText(J35AEntity aircraft, int action) {
        return switch (action) {
            case TOGGLE_GEAR -> "J-35A 起落架：" + (aircraft.isGearDown() ? "放下" : "收起");
            case TOGGLE_CANOPY -> "J-35A 舱盖：" + (aircraft.isCanopyOpen() ? "打开" : "关闭");
            case TOGGLE_BAY -> "J-35A 弹舱：" + (aircraft.isBayOpen() ? "打开" : "关闭");
            case CYCLE_SMOKE -> "J-35A 拉烟：" + switch (aircraft.getSmoke()) {
                case 1 -> "红";
                case 2 -> "黄";
                case 3 -> "蓝";
                default -> "关";
            };
            case TOGGLE_PARKED -> "J-35A 停放：" + (aircraft.isParked() ? "开" : "关");
            case CYCLE_LIGHTS -> "J-35A 灯光：" + lightModeText(aircraft.lightMode()) + "（着陆灯仅在起落架完全放下时点亮）";
            default -> "J-35A";
        };
    }
    public static String lightModeText(int mode) { return switch(mode) { case 1 -> "开启"; case 2 -> "关闭"; default -> "自动"; }; }
}
