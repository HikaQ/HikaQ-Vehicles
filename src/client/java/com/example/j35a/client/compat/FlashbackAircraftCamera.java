package com.example.j35a.client.compat;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.client.mixin.ClientLevelEntityAccessor;
import com.example.j35a.visual.AirframeCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import org.joml.Vector3d;
import org.joml.Quaternionf;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.Consumer;

/** Optional Flashback integration. Native keyframes and undo/serialization remain owned by Flashback. */
public final class FlashbackAircraftCamera {
    public record Preset(String label, double x, double y, double z, float yaw, float pitch) { }
    static final Preset LEFT_WING=new Preset("j35a.flashback.left_wing", 6.4, .65, -3.5, 55, 0);
    static final Preset RIGHT_WING=new Preset("j35a.flashback.right_wing", -6.4, .65, -3.5, -55, 0);
    static final Preset COCKPIT=new Preset("j35a.flashback.cockpit", J35AEntity.PILOT_EYE.x, J35AEntity.PILOT_EYE.y,
            J35AEntity.PILOT_EYE.z, 0, 12);
    public static final Preset[] PRESETS = {
            LEFT_WING, RIGHT_WING,
            new Preset("j35a.flashback.belly", 0, -1.8, 1.8, 180, -12),
            new Preset("j35a.flashback.tail", 0, 2.8, -17, 0, 8),
            COCKPIT,
            new Preset("j35a.flashback.canopy", 1.104, 1.343, 5.42, 117, 14.6f),
            // Framed at 70 degrees. Leave the editor's FOV track alone.
            new Preset("j35a.flashback.instruments", 0, .965, 4.761, 0, 28),
            // Keep the top right corner of the near plane inside the curved pane.
            new Preset("j35a.flashback.shoulder", -.325, .992, 4.455, -16, 17.5f),
            // Stay within the pilot eye radius so the avatar's head is hidden.
            new Preset("j35a.flashback.hands", 0, 1.169, 4.583, 0, 53),
            new Preset("j35a.flashback.portrait", .524, 1.116, 4.951, 135, 21)
    };
    private record Api(Method target, Method part, Method mount, Method offset, Method yaw, Method pitch, Method roll,
                       Method minecraft, Method apply, Field frameTarget, Field framePart, Field frameMount,
                       Field frameOffset, Field frameYaw, Field framePitch, Field frameRoll,
                       Method text, Method button, Method sameLine, Method replayServer, Method replayTick, Method refresh) { }
    private record SeekPose(Object server,UUID target,int tick,Vector3d origin,Quaternionf attitude,double baseY) { }
    private static SeekPose seekPose;
    private static boolean seeking;
    private static UUID lastFixedTarget;
    private static final java.util.Set<UUID> knownAircraft=new java.util.HashSet<>();
    private static Api api;
    private static boolean unavailable, reported, exportUnavailable;
    private record ExportAccess(Object job,Object server,Object state,Object handler,Method apply,
                                Method clientTick,Method serverTick,Method elapsed,int start) { }
    private static ExportAccess exportAccess;
    private FlashbackAircraftCamera() { }
    /** Only the real actor on this frame's fixed camera track may render ahead of its terrain. */
    public static boolean nearbyExportTarget(J35AEntity plane) {
        return FlashbackGearOverride.exporting() && plane.getUUID().equals(lastFixedTarget)
                && !plane.isRemoved() && plane.distanceToSqr(Minecraft.getInstance().gameRenderer
                        .getMainCamera().getPosition()) < 24 * 24;
    }
    private static Api api() throws ReflectiveOperationException {
        if (unavailable) return null;
        if (api == null) {
            Class<?> change=Class.forName("com.moulberry.flashback.keyframe.change.KeyframeChangeTrackEntity");
            Class<?> frame=Class.forName("com.moulberry.flashback.keyframe.impl.TrackEntityKeyframe");
            Class<?> handler=Class.forName("com.moulberry.flashback.keyframe.handler.KeyframeHandler");
            Class<?> gui=Class.forName("imgui.moulberry90.ImGui");
            api=new Api(change.getMethod("target"),change.getMethod("trackingBodyPart"),change.getMethod("positionOffset"),
                    change.getMethod("viewOffset"),change.getMethod("yawOffset"),change.getMethod("pitchOffset"),change.getMethod("roll"),
                    handler.getMethod("getMinecraft"),handler.getMethod("applyCameraPosition",Vector3d.class,double.class,double.class,double.class),
                    frame.getField("target"),frame.getField("trackingBodyPart"),frame.getField("positionOffset"),frame.getField("viewOffset"),
                    frame.getField("yawOffset"),frame.getField("pitchOffset"),frame.getField("roll"),
                    gui.getMethod("text",String.class),gui.getMethod("button",String.class),gui.getMethod("sameLine"),
                    Class.forName("com.moulberry.flashback.Flashback").getMethod("getReplayServer"),
                    Class.forName("com.moulberry.flashback.playback.ReplayServer").getMethod("getReplayTick"),
                    Class.forName("com.moulberry.flashback.ext.MinecraftExt").getMethod("flashback$applyKeyframes"));
        }
        return api;
    }
    private static J35AEntity aircraft(Minecraft mc, UUID target) {
        if (mc.level != null && target!=null && ((ClientLevelEntityAccessor)mc.level).j35a$entities().get(target) instanceof J35AEntity plane) {
            knownAircraft.add(target);return plane;
        }
        return null;
    }
    public static boolean apply(Object change, Object handler) {
        try {
            FlashbackGearOverride.prepareFrame();
            var a=api();
            if (a==null || !((Enum<?>)a.part.invoke(change)).name().equals("BODY")) return false;
            Minecraft mc=(Minecraft)a.minecraft.invoke(handler);
            if (mc==null || mc.player==null) return false;
            UUID target=(UUID)a.target.invoke(change);
            var plane=aircraft(mc,target);
            if(knownAircraft.contains(target))lastFixedTarget=target;
            Vector3d origin;Quaternionf attitude;
            double snapshotY=Double.NaN;
            float partial=plane==null?1:renderPartial(mc,plane);
            if(plane!=null) {
                var p=plane.getModelOrigin(partial);
                origin=new Vector3d(p.x,p.y,p.z);attitude=plane.getAttitude(partial);
            } else {
                // A seek can put the recorded plane outside the spectator's tracking range.
                // Read a snapshot on the replay server thread, then bring the viewer into range.
                var snapshot=seekSnapshot(mc,target,a);if(snapshot==null)return false;
                origin=snapshot.origin;attitude=snapshot.attitude;
                snapshotY=snapshot.baseY;
                knownAircraft.add(target);lastFixedTarget=target;
            }
            var mount=(Vector3d)a.mount.invoke(change);
            var offset=(Vector3d)a.offset.invoke(change);
            double yaw=((Number)a.yaw.invoke(change)).doubleValue();
            double pitch=((Number)a.pitch.invoke(change)).doubleValue();
            if (AirframeCamera.isTailOrbit(mount, offset)) {
                double floor=FlashbackGearTimeline.runwayY(target, FlashbackGearOverride.frameTick());
                pitch=AirframeCamera.tailPitch(origin,attitude,mount,offset.z,yaw,pitch,floor);
            } else if (AirframeCamera.isMainWheelOrbit(mount, offset)) {
                double tick=FlashbackGearOverride.frameTick();
                float down=plane!=null?plane.gearProgress(partial):FlashbackGearOverride.progressAt(target,tick,1);
                float compression=plane!=null?plane.mechanicalPose(partial).compression():0;
                mount=AirframeCamera.mainWheelFocus(mount.x<0?-1:1,down,compression);
                double floor=FlashbackGearTimeline.runwayY(target,tick);
                if (!Double.isFinite(floor) && plane!=null && plane.onGround()) floor=plane.getPosition(partial).y;
                pitch=AirframeCamera.wheelPitch(origin,attitude,mount,offset.z,yaw,pitch,floor);
            } else if (AirframeCamera.isLandingOrbit(mount, offset)) {
                // Follow the rolling contact plane so the strut can move in
                // frame. Do not modify the cached seek pose or editor keys.
                double baseY=plane==null?snapshotY:plane.getPosition(partial).y;
                origin=new Vector3d(origin.x,baseY+J35AEntity.GROUND_CLEARANCE,origin.z);
                attitude=AirframeCamera.landingHeading(attitude);
                pitch=AirframeCamera.landingPitch(origin,attitude,mount,offset.z,yaw,pitch,baseY);
            }
            var pose=AirframeCamera.resolve(origin,attitude,mount,offset,yaw,pitch,((Number)a.roll.invoke(change)).doubleValue());
            // Flashback moves a spectator player; its API expects feet, not eye position.
            a.apply.invoke(handler,new Vector3d(pose.position()).add(0,-mc.player.getEyeHeight(),0),pose.yaw(),pose.pitch(),pose.roll());
            if(plane==null)mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos(
                    mc.player.getX(),mc.player.getY(),mc.player.getZ(),mc.player.onGround()));
            return true;
        } catch (ReflectiveOperationException | LinkageError error) { failed(error);return false; }
    }
    /** Finish loading a tracked aircraft before Flashback writes the first exported frame. */
    public static void prepareExport(Object job,Object server) {
        FlashbackGearTimeline.awaitReady(server);
        if(unavailable||exportUnavailable)return;
        try {
            Minecraft mc=Minecraft.getInstance();var a=api();if(a==null||mc.level==null)return;
            Object settings=job.getClass().getMethod("getSettings").invoke(job);
            Object state=settings.getClass().getMethod("editorState").invoke(settings);
            int tick=((Number)settings.getClass().getMethod("startTick").invoke(settings)).intValue();
            Class<?> handlerType=Class.forName("com.moulberry.flashback.keyframe.handler.KeyframeHandler");
            Object handler=Class.forName("com.moulberry.flashback.keyframe.handler.MinecraftKeyframeHandler").getConstructor(Minecraft.class).newInstance(mc);
            Method apply=state.getClass().getMethod("applyKeyframes",handlerType,float.class);
            Method clientTick=job.getClass().getDeclaredMethod("runClientTick",boolean.class);clientTick.setAccessible(true);
            Method serverTick=job.getClass().getDeclaredMethod("setServerTickAndWait",server.getClass(),int.class,boolean.class);serverTick.setAccessible(true);
            lastFixedTarget=null;apply.invoke(state,handler,(float)tick);
            if(lastFixedTarget!=null) {
                int ready=0;
                for(int tries=0;tries<30&&ready<3;tries++) {
                    serverTick.invoke(job,server,tick,true);clientTick.invoke(job,false);
                    apply.invoke(state,handler,(float)tick);
                    ready=aircraft(mc,lastFixedTarget)==null?0:ready+1;
                }
            }
            // The preview may have eased toward a completely different timestamp.
            // Start each export from recorded attitude, including free-camera shots.
            for(var entity:mc.level.entitiesForRendering())if(entity instanceof J35AEntity plane)
                plane.resetRecordedAttitudeInterpolation();
            apply.invoke(state,handler,(float)tick);
        }catch(ReflectiveOperationException | LinkageError error){
            exportUnavailable=true;System.err.println("J35A Flashback export preload unavailable; fixed camera remains active: "+error);
        }
    }
    /** A recorded warp can leave the viewer outside tracking range mid-export.
     * Keep Flashback's current frame/timestamp while its normal server/client
     * tracking catches up. Never manufacture an entity or advance the replay.
     */
    public static void prepareTrackedFrame(Object job) {
        if(unavailable||exportUnavailable)return;
        try {
            Minecraft mc=Minecraft.getInstance();var a=api();
            if(a==null||mc.level==null||mc.player==null)return;
            Object replay=a.replayServer.invoke(null);
            if(!(replay instanceof net.minecraft.server.MinecraftServer server))return;
            if(exportAccess==null||exportAccess.job!=job||exportAccess.server!=server) {
                Object settings=job.getClass().getMethod("getSettings").invoke(job);
                Object state=settings.getClass().getMethod("editorState").invoke(settings);
                Class<?> handlerType=Class.forName("com.moulberry.flashback.keyframe.handler.KeyframeHandler");
                Object handler=Class.forName("com.moulberry.flashback.keyframe.handler.MinecraftKeyframeHandler")
                        .getConstructor(Minecraft.class).newInstance(mc);
                Method clientTick=job.getClass().getDeclaredMethod("runClientTick",boolean.class);clientTick.setAccessible(true);
                Method serverTick=job.getClass().getDeclaredMethod("setServerTickAndWait",server.getClass(),int.class,boolean.class);serverTick.setAccessible(true);
                exportAccess=new ExportAccess(job,server,state,handler,state.getClass().getMethod("applyKeyframes",handlerType,float.class),
                        clientTick,serverTick,job.getClass().getMethod("getCurrentTickDouble"),
                        ((Number)settings.getClass().getMethod("startTick").invoke(settings)).intValue());
            }
            var x=exportAccess;
            double frame=x.start+((Number)x.elapsed.invoke(job)).doubleValue();int tick=(int)Math.floor(frame);
            // Re-evaluate the active track: a switch to a free camera or another
            // target must not keep preloading the previously tracked aircraft.
            lastFixedTarget=null;x.apply.invoke(x.state,x.handler,(float)frame);
            UUID target=lastFixedTarget;
            if(target==null||aircraft(mc,target)!=null)return;
            SeekPose snapshot=server.submit(()->{
                for(var world:server.getAllLevels())if(world.getEntity(target) instanceof J35AEntity plane) {
                    var p=plane.getModelOrigin(1);
                    return new SeekPose(server,target,tick,new Vector3d(p.x,p.y,p.z),plane.getSyncedAttitude(),plane.getY());
                }
                return null;
            }).get(2,java.util.concurrent.TimeUnit.SECONDS);
            if(snapshot==null)return; // A genuinely removed actor stays removed.
            seekPose=snapshot;x.apply.invoke(x.state,x.handler,(float)frame);
            int ready=0,tries=0;
            for(;tries<30&&ready<2;tries++) {
                x.serverTick.invoke(job,server,tick,true);
                x.clientTick.invoke(job,true);
                x.apply.invoke(x.state,x.handler,(float)frame);
                var plane=aircraft(mc,target);
                ready=plane!=null&&mc.level.hasChunkAt(plane.blockPosition())?ready+1:0;
            }
            var plane=aircraft(mc,target);
            if(plane!=null)plane.resetRecordedAttitudeInterpolation();
            x.apply.invoke(x.state,x.handler,(float)frame);
            if(Boolean.getBoolean("j35a.flashbackQa"))System.out.println("J35A_EXPORT_TRACKING tick="+frame+" waits="+tries+" ready="+(ready>=2));
        }catch(ReflectiveOperationException|LinkageError|java.util.concurrent.TimeoutException|java.util.concurrent.ExecutionException error) {
            exportUnavailable=true;System.err.println("J35A export tracking preload unavailable: "+error);
        }catch(InterruptedException error) {Thread.currentThread().interrupt();}
    }
    private static SeekPose seekSnapshot(Minecraft mc,UUID target,Api a) throws ReflectiveOperationException {
        Object replay=a.replayServer.invoke(null);
        if(!(replay instanceof net.minecraft.server.MinecraftServer server)||target==null)return null;
        if(!seeking) {
            seeking=true;var level=mc.level;
            server.execute(()->{
                SeekPose found=null;
                try {
                    for(var world:server.getAllLevels())if(world.getEntity(target) instanceof J35AEntity plane) {
                        found=new SeekPose(server,target,((Number)a.replayTick.invoke(server)).intValue(),
                                new Vector3d(plane.getModelOrigin(1).x,plane.getModelOrigin(1).y,plane.getModelOrigin(1).z),plane.getSyncedAttitude(),plane.getY());break;
                    }
                } catch(ReflectiveOperationException error){System.err.println("J35A replay seek: "+error);}
                SeekPose result=found;
                mc.execute(()->{
                    seeking=false;
                    if(mc.level==level&&result!=null) {
                        seekPose=result;
                        try{a.refresh.invoke(mc);}catch(ReflectiveOperationException error){failed(error);}
                    }
                });
            });
        }
        return seekPose!=null&&seekPose.server==server&&seekPose.target.equals(target)
                &&Math.abs(seekPose.tick-((Number)a.replayTick.invoke(server)).intValue())<=2 ? seekPose : null;
    }
    public static float renderPartial(Minecraft mc, J35AEntity plane) {
        return mc.level.tickRateManager().isEntityFrozen(plane) ? 1 : mc.getTimer().getGameTimeDeltaPartialTick(true);
    }
    public static void controls(Object frame, Consumer<Consumer<Object>> update) {
        try {
            var a=api();
            if (a==null) return;
            UUID target=(UUID)a.frameTarget.get(frame);
            Object server=a.replayServer.invoke(null);
            if (target==null || (aircraft(Minecraft.getInstance(),target)==null
                    && FlashbackGearTimeline.events(server,target)==null)) return;
            FlashbackCameraMoves.controls(frame, server, target);
            a.text.invoke(null,I18n.get("j35a.flashback.fixed_camera"));
            a.text.invoke(null,I18n.get("j35a.flashback.fixed_camera_hint"));
            for (int i=0;i<PRESETS.length;i++) {
                Preset preset=PRESETS[i];
                if (i%2==1) a.sameLine.invoke(null);
                if ((boolean)a.button.invoke(null,I18n.get(preset.label()))) update.accept(copy -> preset(copy,preset));
            }
            a.text.invoke(null,I18n.get("j35a.flashback.cut_hint"));
        } catch (ReflectiveOperationException | LinkageError error) { failed(error); }
    }
    /** Uses Flashback's update callback, so a preset is a normal undoable keyframe edit. */
    public static void preset(Object frame, Preset preset) {
        try {
            if (api()!=null) writePreset(frame,preset,0);
        } catch (ReflectiveOperationException | LinkageError error) { failed(error); }
    }
    static void writePreset(Object frame, Preset preset, double pullback) throws ReflectiveOperationException {
        var a=api();
        a.framePart.set(frame,a.framePart.getType().getField("BODY").get(null));
        ((Vector3d)a.frameMount.get(frame)).set(preset.x(),preset.y(),preset.z());
        ((Vector3d)a.frameOffset.get(frame)).set(0,0,pullback);
        a.frameYaw.setFloat(frame,preset.yaw());a.framePitch.setFloat(frame,preset.pitch());a.frameRoll.setFloat(frame,0);
    }
    private static void failed(Throwable error) {
        unavailable=true;
        if (!reported) { reported=true;System.err.println("J35A Flashback camera integration unavailable; native tracking retained: "+error); }
    }
}
