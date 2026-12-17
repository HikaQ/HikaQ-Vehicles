package com.example.j35a.client;

import com.example.j35a.client.renderer.J35ARenderer;
import com.example.j35a.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class J35AClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FlightEntities.register();
        com.example.j35a.client.model.J35AModel.registerReload();
        com.example.j35a.client.model.AircraftMeshShader.register();
        // Flight input precedes toggles, so a simultaneous P press takes precedence over unpark.
        J35AFlightInput.register();
        J35AKeyBindings.register();
        J35AChaseCamera.register();
        J35APilotLook.register();
        PilotSkins.register();
        J35APreviewHarness.register();
        FlashbackCameraProbe.register();
        com.example.j35a.client.compat.FlashbackGearOverride.register();
        PreviewRecorder.register();
        AircraftEffects.register();
        AircraftSounds.register();
        TrailSmokeParticle.register();
        FlightOverlay.register();
        EntityRendererRegistry.register(ModEntities.J35A, J35ARenderer::new);
        EntityRendererRegistry.register(ModEntities.MISSILE, com.example.j35a.client.renderer.WeaponBayRenderer::new);
    }
}
