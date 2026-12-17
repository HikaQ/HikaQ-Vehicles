package com.example.j35a.registry;

import com.example.j35a.J35AMod;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.MissileEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final EntityType<J35AEntity> J35A = Registry.register(
            BuiltInRegistries.ENTITY_TYPE, J35AMod.id("j35a"),
            // Fabric's builder preserves saving/summoning without looking up a vanilla data fixer.
            FabricEntityTypeBuilder.<J35AEntity>create(MobCategory.MISC, J35AEntity::new)
                    .dimensions(EntityDimensions.scalable(3.2F, 2.8F))
                    .trackRangeChunks(10)
                    .trackedUpdateRate(1)
                    .build());

    public static final EntityType<MissileEntity> MISSILE = Registry.register(
            BuiltInRegistries.ENTITY_TYPE, J35AMod.id("pl15"),
            FabricEntityTypeBuilder.<MissileEntity>create(MobCategory.MISC, MissileEntity::new)
                    .dimensions(EntityDimensions.fixed(.20f, .20f))
                    .disableSaving().disableSummon().trackRangeChunks(10).trackedUpdateRate(1).build());

    private ModEntities() {
    }

    public static void initialize() {
        // Calling this method initializes the registry entries above.
    }
}
