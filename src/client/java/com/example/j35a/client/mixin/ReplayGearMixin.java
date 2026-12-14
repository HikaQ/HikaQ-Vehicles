package com.example.j35a.client.mixin;

import com.example.j35a.client.compat.FlashbackGearOverride;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.AircraftMechanics;
import static com.example.j35a.visual.RecordedVisualTrack.*;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=J35AEntity.class,remap=false)
public abstract class ReplayGearMixin {
    @Inject(method="gearProgress",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedGearVisual(float partial,CallbackInfoReturnable<Float> ci) {
        ci.setReturnValue(FlashbackGearOverride.progress((J35AEntity)(Object)this,ci.getReturnValue()));
    }
    @Inject(method="canopyProgress",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedCanopy(float partial,CallbackInfoReturnable<Float> ci) {
        ci.setReturnValue(FlashbackGearOverride.animation((J35AEntity)(Object)this,0,ci.getReturnValue()));
    }
    @Inject(method="elevatorSurface",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedElevator(float partial,CallbackInfoReturnable<Float> ci) {
        ci.setReturnValue(FlashbackGearOverride.animation((J35AEntity)(Object)this,1,ci.getReturnValue()));
    }
    @Inject(method="aileronSurface",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedAileron(float partial,CallbackInfoReturnable<Float> ci) {
        ci.setReturnValue(FlashbackGearOverride.animation((J35AEntity)(Object)this,2,ci.getReturnValue()));
    }
    @Inject(method="rudderSurface",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedRudder(float partial,CallbackInfoReturnable<Float> ci) {
        ci.setReturnValue(FlashbackGearOverride.animation((J35AEntity)(Object)this,3,ci.getReturnValue()));
    }
    @Inject(method="getAttitude",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedAttitude(float partial,CallbackInfoReturnable<Quaternionf> ci) {
        ci.setReturnValue(FlashbackGearOverride.attitude((J35AEntity)(Object)this,ci.getReturnValue()));
    }
    @Inject(method="cockpitAxes",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedCockpit(float partial,CallbackInfoReturnable<Vector3f> ci) {
        ci.setReturnValue(FlashbackGearOverride.vector((J35AEntity)(Object)this,COCKPIT,ci.getReturnValue()));
    }
    @Inject(method="flightReadout",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedReadout(float partial,CallbackInfoReturnable<Vector3f> ci) {
        ci.setReturnValue(FlashbackGearOverride.vector((J35AEntity)(Object)this,READOUT,ci.getReturnValue()));
    }
    @Inject(method="pilotLook",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedLook(float partial,CallbackInfoReturnable<Vector3f> ci) {
        ci.setReturnValue(FlashbackGearOverride.vector((J35AEntity)(Object)this,LOOK,ci.getReturnValue()));
    }
    @Inject(method="cockpitPower",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedPower(float partial,CallbackInfoReturnable<Float> ci) {
        ci.setReturnValue(FlashbackGearOverride.power((J35AEntity)(Object)this,ci.getReturnValue()));
    }
    @Inject(method="mechanicalPose",at=@At("RETURN"),cancellable=true,remap=false)
    private void j35a$recordedMechanics(float partial,CallbackInfoReturnable<AircraftMechanics.Pose> ci) {
        ci.setReturnValue(FlashbackGearOverride.mechanics((J35AEntity)(Object)this,ci.getReturnValue()));
    }
}
