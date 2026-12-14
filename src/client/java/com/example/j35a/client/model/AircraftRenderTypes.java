package com.example.j35a.client.model;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;

/** Smooth opaque skin and sorted translucent glazing in explicit entity stages. */
public final class AircraftRenderTypes extends RenderType {
    private static final Map<ResourceLocation, RenderType> OPAQUE = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> INTERIOR = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> GLASS = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> SMOOTH_GLASS = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> VAPOR = new HashMap<>(), EXHAUST = new HashMap<>();
    private AircraftRenderTypes() {
        super("j35a_material_factory", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.TRIANGLES,
                1536, false, false, () -> { }, () -> { });
    }

    public static RenderType opaque(ResourceLocation texture) {
        // A composite state exposes the opaque stage to Iris's batch sorter.
        // A wrapper around another RenderType is classified as translucent and
        // can put the pilot/frame after the glass, where depth testing hides it.
        return OPAQUE.computeIfAbsent(texture, t -> create("j35a_skin", DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.TRIANGLES, 1536, true, false, CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
                        .setTextureState(new TextureStateShard(t, false, false))
                        .setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                        .createCompositeState(true)));
    }

    public static RenderType glass(ResourceLocation texture) {
        // Vanilla sorts translucent QUADS. Each mesh triangle is submitted as
        // a degenerate quad by J35AModel so front/back glazing blends correctly.
        // A real composite state lets Iris classify this as translucent.
        boolean smooth = ShaderGlazing.useNativeNormals();
        return (smooth ? SMOOTH_GLASS : GLASS).computeIfAbsent(texture, t -> create("j35a_canopy", DefaultVertexFormat.NEW_ENTITY,
                smooth ? VertexFormat.Mode.TRIANGLES : VertexFormat.Mode.QUADS, 1536, true, !smooth, CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(new TextureStateShard(t, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                        .createCompositeState(true)));
    }

    /** Thin wheel-bay liners face into the bay; their reverse must not mask the cockpit. */
    public static RenderType interior(ResourceLocation texture) {
        return INTERIOR.computeIfAbsent(texture,t->create("j35a_interior",DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.TRIANGLES,1536,true,false,CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
                        .setTextureState(new TextureStateShard(t,false,false))
                        .setCullState(CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true)));
    }

    // The haze shader compares the source and destination against the copied scene depth.
    static final RenderType HAZE = create("j35a_heat_haze", DefaultVertexFormat.POSITION,
            VertexFormat.Mode.QUADS, 256, false, false, CompositeState.builder()
                    .setShaderState(new ShaderStateShard(FlightEffectShader::haze))
                    .setDepthTestState(NO_DEPTH_TEST).setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    static final RenderType RAIN = create("j35a_canopy_rain", DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.TRIANGLES, 1536, false, false, CompositeState.builder()
                    .setShaderState(new ShaderStateShard(FlightEffectShader::rain))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    public static RenderType flightEffect(ResourceLocation texture, boolean emissive) {
        return (emissive ? EXHAUST : VAPOR).computeIfAbsent(texture, t -> create(
                emissive ? "j35a_exhaust" : "j35a_vapor", DefaultVertexFormat.PARTICLE,
                // SRC_ALPHA + ONE is order independent. Sorting these quads would
                // allocate a centre and a sort key per face on every upload.
                // Regular alpha (clouds, ribbons, glazing) still needs sorting.
                VertexFormat.Mode.QUADS, 1536, false, !emissive, CompositeState.builder()
                        // Own alpha-preserving shader, after the world's composite pass.
                        .setShaderState(new ShaderStateShard(FlightEffectShader::get))
                        .setTextureState(new TextureStateShard(t, true, false))
                        // Lightning uses SRC_ALPHA + ONE; vanilla ADDITIVE ignores
                        // alpha and would turn the soft plume into a solid white strip.
                        .setTransparencyState(emissive ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setWriteMaskState(COLOR_WRITE).createCompositeState(false)));
    }
}
