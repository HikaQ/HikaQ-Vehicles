package com.example.j35a;

import com.example.j35a.command.J35Command;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.network.J35ANetworking;
import com.example.j35a.registry.ModEntities;
import com.example.j35a.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class J35AMod implements ModInitializer {
    public static final String MOD_ID = "j35a";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModEntities.initialize();
        com.example.j35a.registry.MissileRules.initialize();
        ModItems.initialize();
        com.example.j35a.registry.ModParticles.initialize();
        com.example.j35a.registry.ModSounds.initialize();
        J35ANetworking.register();
        J35Command.register();
        // Shutdown can save players before their individual disconnect events.
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) releaseSeat(server, player);
        });
    }

    public static void releaseSeat(MinecraftServer server, ServerPlayer player) {
        // Keep the integrated world's owner's normal save-and-resume behavior.
        if (player.getVehicle() instanceof J35AEntity plane && !server.isSingleplayerOwner(player.getGameProfile())) {
            plane.releaseOnDisconnect(player);
        }
    }
}
