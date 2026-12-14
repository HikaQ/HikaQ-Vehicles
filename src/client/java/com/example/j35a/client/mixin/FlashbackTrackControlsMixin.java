package com.example.j35a.client.mixin;

import com.example.j35a.client.compat.FlashbackAircraftCamera;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.moulberry.flashback.keyframe.impl.TrackEntityKeyframe",remap=false)
public abstract class FlashbackTrackControlsMixin {
    @Inject(method="renderEditKeyframe",at=@At("TAIL"),require=0,remap=false)
    private void j35a$mountPresets(Consumer<Consumer<Object>> update, CallbackInfo ci) {
        FlashbackAircraftCamera.controls(this,update);
    }
}
