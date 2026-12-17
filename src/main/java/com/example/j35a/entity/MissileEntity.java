package com.example.j35a.entity;

import com.example.j35a.registry.MissileRules;
import com.example.j35a.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.UUID;

/** An ephemeral, straight-line Minecraft projectile. Its position is the nose of the mesh. */
public final class MissileEntity extends Projectile {
    private static final EntityDataAccessor<Quaternionf> ROTATION =
            SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.QUATERNION);
    private static final EntityDataAccessor<Integer> SLOT =
            SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.INT);
    private boolean terrain;
    private UUID carrier;
    private Vec3 pendingPosition;
    private int remaining;

    public MissileEntity(EntityType<? extends MissileEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ROTATION, new Quaternionf());
        builder.define(SLOT, -1);
    }

    public Quaternionf attitude() { return new Quaternionf(entityData.get(ROTATION)); }
    public static int rotationDataId() { return ROTATION.id(); }

    // Tracking and frustum tests need to include the body behind the small hitbox at the tip.
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(4.5);
    }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 192 * 192; }

    private static Vec3 releasePoint(int slot) {
        return new Vec3(WeaponBay.slot(slot), WeaponBay.height(WeaponBay.DROP_TICKS), WeaponBay.CENTER_Z + WeaponBay.NOSE);
    }

    static boolean launch(ServerLevel world, J35AEntity jet, ServerPlayer player, int slot, boolean terrain) {
        MissileEntity shot = ModEntities.MISSILE.create(world);
        if (shot == null) return false;
        Vec3 tip = jet.modelToWorld(releasePoint(slot), 1);
        Quaternionf q = jet.getAttitude(1);
        shot.entityData.set(ROTATION, q);
        shot.entityData.set(SLOT, slot);
        shot.setPos(tip);
        shot.setOwner(player);
        shot.carrier = jet.getUUID();
        shot.terrain = terrain;
        shot.setDeltaMovement(FlightController.transform(q, new Vec3(0, 0, 5.25)));
        // On success the carrier decrements its synchronized store count.
        // The client hears ignition from that transition, including in replays.
        return world.addFreshEntity(shot);
    }

    @Override protected boolean canHitEntity(Entity other) {
        return other != getOwner() && !other.getUUID().equals(carrier)
                && !(other instanceof MissileEntity) && super.canHitEntity(other);
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        // Move during the client tick so the renderer retains the preceding position.
        Vec3 next = new Vec3(x,y,z);
        if (level().isClientSide && steps > 0 && !level().tickRateManager().isFrozen()
                && next.distanceToSqr(position()) < 32*32) {
            pendingPosition = next;
            remaining = Math.min(steps, tickCount < 4 ? 3 : 2);
        } else {
            pendingPosition = null;
            setPos(next);
            setOldPosAndRot();
        }
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) {
            // The spawn packet precedes the first movement sample. The camera follows an
            // interpolated aircraft, which can be several blocks behind the server.
            int slot = entityData.get(SLOT);
            if (tickCount<=2 && slot>=0 && slot<WeaponBay.CAPACITY && pendingPosition==null
                    && getOwner() instanceof net.minecraft.world.entity.player.Player pilot
                    && pilot.getVehicle() instanceof J35AEntity jet) {
                Vec3 mount = releasePoint(slot);
                Vec3 anchor = jet.modelToWorld(mount, 1);
                if (position().distanceToSqr(anchor)<12*12) {
                    if (tickCount==1) {
                        setPos(jet.modelToWorld(mount, 0));
                        setOldPosAndRot();
                    }
                    setPos(anchor);
                    return;
                }
            }
            if (pendingPosition == null) return;
            Vec3 old = position();
            setPos(old.lerp(pendingPosition, 1.0/remaining));
            if (--remaining==0) pendingPosition = null;
            // AircraftEffects samples the interpolated path. Vanilla cloud
            // sprites would obscure the bay and survive camera seeks.
            return;
        }
        if (!(level() instanceof ServerLevel world) ||
                world.getServer().getClass().getName().equals("com.moulberry.flashback.playback.ReplayServer")) return;
        Vec3 next = position().add(getDeltaMovement());
        if (tickCount > 100 || !world.getGameRules().getBoolean(MissileRules.ENABLED)
                || !world.hasChunkAt(BlockPos.containing(next)) || !world.getWorldBorder().isWithinBounds(BlockPos.containing(next))
                || next.y < world.getMinBuildHeight()-8) {
            discard();
            return;
        }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() == HitResult.Type.MISS) {
            setPos(next);
            return;
        }
        Vec3 impact = hit.getLocation();
        boolean damage = WeaponBay.mayBreakBlocks(terrain, world.getGameRules().getBoolean(MissileRules.TERRAIN));
        world.explode(this, impact.x, impact.y, impact.z, 3.25f, false,
                damage ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        discard();
    }
}
