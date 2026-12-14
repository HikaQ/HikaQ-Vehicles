package com.example.j35a.client.model;

import com.example.j35a.J35AMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.renderer.ShaderInstance;

/** Vanilla entity lighting with the previously CPU-applied pose moved to the GPU. */
public final class AircraftMeshShader {
    private static ShaderInstance shader;
    private AircraftMeshShader() { }
    public static void register() {
        CoreShaderRegistrationCallback.EVENT.register(context -> context.register(J35AMod.id("aircraft_mesh"),
                DefaultVertexFormat.NEW_ENTITY, loaded -> shader = loaded));
    }
    public static ShaderInstance get() { return shader; }
}
