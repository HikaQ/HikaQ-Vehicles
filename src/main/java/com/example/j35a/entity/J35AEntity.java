package com.example.j35a.entity;

import com.example.j35a.visual.CabinSequence;
import com.example.j35a.registry.MissileRules;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.example.j35a.visual.AircraftMechanics;
import java.util.UUID;

/** Server owns position, attitude and controls. Clients interpolate the same quaternion for model and camera. */
public final class J35AEntity extends Entity {
    public static final double GROUND_CLEARANCE = 2.19;
    public static final Vec3 PILOT_EYE = new Vec3(0, 1.01, 4.50);
    private static final EntityDataAccessor<Integer> THROTTLE = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SMOKE = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> AFTERBURNER = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> GEAR = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> CANOPY = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> BAY = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> PARKED = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Quaternionf> ATTITUDE = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.QUATERNION);
    private static final EntityDataAccessor<Float> ELEVATOR = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AILERON = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RUDDER = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.FLOAT);
    // Reserved integer slots. Removing or retyping them shifts every subsequent
    // metadata index in existing Flashback recordings.
    private static final EntityDataAccessor<Integer> RESERVED_MODE = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> RESERVED_DISTANCE = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> MECHANIC_PHASES = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> MECHANIC_CONTROLS = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Byte> MECHANIC_VERSION = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> MECHANIC_GEAR = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Vector3f> COCKPIT_AXES = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> COCKPIT_POWER = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Vector3f> FLIGHT_READOUT = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> PILOT_PRESENT = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> COCKPIT_VERSION = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Vector3f> PILOT_LOOK = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<CompoundTag> PILOT_APPEARANCE=SynchedEntityData.defineId(J35AEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Byte> LIGHT_MODE=SynchedEntityData.defineId(J35AEntity.class,EntityDataSerializers.BYTE);
    // Keep these at the end: old replays address every earlier field by index.
    private static final EntityDataAccessor<Float> ANIMATION_CANOPY=SynchedEntityData.defineId(J35AEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Vector3f> ANIMATION_SURFACES=SynchedEntityData.defineId(J35AEntity.class,EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Byte> ANIMATION_VERSION=SynchedEntityData.defineId(J35AEntity.class,EntityDataSerializers.BYTE);
    // Append only. Old Flashback data must keep its original field IDs.
    private static final EntityDataAccessor<Integer> CABIN_PHASE=SynchedEntityData.defineId(J35AEntity.class,EntityDataSerializers.INT);
    // Append only. Flashback recordings keep the earlier metadata indices.
    private static final EntityDataAccessor<Integer> DOOR_STEP = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STORES = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DROP_STEP = SynchedEntityData.defineId(J35AEntity.class, EntityDataSerializers.INT);
    private int doorReceivedTick, dropReceivedTick, launchCooldown, reloadTime;
    private UUID queuedPilot;
    private boolean allowTerrain;
    private UUID exitingPilot;
    private float previousRecordedCanopy,receivedCanopy;
    private final Vector3f previousRecordedSurfaces=new Vector3f(),receivedSurfaces=new Vector3f();
    private int canopyReceivedTick,surfacesReceivedTick;
    private com.example.j35a.visual.PilotAppearance pilotAppearance=com.example.j35a.visual.PilotAppearance.EMPTY;
    private UUID skinSender, seatedPilot;
    private boolean resetLookOnSync;
    private long skinInputTime;
    private final Vector3f oldPilotLook=new Vector3f(),receivedPilotLook=new Vector3f();
    private Vector3f requestedPilotLook=new Vector3f();
    private UUID lookPilotId;
    private long lookInputTime;
    private int lookReceivedTick;
    private final Vector3f oldCockpitAxes=new Vector3f(),receivedCockpitAxes=new Vector3f();
    private final Vector3f oldReadout=new Vector3f(0,-1,0),receivedReadout=new Vector3f(0,-1,0);
    private float oldCockpitPower,receivedCockpitPower;
    private int cockpitReceivedTick,powerReceivedTick,readoutReceivedTick;
    private final AircraftMechanics.State mechanics = new AircraftMechanics.State();
    private final Vector3f oldMechanicPhases=new Vector3f(),oldMechanicControls=new Vector3f(0,0,.72f);
    private final Vector3f receivedPhases=new Vector3f(),receivedControls=new Vector3f(0,0,.72f);
    private int phaseReceivedTick,controlsReceivedTick,gearReceivedTick;
    private float oldRecordedGear=1,receivedGear=1;
    private FlightController.Input input = FlightController.Input.NONE;
    private UUID pilotId;
    private long inputTime;
    private Vec3 rates = Vec3.ZERO;
    private Quaternionf attitude = new Quaternionf(), oldAttitude = new Quaternionf();
    private boolean attitudeInitialized;
    private final FlightPositionInterpolator positionInterpolator = new FlightPositionInterpolator();
    private float gear = 1, oldGear = 1, canopy, oldCanopy;
    // Control surfaces follow the stick through a short servo slew instead of
    // snapping to the raw input. The synced input stays exact for the flight model.
    private float elevatorSurface, oldElevatorSurface, aileronSurface, oldAileronSurface,
            rudderSurface, oldRudderSurface;
    private static final float CONTROL_SLEW = .16f;

    public J35AEntity(EntityType<? extends J35AEntity> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(THROTTLE, 0); builder.define(SMOKE, 0);
        builder.define(AFTERBURNER, false); builder.define(GEAR, true);
        builder.define(CANOPY, false); builder.define(BAY, false); builder.define(PARKED, true);
        builder.define(ATTITUDE, new Quaternionf());
        builder.define(ELEVATOR, 0f); builder.define(AILERON, 0f); builder.define(RUDDER, 0f);
        builder.define(RESERVED_MODE, 0); builder.define(RESERVED_DISTANCE, 0);
        builder.define(MECHANIC_PHASES,new Vector3f());builder.define(MECHANIC_CONTROLS,new Vector3f(0,0,.72f));
        builder.define(MECHANIC_VERSION,(byte)0);
        builder.define(MECHANIC_GEAR,1f);
        builder.define(COCKPIT_AXES,new Vector3f());builder.define(COCKPIT_POWER,0f);
        builder.define(FLIGHT_READOUT,new Vector3f(0,-1,0));builder.define(PILOT_PRESENT,false);builder.define(COCKPIT_VERSION,(byte)0);
        builder.define(PILOT_LOOK,new Vector3f());
        builder.define(PILOT_APPEARANCE,new CompoundTag());
        builder.define(LIGHT_MODE,(byte)com.example.j35a.visual.AircraftLights.AUTO);
        builder.define(ANIMATION_CANOPY,0f);builder.define(ANIMATION_SURFACES,new Vector3f());builder.define(ANIMATION_VERSION,(byte)0);
        builder.define(CABIN_PHASE,CabinSequence.READY);
        builder.define(DOOR_STEP, 0);
        builder.define(STORES, WeaponBay.CAPACITY);
        builder.define(DROP_STEP, 0);
    }

    public void acceptPilotLook(Player pilot,float yaw,float pitch) {
        if(level().isClientSide||isReplayServer()||pilot.getVehicle()!=this||getFirstPassenger()!=pilot)return;
        requestedPilotLook=com.example.j35a.visual.PlayerPilotPose.limitLook(yaw,pitch);
        lookPilotId=pilot.getUUID();lookInputTime=level().getGameTime();
    }

    public com.example.j35a.visual.PilotAppearance pilotAppearance(){return pilotAppearance;}
    private void publishPilotAppearance(com.example.j35a.visual.PilotAppearance next) {
        if(next==pilotAppearance)return;
        pilotAppearance=next;entityData.set(PILOT_APPEARANCE,next.tag());
    }
    public void acceptPilotSkin(Player pilot,boolean slim,byte[] pixels) {
        if(level().isClientSide||isReplayServer()||pilot.getVehicle()!=this||getFirstPassenger()!=pilot)return;
        long now=level().getGameTime();
        if(pilot.getUUID().equals(skinSender)&&now>=skinInputTime&&now-skinInputTime<10)return;
        skinSender=pilot.getUUID();skinInputTime=now;
        var identity=com.example.j35a.visual.PilotAppearance.forPlayer(pilot,pilotAppearance);
        publishPilotAppearance(identity.withSkin(slim,pixels));
    }

    public void acceptFlightInput(Player pilot, FlightController.Input next, boolean unpark) {
        if (level().isClientSide || pilot.getVehicle() != this || getFirstPassenger() != pilot) return;
        input = next; pilotId = pilot.getUUID(); inputTime = level().getGameTime();
        if (unpark) setParked(false);
    }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && !isReplayServer()) tickWeapons();
        Vec3 beforePosition=position(),beforeVelocity=getDeltaMovement();float beforeYaw=getYRot();
        if(!level().isClientSide) {
            oldMechanicPhases.set(entityData.get(MECHANIC_PHASES));oldMechanicControls.set(entityData.get(MECHANIC_CONTROLS));
            oldCockpitAxes.set(entityData.get(COCKPIT_AXES));oldCockpitPower=entityData.get(COCKPIT_POWER);
            oldReadout.set(entityData.get(FLIGHT_READOUT));
            oldPilotLook.set(entityData.get(PILOT_LOOK));
        }
        try {
        oldAttitude.set(attitude);
        oldGear = gear; oldCanopy = canopy;
        gear = Mth.approach(gear, isGearDown() ? 1 : 0, .035f);
        canopy = Mth.approach(canopy, isCanopyOpen() ? 1 : 0, .025f);
        oldElevatorSurface = elevatorSurface; oldAileronSurface = aileronSurface; oldRudderSurface = rudderSurface;
        float elevatorTarget = isParked() ? 0 : elevator();
        float aileronTarget = isParked() ? 0 : aileron();
        float rudderTarget = isParked() ? 0 : rudder();
        elevatorSurface = Mth.approach(elevatorSurface, elevatorTarget, CONTROL_SLEW);
        aileronSurface = Mth.approach(aileronSurface, aileronTarget, CONTROL_SLEW);
        rudderSurface = Mth.approach(rudderSurface, rudderTarget, CONTROL_SLEW);
        if (level().isClientSide) {
            setPos(positionInterpolator.tick(position()));
            attitude.slerp(FlightController.safeAttitude(entityData.get(ATTITUDE)), .55f).normalize();
            setRot(FlightController.yaw(attitude), FlightController.pitch(attitude));
            return;
        }
        if (!attitudeInitialized) {
            attitude.rotationY((float) Math.toRadians(-getYRot())).rotateX((float) Math.toRadians(getXRot()));
            attitudeInitialized = true;
        }
        if (isParked()) {
            setDeltaMovement(Vec3.ZERO); rates = Vec3.ZERO; setAfterburner(false);
            publishAttitude(); return;
        }
        if (!currentInput()) input = FlightController.Input.NONE;
        boolean ground = onGround();
        FlightController.Result next = FlightController.step(new FlightController.State(getDeltaMovement(), attitude, rates, getThrottle()), input, ground);
        attitude.set(next.attitude()); rates = next.rates(); setThrottle(next.throttle()); setAfterburner(next.afterburner());
        entityData.set(ELEVATOR, (float) input.pitch()); entityData.set(AILERON, (float) input.roll()); entityData.set(RUDDER, (float) input.yaw());
        Vec3 v = next.velocity();
        if (ground) v = new Vec3(v.x, FlightController.canTakeOff(next, isGearDown()) ? .19 : -.04, v.z);
        noPhysics = false; setNoGravity(true);
        setDeltaMovement(v); move(MoverType.SELF, v);
        if (verticalCollision && v.y < 0) {
            boolean safeLanding = isGearDown() && v.y > -.30 && v.horizontalDistance() < 1.7
                    && FlightController.transform(attitude, new Vec3(0, 1, 0)).y > .75;
            if (!ground) attitude.rotationY((float) Math.toRadians(-FlightController.yaw(attitude)));
            rates = Vec3.ZERO;
            setDeltaMovement(new Vec3(v.x, 0, v.z).scale(ground ? 1 : safeLanding ? .95 : 0));
            if (!ground && !safeLanding) stopForContact(isGearDown()
                    ? "接地过重，已停机。松开 W 后重新按下，即可重新启动。"
                    : "未放起落架接地，已停机。先按 G 放下起落架，再松开并重新按 W。");
        }
        if (horizontalCollision && v.horizontalDistance() > .08) stopForContact("机体碰到障碍物，已停机。");
        if (getY() < level().getMinBuildHeight() - 24) stopForContact("已到达世界下界，请用 /tp 调整位置。");
        fallDistance = 0; hasImpulse = true;
        publishAttitude();
        } finally {
            if(!level().isClientSide&&!isReplayServer()) {
                updateMechanics(beforePosition,beforeVelocity,beforeYaw);updateCockpit();
                entityData.set(ANIMATION_CANOPY,canopy);
                entityData.set(ANIMATION_SURFACES,new Vector3f(elevatorSurface,aileronSurface,rudderSurface));
                entityData.set(ANIMATION_VERSION,(byte)1);
            }
        }
    }

    private void updateMechanics(Vec3 before,Vec3 velocity,float heading) {
        Vec3 moved=position().subtract(before);
        double midYaw=Math.toRadians(heading+Mth.wrapDegrees(getYRot()-heading)*.5f);
        double travel=-moved.x*Math.sin(midYaw)+moved.z*Math.cos(midYaw);
        boolean contact=onGround() || (Math.abs(getDeltaMovement().y)<.05 && !level().noCollision(this,getBoundingBox().move(0,-.08,0)));
        mechanics.step(new AircraftMechanics.Input(travel,Mth.wrapDegrees(getYRot()-heading),moved.horizontalDistance(),
                Math.max(0,-velocity.y),contact,isGearDown()&&gear>.98f,input.yaw(),getThrottle(),isAfterburner()));
        entityData.set(MECHANIC_PHASES,mechanics.phases());entityData.set(MECHANIC_CONTROLS,mechanics.controls());
        entityData.set(MECHANIC_GEAR,gear);entityData.set(MECHANIC_VERSION,(byte)2);
    }

    public int cabinPhase() { return entityData.get(CABIN_PHASE); }
    private boolean canClimb() {
        return isParked() && isGearDown() && isCanopyOpen() && canopy>.995f
                && getDeltaMovement().lengthSqr()<.0004
                && (onGround() || !level().noCollision(this,getBoundingBox().move(0,-.12,0)));
    }
    public boolean beginExit(Player passenger) {
        if(level().isClientSide || isReplayServer() || getFirstPassenger()!=passenger ||
                !passenger.isAlive() || cabinPhase()!=CabinSequence.READY || !canClimb()) return false;
        exitingPilot=passenger.getUUID();
        entityData.set(CABIN_PHASE,CabinSequence.LEAVE);
        return true;
    }
    private void updateCabin() {
        int phase=cabinPhase();
        boolean occupied=getFirstPassenger() instanceof Player;
        UUID occupant=occupied?getFirstPassenger().getUUID():null;
        // One server tick can contain both the old pilot leaving and the next one boarding.
        boolean swapped=occupied && seatedPilot!=null && !seatedPilot.equals(occupant);
        boolean was=entityData.get(PILOT_PRESENT) && !swapped;
        if(swapped) {phase=CabinSequence.OFF;exitingPilot=null;}
        // Skip collision queries throughout normal flight.
        boolean climb=occupied && (!was || (phase>=CabinSequence.ENTER && phase<CabinSequence.START)
                || CabinSequence.leaving(phase)) && canClimb();
        if(CabinSequence.leaving(phase)) {
            if(!climb || !getFirstPassenger().getUUID().equals(exitingPilot)) {
                climb=false;
            } else if(phase==CabinSequence.LEAVE+CabinSequence.TRAVEL-1) {
                getFirstPassenger().stopRiding();
                occupied=false;
            }
            if(!climb || !occupied) exitingPilot=null;
        }
        if((was && !occupied) || swapped) {
            entityData.set(PILOT_LOOK,new Vector3f());
            if(!occupied || !occupant.equals(lookPilotId))lookPilotId=null;
        }
        seatedPilot=occupied?occupant:null;
        entityData.set(CABIN_PHASE,CabinSequence.next(phase,was,occupied,climb));
    }
    private void updateCockpit() {
        updateCabin();
        publishPilotAppearance(getFirstPassenger() instanceof Player p
                ?com.example.j35a.visual.PilotAppearance.forPlayer(p,pilotAppearance):com.example.j35a.visual.PilotAppearance.EMPTY);
        Vector3f previous=entityData.get(COCKPIT_AXES);
        entityData.set(COCKPIT_AXES,new Vector3f(
                Mth.approach(previous.x,isParked()?0:elevator(),CONTROL_SLEW),
                Mth.approach(previous.y,isParked()?0:aileron(),CONTROL_SLEW),
                Mth.approach(previous.z,isParked()?0:rudder(),CONTROL_SLEW)));
        entityData.set(COCKPIT_POWER,Mth.approach(entityData.get(COCKPIT_POWER),getThrottle()/100f,.06f));
        entityData.set(FLIGHT_READOUT,measureFlightReadout());
        entityData.set(PILOT_PRESENT,!getPassengers().isEmpty());
        boolean looking=getFirstPassenger() instanceof Player p&&p.getUUID().equals(lookPilotId)&&level().getGameTime()-lookInputTime<40;
        Vector3f old=entityData.get(PILOT_LOOK),target=looking?requestedPilotLook:new Vector3f();
        entityData.set(PILOT_LOOK,new Vector3f(Mth.approach(old.x,target.x,5),Mth.approach(old.y,target.y,4),0));
        entityData.set(COCKPIT_VERSION,(byte)2);
    }
    private Vector3f measureFlightReadout() {
        // An unloaded terrain column is unknown, not a fictitious sea-level reading.
        float altitude=level().hasChunkAt(blockPosition())?(float)Math.max(0,getY()-level().getHeight(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,getBlockX(),getBlockZ())):-1;
        return new Vector3f((float)(getDeltaMovement().length()*72),altitude,(float)(getDeltaMovement().y*20));
    }
    public boolean hasRecordedCockpit(){return entityData.get(COCKPIT_VERSION)>0;}
    public boolean hasVisualPilot(){return hasRecordedCockpit()?entityData.get(PILOT_PRESENT):!getPassengers().isEmpty();}
    public boolean hasRecordedPilotLook(){return entityData.get(COCKPIT_VERSION)>=2;}
    public Vector3f pilotLook(float partial) {
        if(!hasRecordedPilotLook())return new Vector3f();
        if(isReplayServer())return new Vector3f(entityData.get(PILOT_LOOK));
        return new Vector3f(oldPilotLook).lerp(level().isClientSide?receivedPilotLook:entityData.get(PILOT_LOOK),
                Mth.clamp(level().isClientSide?tickCount-lookReceivedTick+partial:partial,0,1));
    }
    public Vector3f cockpitAxes(float partial) {
        if(!hasRecordedCockpit())return isParked()?new Vector3f():new Vector3f(elevator(),aileron(),rudder());
        if(isReplayServer())return new Vector3f(entityData.get(COCKPIT_AXES));
        return new Vector3f(oldCockpitAxes).lerp(level().isClientSide?receivedCockpitAxes:entityData.get(COCKPIT_AXES),
                Mth.clamp(level().isClientSide?tickCount-cockpitReceivedTick+partial:partial,0,1));
    }
    public float cockpitPower(float partial) {
        if(!hasRecordedCockpit())return getThrottle()/100f;
        if(isReplayServer())return entityData.get(COCKPIT_POWER);
        return Mth.lerp(Mth.clamp(level().isClientSide?tickCount-powerReceivedTick+partial:partial,0,1),oldCockpitPower,
                level().isClientSide?receivedCockpitPower:entityData.get(COCKPIT_POWER));
    }
    /** Speed (km/h), terrain clearance (m or -1), vertical speed (m/s). */
    public Vector3f flightReadout(float partial) {
        if(!hasRecordedCockpit())return measureFlightReadout();
        if(isReplayServer())return new Vector3f(entityData.get(FLIGHT_READOUT));
        Vector3f next=level().isClientSide?receivedReadout:entityData.get(FLIGHT_READOUT);
        Vector3f result=new Vector3f(oldReadout).lerp(next,Mth.clamp(level().isClientSide?tickCount-readoutReceivedTick+partial:partial,0,1));
        if(next.y<0||oldReadout.y<0)result.y=next.y;
        return result;
    }
    private void resetCockpitInterpolation() {
        oldPilotLook.set(entityData.get(PILOT_LOOK));receivedPilotLook.set(oldPilotLook);lookReceivedTick=tickCount;
        oldCockpitAxes.set(entityData.get(COCKPIT_AXES));receivedCockpitAxes.set(oldCockpitAxes);
        oldReadout.set(entityData.get(FLIGHT_READOUT));receivedReadout.set(oldReadout);
        oldCockpitPower=receivedCockpitPower=entityData.get(COCKPIT_POWER);
        cockpitReceivedTick=powerReceivedTick=readoutReceivedTick=tickCount;
    }

    /** Keep the original entity in the world, even if its chunk is about to unload. */
    public void releaseOnDisconnect(ServerPlayer pilot) {
        if (level().isClientSide || isReplayServer() || !isAlive()
                || pilot.getVehicle() != this || getFirstPassenger() != pilot) return;

        Vec3 exit = logoutPosition(pilot);
        // In a void world, keep vanilla's mounted save instead of dropping a survival player.
        if (exit == null && !pilot.getAbilities().mayfly) return;
        pilot.stopRiding();
        if (exit != null) pilot.setPos(exit);
        pilot.setDeltaMovement(Vec3.ZERO);
        pilot.fallDistance = 0;

        setParked(true);
        setDeltaMovement(Vec3.ZERO);
        rates = Vec3.ZERO;
        setThrottle(0);
        setAfterburner(false);
        setSmoke(0);
        input = FlightController.Input.NONE;
        pilotId = exitingPilot = seatedPilot = lookPilotId = skinSender = null;
        requestedPilotLook.zero();
        entityData.set(ELEVATOR, 0f);
        entityData.set(AILERON, 0f);
        entityData.set(RUDDER, 0f);
        entityData.set(CABIN_PHASE, CabinSequence.OFF);
        entityData.set(PILOT_PRESENT, false);
        entityData.set(PILOT_LOOK, new Vector3f());
        publishPilotAppearance(com.example.j35a.visual.PilotAppearance.EMPTY);
        entityData.set(COCKPIT_AXES, new Vector3f());
        entityData.set(COCKPIT_POWER, 0f);
        entityData.set(FLIGHT_READOUT, measureFlightReadout());
        hasImpulse = true;
    }

    private Vec3 logoutPosition(ServerPlayer pilot) {
        // Prefer the regular exit, then the opposite side and the columns under the seat
        // and vehicle. Only search downwards in already loaded terrain.
        for (Vec3 point : new Vec3[]{getDismountLocationForPassenger(pilot),
                modelToWorld(new Vec3(-3.2, -GROUND_CLEARANCE + .2, 4.5), 1), pilot.position(), position()}) {
            BlockPos column = BlockPos.containing(point);
            if (!level().hasChunkAt(column) || !level().getWorldBorder().isWithinBounds(column)) continue;
            int top = Math.min(column.getY() + 1, level().getHeight(
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ()));
            BlockPos.MutableBlockPos feet = column.mutable();
            for (int y = top; y > level().getMinBuildHeight(); --y) {
                feet.setY(y);
                if (level().getBlockState(feet.below()).isAir() || !level().getFluidState(feet).isEmpty()) continue;
                Vec3 safe = DismountHelper.findSafeDismountLocation(pilot.getType(), level(), feet, true);
                if (safe != null) return safe;
            }
        }
        return null;
    }

    private void stopForContact(String message) {
        setParked(true); setThrottle(0); setAfterburner(false); setDeltaMovement(Vec3.ZERO);
        if (getFirstPassenger() instanceof Player p) p.displayClientMessage(Component.literal(message), false);
    }
    private boolean currentInput() {
        return getFirstPassenger() instanceof Player p && p.isAlive() && !p.isSpectator()
                && p.getUUID().equals(pilotId) && level().getGameTime() - inputTime <= 10;
    }
    private void publishAttitude() {
        entityData.set(ATTITUDE, new Quaternionf(attitude));
        setRot(FlightController.yaw(attitude), FlightController.pitch(attitude));
    }
    public void setAttitude(Quaternionf q) {
        attitude.set(FlightController.safeAttitude(q)); oldAttitude.set(attitude); attitudeInitialized = true; publishAttitude();
    }
    public Quaternionf getAttitude(float partial) { return new Quaternionf(oldAttitude).slerp(attitude, partial).normalize(); }
    public Quaternionf getSyncedAttitude() { return FlightController.safeAttitude(entityData.get(ATTITUDE)); }
    /** Export starts at a recorded frame, with no easing from a previous preview. */
    public void resetRecordedAttitudeInterpolation() {
        attitude.set(getSyncedAttitude()); oldAttitude.set(attitude); attitudeInitialized=true;
        setRot(FlightController.yaw(attitude),FlightController.pitch(attitude));
        yRotO=getYRot(); xRotO=getXRot();
        resetMechanicsInterpolation();
        resetCockpitInterpolation();
        resetAnimationInterpolation();
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level().isClientSide && key.equals(DOOR_STEP)) doorReceivedTick=tickCount+1;
        if (level().isClientSide && key.equals(DROP_STEP)) dropReceivedTick=tickCount+1;
        if(key.equals(PILOT_APPEARANCE)) {
            var next=com.example.j35a.visual.PilotAppearance.read(entityData.get(PILOT_APPEARANCE));
            if(level().isClientSide && !java.util.Objects.equals(pilotAppearance.id(),next.id()))resetLookOnSync=true;
            pilotAppearance=next;
        }
        if(level().isClientSide&&key.equals(ANIMATION_CANOPY)) {
            previousRecordedCanopy=receivedCanopy;receivedCanopy=entityData.get(ANIMATION_CANOPY);canopyReceivedTick=tickCount+1;
        }
        if(level().isClientSide&&key.equals(ANIMATION_SURFACES)) {
            previousRecordedSurfaces.set(receivedSurfaces);receivedSurfaces.set(entityData.get(ANIMATION_SURFACES));surfacesReceivedTick=tickCount+1;
        }
        if(level().isClientSide&&(key.equals(ANIMATION_CANOPY)||key.equals(ANIMATION_SURFACES)||key.equals(ANIMATION_VERSION))
                &&(level().tickRateManager().isFrozen()||!hasRecordedAnimation()))resetAnimationInterpolation();
        if(level().isClientSide&&key.equals(PILOT_LOOK)) {
            oldPilotLook.set(receivedPilotLook);receivedPilotLook.set(entityData.get(PILOT_LOOK));lookReceivedTick=tickCount+1;
            if(level().tickRateManager().isFrozen()) {oldPilotLook.set(receivedPilotLook);lookReceivedTick=tickCount;}
        }
        if(level().isClientSide&&key.equals(COCKPIT_AXES)) {
            oldCockpitAxes.set(receivedCockpitAxes);receivedCockpitAxes.set(entityData.get(COCKPIT_AXES));cockpitReceivedTick=tickCount+1;
        }
        if(level().isClientSide&&key.equals(COCKPIT_POWER)) {
            oldCockpitPower=receivedCockpitPower;receivedCockpitPower=entityData.get(COCKPIT_POWER);powerReceivedTick=tickCount+1;
        }
        if(level().isClientSide&&key.equals(FLIGHT_READOUT)) {
            oldReadout.set(receivedReadout);receivedReadout.set(entityData.get(FLIGHT_READOUT));readoutReceivedTick=tickCount+1;
        }
        if(level().isClientSide&&(key.equals(COCKPIT_AXES)||key.equals(COCKPIT_POWER)||key.equals(FLIGHT_READOUT)||key.equals(COCKPIT_VERSION))
                &&(level().tickRateManager().isFrozen()||!hasRecordedCockpit()))resetCockpitInterpolation();
        if(level().isClientSide&&key.equals(MECHANIC_PHASES)) {
            oldMechanicPhases.set(receivedPhases);receivedPhases.set(entityData.get(MECHANIC_PHASES));phaseReceivedTick=tickCount+1;
        }
        if(level().isClientSide&&key.equals(MECHANIC_CONTROLS)) {
            oldMechanicControls.set(receivedControls);receivedControls.set(entityData.get(MECHANIC_CONTROLS));controlsReceivedTick=tickCount+1;
        }
        if(level().isClientSide&&key.equals(MECHANIC_GEAR)) {
            oldRecordedGear=receivedGear;receivedGear=entityData.get(MECHANIC_GEAR);gearReceivedTick=tickCount+1;
        }
        if((key.equals(MECHANIC_PHASES)||key.equals(MECHANIC_CONTROLS)||key.equals(MECHANIC_VERSION)||key.equals(MECHANIC_GEAR))
                &&level().isClientSide&&(level().tickRateManager().isFrozen()||entityData.get(MECHANIC_VERSION)==0))resetMechanicsInterpolation();
        if (key.equals(ATTITUDE) && isReplayServer()) {
            // Flashback restores metadata on non-ticking server entities. Keep NBT
            // snapshot copies consistent with the recorded quaternion as well.
            attitude.set(getSyncedAttitude()); oldAttitude.set(attitude); attitudeInitialized=true;
        }
        if (key.equals(ATTITUDE) && level().isClientSide && (!attitudeInitialized || level().tickRateManager().isFrozen())) {
            attitude.set(getSyncedAttitude()); oldAttitude.set(attitude); attitudeInitialized=true;
        }
    }
    @Override public void onSyncedDataUpdated(java.util.List<SynchedEntityData.DataValue<?>> values) {
        super.onSyncedDataUpdated(values);
        // Metadata arrival order does not determine which driver's look to interpolate.
        if(resetLookOnSync) {
            oldPilotLook.set(receivedPilotLook);lookReceivedTick=tickCount;resetLookOnSync=false;
        }
        if (isReplayServer()) ReplayEntityData.refreshTrackingCache(entityData, values);
    }
    private boolean isReplayServer() {
        // Optional integration: no Flashback classes are linked on ordinary clients
        // or dedicated servers. The replay server is a metadata relay, not physics.
        var server=level().getServer();
        return server!=null && server.getClass().getName().equals("com.moulberry.flashback.playback.ReplayServer");
    }
    private void resetMechanicsInterpolation() {
        oldMechanicPhases.set(entityData.get(MECHANIC_PHASES));oldMechanicControls.set(entityData.get(MECHANIC_CONTROLS));
        receivedPhases.set(oldMechanicPhases);receivedControls.set(oldMechanicControls);
        phaseReceivedTick=controlsReceivedTick=tickCount;
        oldRecordedGear=receivedGear=entityData.get(MECHANIC_GEAR);gearReceivedTick=tickCount;
    }
    public boolean hasRecordedMechanics(){return entityData.get(MECHANIC_VERSION)>0;}
    public static int recordedGearDataId(){return MECHANIC_GEAR.id();}
    public static int mechanicsVersionDataId(){return MECHANIC_VERSION.id();}
    public AircraftMechanics.Pose mechanicalPose(float partial) {
        if(!hasRecordedMechanics()) {
            // Old replays contain no wheel odometer. Do not invent a different
            // phase on every seek. Existing gear animation remains supported.
            return new AircraftMechanics.Pose(new Vector3f(),isGearDown()?-rudder()*AircraftMechanics.MAX_STEER:0,
                    0,AircraftMechanics.nozzleTarget(getThrottle(),isAfterburner()));
        }
        if(!level().isClientSide)return AircraftMechanics.interpolate(oldMechanicPhases,entityData.get(MECHANIC_PHASES),oldMechanicControls,
                entityData.get(MECHANIC_CONTROLS),partial);
        var phase=AircraftMechanics.interpolate(oldMechanicPhases,receivedPhases,oldMechanicControls,receivedControls,tickCount-phaseReceivedTick+partial);
        var control=AircraftMechanics.interpolate(oldMechanicPhases,receivedPhases,oldMechanicControls,receivedControls,tickCount-controlsReceivedTick+partial);
        return new AircraftMechanics.Pose(phase.turns(),control.steering(),control.compression(),control.nozzle());
    }
    public double modelLift(float partial){return GROUND_CLEARANCE-mechanicalPose(partial).compression()*AircraftMechanics.downGate(gearProgress(partial));}
    public Vec3 getModelOrigin(float partial) { return getPosition(partial).add(0, modelLift(partial), 0); }
    public Vec3 modelToWorld(Vec3 point, float partial) { return getModelOrigin(partial).add(FlightController.transform(getAttitude(partial), point)); }
    public float gearProgress(float partial) {
        // The boolean alone cannot restore an in-progress retraction after a replay seek.
        if(entityData.get(MECHANIC_VERSION)>=2) {
            if(level().isClientSide)return Mth.lerp(Mth.clamp(tickCount-gearReceivedTick+partial,0,1),oldRecordedGear,receivedGear);
            if(isReplayServer())return entityData.get(MECHANIC_GEAR);
        }
        return Mth.lerp(partial,oldGear,gear);
    }
    public record ReplayAnimationIds(int canopyTarget,int parked,int elevatorTarget,int aileronTarget,int rudderTarget,
                                     int canopy,int surfaces,int version) { }
    public static ReplayAnimationIds animationDataIds() {
        return new ReplayAnimationIds(CANOPY.id(),PARKED.id(),ELEVATOR.id(),AILERON.id(),RUDDER.id(),
                ANIMATION_CANOPY.id(),ANIMATION_SURFACES.id(),ANIMATION_VERSION.id());
    }
    public record ReplayVisualIds(int attitude,int axes,int power,int readout,int cockpitVersion,int look,
                                  int wheels,int mechanics) { }
    public static ReplayVisualIds visualDataIds() {
        return new ReplayVisualIds(ATTITUDE.id(),COCKPIT_AXES.id(),COCKPIT_POWER.id(),FLIGHT_READOUT.id(),
                COCKPIT_VERSION.id(),PILOT_LOOK.id(),MECHANIC_PHASES.id(),MECHANIC_CONTROLS.id());
    }
    public record ReplayEffectIds(int throttle,int burner) { }
    public static ReplayEffectIds effectDataIds(){return new ReplayEffectIds(THROTTLE.id(),AFTERBURNER.id());}
    public boolean hasRecordedAnimation(){return entityData.get(ANIMATION_VERSION)>0;}
    private void resetAnimationInterpolation() {
        previousRecordedCanopy=receivedCanopy=entityData.get(ANIMATION_CANOPY);
        previousRecordedSurfaces.set(entityData.get(ANIMATION_SURFACES));receivedSurfaces.set(previousRecordedSurfaces);
        canopyReceivedTick=surfacesReceivedTick=tickCount;
    }
    public float canopyProgress(float partial) {
        if(hasRecordedAnimation()) {
            if(isReplayServer())return entityData.get(ANIMATION_CANOPY);
            if(level().isClientSide)return Mth.lerp(Mth.clamp(tickCount-canopyReceivedTick+partial,0,1),previousRecordedCanopy,receivedCanopy);
        }
        return Mth.lerp(partial,oldCanopy,canopy);
    }
    public float elevator() { return entityData.get(ELEVATOR); }
    public float aileron() { return entityData.get(AILERON); }
    public float rudder() { return entityData.get(RUDDER); }
    private float recordedSurface(int axis,float partial,float fallback) {
        if(!hasRecordedAnimation())return fallback;
        if(isReplayServer())return entityData.get(ANIMATION_SURFACES).get(axis);
        return level().isClientSide?Mth.lerp(Mth.clamp(tickCount-surfacesReceivedTick+partial,0,1),
                previousRecordedSurfaces.get(axis),receivedSurfaces.get(axis)):fallback;
    }
    public float elevatorSurface(float partial) { return recordedSurface(0,partial,Mth.lerp(partial, oldElevatorSurface, elevatorSurface)); }
    public float aileronSurface(float partial) { return recordedSurface(1,partial,Mth.lerp(partial, oldAileronSurface, aileronSurface)); }
    public float rudderSurface(float partial) { return recordedSurface(2,partial,Mth.lerp(partial, oldRudderSurface, rudderSurface)); }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        Vec3 next = new Vec3(x, y, z);
        // Frozen replay seeks must land immediately even when the seek is short.
        // The local rider receives a continuous tick stream. Spectators, replay
        // cameras and parked aircraft keep the standard interpolation.
        boolean localFlight = getFirstPassenger() instanceof Player rider && rider.isLocalPlayer()
                && !onGround() && !isParked();
        boolean snap = positionInterpolator.accept(position(), next,
                level().tickRateManager().isFrozen() ? 0 : steps, localFlight);
        FlightMotionDiagnostics.position(position(), next, steps, snap);
        if (snap) {
            setPos(next);
            // Never interpolate a true teleport back toward the previous tick.
            setOldPosAndRot();
        }
    }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(12); }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 1024 * 1024; }
    @Override public boolean isPickable() { return true; }
    @Override public float getPickRadius() { return 2.8f; }
    @Override public boolean isPushable() { return false; }
    @Override protected boolean canAddPassenger(Entity p) { return p instanceof Player && getPassengers().isEmpty(); }
    @Override protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        if (hasPassenger(passenger)) {
            Vec3 p = modelToWorld(new Vec3(0, .4, 4.65), 1);
            move.accept(passenger, p.x, p.y, p.z);
            passenger.fallDistance = 0;
        }
    }
    @Override public Vec3 getDismountLocationForPassenger(net.minecraft.world.entity.LivingEntity passenger) {
        return modelToWorld(new Vec3(3.2, -GROUND_CLEARANCE + .2, 4.5), 1);
    }
    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive() || !canAddPassenger(player)) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        setLightMode(tag.getByte("LightMode"));
        publishPilotAppearance(com.example.j35a.visual.PilotAppearance.read(tag.getCompound("RecordedPilot")));
        seatedPilot=pilotAppearance.id();
        setThrottle(tag.getInt("Throttle")); setGearDown(!tag.contains("GearDown") || tag.getBoolean("GearDown"));
        setCanopyOpen(tag.getBoolean("CanopyOpen")); setBayOpen(tag.getBoolean("BayOpen"));
        entityData.set(STORES, tag.contains("Missiles") ? Math.clamp(tag.getInt("Missiles"),0,WeaponBay.CAPACITY) : WeaponBay.CAPACITY);
        entityData.set(DOOR_STEP, tag.contains("WeaponDoor") ? Math.clamp(tag.getInt("WeaponDoor"),0,WeaponBay.OPEN_TICKS)
                : isBayOpen() ? WeaponBay.OPEN_TICKS : 0);
        setSmoke(tag.getInt("Smoke")); setParked(!tag.contains("Parked") || tag.getBoolean("Parked"));
        if (tag.contains("QW")) setAttitude(new Quaternionf(tag.getFloat("QX"), tag.getFloat("QY"), tag.getFloat("QZ"), tag.getFloat("QW")));
        gear = oldGear = isGearDown() ? 1 : 0; canopy = oldCanopy = isCanopyOpen() ? 1 : 0;
        if(tag.getByte("AnimationVersion")>0) {
            canopy=oldCanopy=Mth.clamp(tag.getFloat("AnimationCanopy"),0,1);
            var surfaces=readVector(tag,"AnimationSurfaces");
            elevatorSurface=oldElevatorSurface=Mth.clamp(surfaces.x,-1,1);
            aileronSurface=oldAileronSurface=Mth.clamp(surfaces.y,-1,1);
            rudderSurface=oldRudderSurface=Mth.clamp(surfaces.z,-1,1);
            entityData.set(ANIMATION_CANOPY,canopy);entityData.set(ANIMATION_SURFACES,new Vector3f(elevatorSurface,aileronSurface,rudderSurface));
            entityData.set(ANIMATION_VERSION,(byte)1);resetAnimationInterpolation();
        }
        if(tag.getByte("MechanicsVersion")>0) {
            Vector3f phases=new Vector3f(tag.getFloat("WheelPort"),tag.getFloat("WheelStarboard"),tag.getFloat("WheelNose"));
            Vector3f control=new Vector3f(tag.getFloat("NoseSteering"),tag.getFloat("Suspension"),tag.getFloat("NozzleOpening"));
            mechanics.restore(phases,control);
            entityData.set(MECHANIC_PHASES,mechanics.phases());entityData.set(MECHANIC_CONTROLS,mechanics.controls());
            if(tag.getByte("MechanicsVersion")>=2&&tag.contains("MechanicalGear"))gear=oldGear=Mth.clamp(tag.getFloat("MechanicalGear"),0,1);
            entityData.set(MECHANIC_GEAR,gear);entityData.set(MECHANIC_VERSION,tag.getByte("MechanicsVersion"));resetMechanicsInterpolation();
        }
        if(tag.getByte("CockpitVersion")>0) {
            entityData.set(COCKPIT_AXES,readVector(tag,"CockpitAxes"));entityData.set(COCKPIT_POWER,tag.getFloat("CockpitPower"));
            entityData.set(FLIGHT_READOUT,readVector(tag,"FlightReadout"));entityData.set(PILOT_PRESENT,tag.getBoolean("VisualPilot"));
            var look=tag.getByte("CockpitVersion")>=2?readVector(tag,"PilotLook"):new Vector3f();
            entityData.set(PILOT_LOOK,com.example.j35a.visual.PlayerPilotPose.limitLook(look.x,look.y));
            entityData.set(COCKPIT_VERSION,tag.getByte("CockpitVersion"));resetCockpitInterpolation();
        }
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putByte("LightMode",(byte)lightMode());
        tag.putByte("AnimationVersion",entityData.get(ANIMATION_VERSION));tag.putFloat("AnimationCanopy",entityData.get(ANIMATION_CANOPY));
        writeVector(tag,"AnimationSurfaces",entityData.get(ANIMATION_SURFACES));
        tag.put("RecordedPilot",pilotAppearance.tag());
        tag.putInt("Throttle", getThrottle()); tag.putBoolean("GearDown", isGearDown()); tag.putBoolean("CanopyOpen", isCanopyOpen());
        tag.putBoolean("BayOpen", isBayOpen()); tag.putInt("Smoke", getSmoke()); tag.putBoolean("Parked", isParked());
        tag.putInt("Missiles", missiles());
        tag.putInt("WeaponDoor", entityData.get(DOOR_STEP));
        tag.putFloat("QX", attitude.x); tag.putFloat("QY", attitude.y); tag.putFloat("QZ", attitude.z); tag.putFloat("QW", attitude.w);
        tag.putByte("MechanicsVersion",entityData.get(MECHANIC_VERSION));
        tag.putFloat("MechanicalGear",entityData.get(MECHANIC_GEAR));
        Vector3f phases=entityData.get(MECHANIC_PHASES),controls=entityData.get(MECHANIC_CONTROLS);
        tag.putFloat("WheelPort",phases.x);tag.putFloat("WheelStarboard",phases.y);tag.putFloat("WheelNose",phases.z);
        tag.putFloat("NoseSteering",controls.x);tag.putFloat("Suspension",controls.y);tag.putFloat("NozzleOpening",controls.z);
        tag.putByte("CockpitVersion",entityData.get(COCKPIT_VERSION));tag.putFloat("CockpitPower",entityData.get(COCKPIT_POWER));
        tag.putBoolean("VisualPilot",entityData.get(PILOT_PRESENT));
        writeVector(tag,"CockpitAxes",entityData.get(COCKPIT_AXES));writeVector(tag,"FlightReadout",entityData.get(FLIGHT_READOUT));
        writeVector(tag,"PilotLook",entityData.get(PILOT_LOOK));
    }
    private static void writeVector(CompoundTag tag,String key,Vector3f v){tag.putFloat(key+"X",v.x);tag.putFloat(key+"Y",v.y);tag.putFloat(key+"Z",v.z);}
    private static Vector3f readVector(CompoundTag tag,String key){return new Vector3f(tag.getFloat(key+"X"),tag.getFloat(key+"Y"),tag.getFloat(key+"Z"));}
    public int getThrottle() { return entityData.get(THROTTLE); }
    public int lightMode() { return com.example.j35a.visual.AircraftLights.validMode(entityData.get(LIGHT_MODE)); }
    public void setLightMode(int mode) { entityData.set(LIGHT_MODE,(byte)com.example.j35a.visual.AircraftLights.validMode(mode)); }
    public void cycleLights() { setLightMode(com.example.j35a.visual.AircraftLights.nextMode(lightMode())); }
    public com.example.j35a.visual.AircraftLights.State lights(float partial) {
        return com.example.j35a.visual.AircraftLights.state(lightMode(),hasVisualPilot(),isParked(),getThrottle(),gearProgress(partial));
    }
    public void setThrottle(int v) { entityData.set(THROTTLE, Mth.clamp(v, 0, 100)); }
    public int getSmoke() { return entityData.get(SMOKE); }
    public void setSmoke(int v) { entityData.set(SMOKE, Mth.clamp(v, 0, 3)); }
    public void cycleSmoke() { setSmoke((getSmoke() + 1) % 4); }
    public boolean isAfterburner() { return entityData.get(AFTERBURNER); }
    public void setAfterburner(boolean v) { entityData.set(AFTERBURNER, v); }
    public boolean isGearDown() { return entityData.get(GEAR); }
    public void setGearDown(boolean v) { entityData.set(GEAR, v); }
    public boolean toggleGear() {
        // Ground contact inhibits retraction only. Belly-landed aircraft must still be able to extend.
        if (isGearDown() && onGround()) return false;
        setGearDown(!isGearDown());
        return true;
    }
    public boolean isCanopyOpen() { return entityData.get(CANOPY); }
    public void setCanopyOpen(boolean v) { entityData.set(CANOPY, v); }
    public void toggleCanopy() { setCanopyOpen(!isCanopyOpen()); }
    public boolean isBayOpen() { return entityData.get(BAY); }
    public void setBayOpen(boolean v) { entityData.set(BAY, v); }
    public void toggleBay() { if (queuedPilot == null) setBayOpen(!isBayOpen()); }
    public int missiles() { return entityData.get(STORES); }
    public int bayStep() { return entityData.get(DOOR_STEP); }
    public int dropStep() { return entityData.get(DROP_STEP); }
    public float bayAngle(float partial) {
        int step = bayStep();
        if (!level().isClientSide || level().tickRateManager().isFrozen()) return WeaponBay.angle(step);
        float t = Mth.clamp(tickCount-doorReceivedTick+partial,0,1);
        return WeaponBay.angle(step + (isBayOpen() ? t-1 : 1-t));
    }
    public float releaseHeight(float partial) {
        int step = dropStep();
        if (!level().isClientSide || level().tickRateManager().isFrozen()) return WeaponBay.height(step);
        return WeaponBay.height(step - 1 + Mth.clamp(tickCount-dropReceivedTick+partial,0,1));
    }

    private boolean touchingGround() {
        return onGround() || !level().noCollision(this,getBoundingBox().move(0,-.12,0));
    }

    public Component requestLaunch(ServerPlayer pilot) {
        if (level().isClientSide || isReplayServer() || pilot != getFirstPassenger() || !pilot.isAlive()
                || pilot.isSpectator() || !level().getGameRules().getBoolean(MissileRules.ENABLED))
            return Component.translatable("missile.j35a.disabled");
        if (isParked() || touchingGround()) return Component.translatable("missile.j35a.airborne");
        if (missiles() == 0) return Component.translatable("missile.j35a.empty");
        if (!isBayOpen()) return Component.translatable("missile.j35a.closed",Component.keybind("key.j35a.bay"));
        if (entityData.get(DOOR_STEP) < WeaponBay.OPEN_TICKS) return Component.translatable("missile.j35a.opening");
        if (queuedPilot != null || launchCooldown > 0) return Component.translatable("missile.j35a.wait");
        queuedPilot = pilot.getUUID();
        allowTerrain = level().getGameRules().getBoolean(MissileRules.TERRAIN);
        return Component.translatable("missile.j35a.release");
    }

    private void tickWeapons() {
        int step = WeaponBay.advance(entityData.get(DOOR_STEP), isBayOpen());
        entityData.set(DOOR_STEP, step);
        if (launchCooldown > 0) launchCooldown--;
        if (queuedPilot != null) {
            if (getFirstPassenger() instanceof ServerPlayer pilot && pilot.getUUID().equals(queuedPilot)
                    && pilot.isAlive() && !pilot.isSpectator() && !isParked() && !touchingGround()
                    && isBayOpen() && step == WeaponBay.OPEN_TICKS && missiles() > 0
                    && level().getGameRules().getBoolean(MissileRules.ENABLED)) {
                int drop = entityData.get(DROP_STEP);
                if (drop < WeaponBay.DROP_TICKS) {
                    entityData.set(DROP_STEP, drop+1);
                    return;
                }
                if (MissileEntity.launch(pilot.serverLevel(), this, pilot, WeaponBay.CAPACITY - missiles(), allowTerrain)) {
                    entityData.set(STORES, missiles()-1);
                    launchCooldown = 10;
                    pilot.displayClientMessage(Component.translatable("missile.j35a.fired",missiles()),true);
                }
            }
            queuedPilot = null;
            entityData.set(DROP_STEP, 0);
        }
        if (missiles() < WeaponBay.CAPACITY && isParked() && isGearDown() && step == 0 && touchingGround()) {
            if (++reloadTime >= WeaponBay.RELOAD_TICKS) {
                entityData.set(STORES, WeaponBay.CAPACITY);
                if (getFirstPassenger() instanceof ServerPlayer pilot)
                    pilot.displayClientMessage(Component.translatable("missile.j35a.reloaded"),true);
            }
        } else reloadTime = 0;
    }
    public boolean isParked() { return entityData.get(PARKED); }
    public void setParked(boolean v) { entityData.set(PARKED, v); }
    public void toggleParked() { setParked(!isParked()); }
}
