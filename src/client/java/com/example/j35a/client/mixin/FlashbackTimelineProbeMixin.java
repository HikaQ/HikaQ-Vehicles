package com.example.j35a.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.moulberry.flashback.editor.ui.windows.TimelineWindow",remap=false)
public abstract class FlashbackTimelineProbeMixin {
    @Inject(method="renderInner",at=@At("HEAD"),require=0,remap=false)
    private static void j35a$qaEditor(CallbackInfo ci) {
        com.example.j35a.client.FlashbackCameraProbe.editorUi();
    }
}
