package com.example.j35a.client.mixin;

import com.example.j35a.client.J35AChaseCamera;
import com.example.j35a.entity.FlightController;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.CockpitDisplay;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow @Final private Quaternionf rotation;
    @Shadow @Final private Vector3f forwards;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;
    @Shadow private float xRot;
    @Shadow private float yRot;
    @Shadow private boolean detached;
    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method = "setup", at = @At("TAIL"))
    private void j35a$camera(BlockGetter level, Entity entity, boolean third, boolean reverse, float partial, CallbackInfo ci) {
        if (!(entity.getVehicle() instanceof J35AEntity plane)) return;
        J35AChaseCamera.updateLook(partial);
        float yaw = (float) Math.toRadians(-J35AChaseCamera.lookYaw);
        float pitch = (float) Math.toRadians(J35AChaseCamera.lookPitch);
        Quaternionf q = plane.getAttitude(partial);
        int mode = J35AChaseCamera.mode;
        if (mode == 0 && third) mode = 1;
        if (mode == 0) {
            setPosition(plane.modelToWorld(J35AEntity.PILOT_EYE, partial));
            var mc = Minecraft.getInstance();
            if (entity == mc.player && !entity.isSpectator() && plane.getFirstPassenger() == entity) {
                pitch = (float)Math.toRadians(CockpitDisplay.viewPitch(J35AChaseCamera.lookPitch, mc.options.fov().get()));
            }
            q.rotateY(yaw).rotateX(pitch);
            detached = false;
        } else if (mode == 1) {
            q.rotateY(yaw).rotateX(pitch);
            setPosition(clip(plane, plane.getModelOrigin(partial).add(FlightController.transform(q, new Vec3(0, J35AChaseCamera.distance * .18, -J35AChaseCamera.distance))), partial));
            q.rotateX((float) Math.toRadians(10));
            detached = true;
        } else {
            q.rotationY((float) Math.toRadians(-J35AChaseCamera.orbitHeading) + yaw).rotateX(pitch + .22f);
            Vec3 target = Boolean.getBoolean("j35a.preview") ? plane.modelToWorld(J35AChaseCamera.previewTarget, partial) : plane.getModelOrigin(partial);
            setPosition(clip(plane, target.add(FlightController.transform(q, new Vec3(0, 0, -J35AChaseCamera.distance))), partial));
            detached = true;
        }
        // Minecraft's 1.21 camera looks along local -Z. The airframe points
        // along +Z. Keep the view quaternion and its culling vectors aligned.
        rotation.set(q).rotateY((float) Math.PI);
        forwards.set(0, 0, 1).rotate(q); up.set(0, 1, 0).rotate(q); left.set(1, 0, 0).rotate(q);
        xRot = FlightController.pitch(q); yRot = FlightController.yaw(q);
    }
    private static Vec3 clip(J35AEntity plane, Vec3 desired, float partial) {
        Vec3 origin = plane.getModelOrigin(partial);
        var hit = plane.level().clip(new ClipContext(origin, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, plane));
        return hit.getType() == HitResult.Type.MISS ? desired : hit.getLocation().add(origin.subtract(desired).normalize().scale(.25));
    }
}
