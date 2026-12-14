package com.example.j35a.client.mixin;

import com.example.j35a.client.J35AChaseCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shader passes can submit held items directly, bypassing GameRenderer.renderItemInHand. */
@Mixin(ItemInHandRenderer.class)
public abstract class CockpitHandMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void j35a$seatedArmsOnly(CallbackInfo ci) {
        if (J35AChaseCamera.inPilotView(Minecraft.getInstance())) ci.cancel();
    }
}
