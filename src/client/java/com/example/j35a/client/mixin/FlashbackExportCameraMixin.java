package com.example.j35a.client.mixin;

import com.example.j35a.client.compat.FlashbackAircraftCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="com.moulberry.flashback.exporting.ExportJob",remap=false)
public abstract class FlashbackExportCameraMixin {
    @Inject(method="setup",at=@At("TAIL"),require=0,remap=false)
    private void j35a$readyForFirstFrame(@Coerce Object server,CallbackInfo ci) {
        FlashbackAircraftCamera.prepareExport(this,server);
    }
    @Inject(method="doExport",at=@At(value="INVOKE",target="Lcom/moulberry/flashback/exporting/ExportJob;updateClientFreeze(Z)V"),require=0,remap=false)
    private void j35a$readyForTrackedFrame(CallbackInfo ci) {
        FlashbackAircraftCamera.prepareTrackedFrame(this);
    }
    @Inject(method="finishFrame",at=@At("HEAD"),require=0,remap=false)
    private void j35a$qaExportFrame(CallbackInfoReturnable<Boolean> ci) {
        com.example.j35a.client.FlashbackCameraProbe.exportFrame();
    }
}
