package com.example.j35a.registry;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.world.level.GameRules;

/** Vanilla command permissions, world storage and tab completion. */
public final class MissileRules {
    public static final GameRules.Key<GameRules.BooleanValue> ENABLED =
            GameRuleRegistry.register("j35aMissiles", GameRules.Category.MISC, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanValue> TERRAIN =
            GameRuleRegistry.register("j35aMissileTerrainDamage", GameRules.Category.MISC, GameRuleFactory.createBooleanRule(false));
    private MissileRules() {}
    public static void initialize() {}
}
