package com.example.j35a.client.mixin;

import com.example.j35a.client.J35AChaseCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The combiner already draws a reference mark. Keep the debug axes and normal UI. */
@Mixin(Gui.class)
public abstract class CockpitGuiMixin {
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void j35a$oneReferenceMark(CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if (J35AChaseCamera.inPilotView(mc) && !mc.getDebugOverlay().showDebugScreen()) ci.cancel();
    }
}
