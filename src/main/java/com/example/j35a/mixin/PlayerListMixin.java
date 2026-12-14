package com.example.j35a.mixin;

import com.example.j35a.J35AMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
abstract class PlayerListMixin {
    // A channel close can run on the network thread. Use the server's actual removal
    // boundary, before save(player) writes RootVehicle and removes it from the level.
    @Inject(method = "remove(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"))
    private void j35a$leaveVehicleInWorld(ServerPlayer player, CallbackInfo ci) {
        J35AMod.releaseSeat(player.serverLevel().getServer(), player);
    }
}
