package com.example.j35a.client.mixin;

import com.example.j35a.client.compat.FlashbackAircraftCamera;
import com.example.j35a.entity.J35AEntity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A backwards seek may restore the actor before the renderer builds its new section.
 * Sodium also uses the section visibility graph in the earlier entity test. Keep both
 * checks intact for other actors, live play and views away from the tracked aircraft. */
@Mixin(LevelRenderer.class)
public abstract class FlashbackVisibilityMixin {
    @ModifyExpressionValue(method="renderLevel", at={
            @At(value="INVOKE", target="Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"),
            @At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z")
    }, require=0)
    private boolean j35a$keepTrackedAircraft(boolean visible, @Local(ordinal=0) Entity entity) {
        if (visible || !(entity instanceof J35AEntity plane) || !FlashbackAircraftCamera.nearbyExportTarget(plane)) {
            return visible;
        }
        if (Boolean.getBoolean("j35a.flashbackQa")) {
            System.out.println("J35A_EXPORT_WAITING_FOR_TERRAIN " + plane.blockPosition());
        }
        return true;
    }
}
