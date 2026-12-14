package com.example.j35a.client.mixin;

import com.example.j35a.client.compat.FlashbackAircraftCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.moulberry.flashback.keyframe.change.KeyframeChangeTrackEntity",remap=false)
public abstract class FlashbackTrackChangeMixin {
    @Inject(method="apply",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void j35a$airframeCamera(@Coerce Object handler, CallbackInfo ci) {
        if (FlashbackAircraftCamera.apply(this,handler)) ci.cancel();
    }
}
