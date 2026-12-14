package com.example.j35a.item;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.gameevent.GameEvent;

/** SpawnEggItem requires a Mob; this summon item supports a plain Entity. */
public final class J35ASpawnEggItem extends Item {
    public J35ASpawnEggItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }

        BlockPos clickedPos = context.getClickedPos();
        BlockPos spawnPos = level.getBlockState(clickedPos).getCollisionShape(level, clickedPos).isEmpty()
                ? clickedPos : clickedPos.relative(context.getClickedFace());
        Player player = context.getPlayer();
        if (player != null && !player.mayUseItemAt(spawnPos, context.getClickedFace(), context.getItemInHand())) {
            return InteractionResult.FAIL;
        }

        J35AEntity entity = ModEntities.J35A.spawn(level, context.getItemInHand(), player,
                spawnPos, MobSpawnType.SPAWN_EGG, true,
                !clickedPos.equals(spawnPos) && context.getClickedFace() == Direction.UP);
        if (entity == null) {
            return InteractionResult.FAIL;
        }
        if (player == null || !player.getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        level.gameEvent(player, GameEvent.ENTITY_PLACE, spawnPos);
        return InteractionResult.CONSUME;
    }
}
