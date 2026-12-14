package com.example.j35a.client.mixin;

import com.example.j35a.entity.J35AEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method="renderLevel",at=@At("HEAD"))
    private void j35a$prepareReplayVisuals(CallbackInfo ci) {
        com.example.j35a.client.PilotSkins.beginFrame();
        com.example.j35a.client.compat.FlashbackGearOverride.prepareFrame();
    }
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V", shift = At.Shift.AFTER))
    private void j35a$flightEffects(CallbackInfo ci) {
        com.example.j35a.client.renderer.FlightEffectRenderer.renderAfterWorld();
    }
    @Inject(method = "render", at = @At("TAIL"))
    private void j35a$previewCapture(CallbackInfo ci) {
        com.example.j35a.client.PreviewFrameProbe.frame();
        com.example.j35a.client.PreviewRecorder.capture();
        com.example.j35a.client.FlashbackCameraProbe.frame();
    }
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void j35a$noFloatingHands(CallbackInfo ci) {
        var p = Minecraft.getInstance().player;
        if (p != null && p.getVehicle() instanceof J35AEntity) ci.cancel();
    }
}
