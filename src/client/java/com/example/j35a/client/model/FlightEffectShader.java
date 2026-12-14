package com.example.j35a.client.model;

import com.example.j35a.J35AMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.renderer.ShaderInstance;

/** Dedicated soft-alpha shader; drawn after world compositing with depth preserved. */
public final class FlightEffectShader {
    private static ShaderInstance vanilla, rain, haze;
    private static volatile float worldDepthScale = 1;
    private FlightEffectShader() { }
    public static void register() {
        CoreShaderRegistrationCallback.EVENT.register(context -> {
            context.register(J35AMod.id("flight_effect"), DefaultVertexFormat.PARTICLE, shader -> vanilla = shader);
            context.register(J35AMod.id("canopy_rain"), DefaultVertexFormat.POSITION_TEX, shader -> rain = shader);
            context.register(J35AMod.id("heat_haze"), DefaultVertexFormat.POSITION, shader -> haze = shader);
        });
    }
    static ShaderInstance rain() { return rain; }
    static ShaderInstance haze() { return haze; }
    public static ShaderInstance get() {
        return vanilla;
    }
    /** Read an existing pack's viewport transform without changing its source. */
    public static void inspectWorldShader(String source) {
        worldDepthScale = com.example.j35a.compat.ShaderDepthViewport.scale(source);
        if (Boolean.getBoolean("j35a.preview")) System.out.println("J35A flight effects depth scale: " + worldDepthScale);
    }
    public static float worldDepthScale() {
        return ShaderGlazing.isShaderPackActive() ? worldDepthScale : 1;
    }
}
