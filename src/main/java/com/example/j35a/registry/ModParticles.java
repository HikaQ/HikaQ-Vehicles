package com.example.j35a.registry;

import com.example.j35a.J35AMod;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.SimpleParticleType;

public final class ModParticles {
    public static final SimpleParticleType RED_SMOKE = register("red_smoke");
    public static final SimpleParticleType YELLOW_SMOKE = register("yellow_smoke");
    public static final SimpleParticleType BLUE_SMOKE = register("blue_smoke");
    private static SimpleParticleType register(String name) {
        return Registry.register(BuiltInRegistries.PARTICLE_TYPE, J35AMod.id(name), FabricParticleTypes.simple(true));
    }
    public static void initialize() { }
}
