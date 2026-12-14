package com.example.j35a.client.mixin;

import com.example.j35a.compat.SmoothEntityShader;
import com.example.j35a.client.model.ShaderGlazing;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.Unique;

/** Preserve smooth custom-entity normals in packs declaring a flat normal varying. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.programs.ProgramSource", remap = false)
public abstract class IrisProgramSourceMixin {
    @Shadow @Final private String name;
    @Unique private static final Set<String> j35a$adapted = ConcurrentHashMap.newKeySet();

    @Inject(method = "getVertexSource", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private void j35a$vertex(CallbackInfoReturnable<Optional<String>> cir) {
        ShaderGlazing.inspectVertexIds(name,cir.getReturnValue().orElse(""));
        if (name.equals("gbuffers_entities"))
            com.example.j35a.client.model.FlightEffectShader.inspectWorldShader(cir.getReturnValue().orElse(null));
        j35a$normal(cir, false);
    }

    @Inject(method = "getFragmentSource", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private void j35a$fragment(CallbackInfoReturnable<Optional<String>> cir) { j35a$normal(cir, true); }

    @Unique private void j35a$normal(CallbackInfoReturnable<Optional<String>> cir, boolean fragment) {
        if (fragment && name.equals("gbuffers_entities")) {
            ShaderGlazing.nativeNormalsRequired = !Boolean.getBoolean("j35a.disableSmoothShaderCompat")
                    && SmoothEntityShader.requiresNativeGlazing(cir.getReturnValue().orElse(null));
        }
        if (Boolean.getBoolean("j35a.disableSmoothShaderCompat")) return;
        cir.getReturnValue().ifPresent(source -> {
            String patched = SmoothEntityShader.patch(name, source, fragment);
            if (!patched.equals(source)) {
                cir.setReturnValue(Optional.of(patched));
                if (j35a$adapted.add(name + fragment)) System.out.println("J35A smooth entity normals: " + name + (fragment ? " fragment" : " vertex"));
            }
        });
    }
}
