package com.example.j35a.client;

import com.example.j35a.registry.ModParticles;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;

/** Soft original smoke sprite: expands and fades in world space behind the wingtip. */
public final class TrailSmokeParticle extends TextureSheetParticle {
    private TrailSmokeParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites, float r, float g, float b) {
        super(level, x, y, z, 0, 0, 0);
        xd = .003; yd = .006; zd = 0; hasPhysics = false;
        lifetime = 90; gravity = 0; friction = .995f;
        quadSize = .65f; alpha = .75f; setColor(r, g, b); pickSprite(sprites);
        roll = oRoll = random.nextFloat() * (float) Math.PI * 2;
    }
    @Override public void tick() { super.tick(); alpha = .75f * (1 - (float) age / lifetime); }
    @Override public float getQuadSize(float partial) { return quadSize + (age + partial) * .018f; }
    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
    public static void register() {
        ParticleFactoryRegistry.getInstance().register(ModParticles.RED_SMOKE, sprites -> (type, level, x, y, z, dx, dy, dz) -> new TrailSmokeParticle(level,x,y,z,sprites,.85f,.18f,.16f));
        ParticleFactoryRegistry.getInstance().register(ModParticles.YELLOW_SMOKE, sprites -> (type, level, x, y, z, dx, dy, dz) -> new TrailSmokeParticle(level,x,y,z,sprites,.96f,.78f,.20f));
        ParticleFactoryRegistry.getInstance().register(ModParticles.BLUE_SMOKE, sprites -> (type, level, x, y, z, dx, dy, dz) -> new TrailSmokeParticle(level,x,y,z,sprites,.22f,.44f,.92f));
    }
}
