package com.example.j35a.client;

import com.example.j35a.client.compat.FlashbackAircraftCamera;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.CameraMove;
import com.example.j35a.visual.ReplayCameraEvents;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

/** Opt-in QA against a copied replay; never enabled by the ordinary launcher. */
public final class FlashbackCameraProbe {
    private static final boolean ENABLED=Boolean.getBoolean("j35a.flashbackQa");
    private static boolean opened;
    private static long modified;
    private static int count, shotDelay, videoSeconds;
    private static String shot;
    private static boolean openEditor;
    private static int editTick;
    private static CameraMove requestedMove;
    private static ReplayCameraEvents.Kind requestedEvent;
    private static String requestedGroup;
    private static volatile boolean poseAudit=true;
    private static Object server;
    private static volatile String sampleLabel="initial";
    private static FlashbackAircraftCamera.Preset preset=FlashbackAircraftCamera.PRESETS[0];
    private static final Path CONTROL=Path.of("j35a-flashback-qa.json"), OUT=Path.of("../artifacts/flashback");
    private FlashbackCameraProbe() { }
    public static void register() {
        if(!ENABLED)return;
        ClientTickEvents.END_CLIENT_TICK.register(FlashbackCameraProbe::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> {
            if(s!=server||!poseAudit)return;
            try {
                double tick=((Number)s.getClass().getMethod("getReplayTick").invoke(s)).doubleValue();
                for(var level:s.getAllLevels())for(var e:level.getAllEntities())
                    if(e instanceof J35AEntity plane)writePose("server",tick,plane,1);
            }catch(Exception e){e.printStackTrace();}
        });
    }
    private static void tick(Minecraft mc) {
        try {
            if(!opened && mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
                opened=true;
                Class.forName("com.moulberry.flashback.Flashback").getMethod("openReplayWorld",Path.class)
                        .invoke(null,Path.of(System.getProperty("j35a.flashbackReplay")));
            }
            if(!opened||mc.level==null||mc.player==null)return;
            server=Class.forName("com.moulberry.flashback.Flashback").getMethod("getReplayServer").invoke(null);
            if(server==null||!Files.exists(CONTROL))return;
            long stamp=Files.getLastModifiedTime(CONTROL).toMillis();if(stamp==modified)return;
            JsonObject config=JsonParser.parseString(Files.readString(CONTROL)).getAsJsonObject();modified=stamp;
            if(config.has("label"))sampleLabel=config.get("label").getAsString();
            if(config.has("poseAudit"))poseAudit=config.get("poseAudit").getAsBoolean();
            if(config.has("renderAudit"))com.example.j35a.client.model.AircraftRenderAudit.configure(config.get("renderAudit").getAsBoolean(),sampleLabel);
            if(config.has("renderEnclosedGear"))System.setProperty("j35a.renderEnclosedGear",config.get("renderEnclosedGear").getAsString());
            if(config.has("legacyGlazing"))System.setProperty("j35a.legacyGlazing",config.get("legacyGlazing").getAsString());
            if(config.has("legacyGpuVertices"))System.setProperty("j35a.legacyGpuVertices",config.get("legacyGpuVertices").getAsString());
            if(config.has("legacyProgramScopes"))System.setProperty("j35a.legacyProgramScopes",config.get("legacyProgramScopes").getAsString());
            if(config.has("verifyIndexedMeshes"))System.setProperty("j35a.verifyIndexedMeshes",config.get("verifyIndexedMeshes").getAsString());
            if(config.has("resetGpuMeshes"))com.example.j35a.client.model.AircraftGpuMeshes.reset();
            if(config.has("verifyGlazing"))com.example.j35a.client.model.GlazingUploadAudit.request(config.get("verifyGlazing").getAsString());
            if(config.has("vortexAudit"))System.setProperty("j35a.vortexAudit",config.get("vortexAudit").getAsString());
            if(config.has("exit")&&config.get("exit").getAsBoolean()){mc.stop();return;}
            if(config.has("effects"))AircraftEffects.setPreset(AircraftEffects.Preset.valueOf(config.get("effects").getAsString().toUpperCase(java.util.Locale.ROOT)),false);
            if(config.has("shader")) {
                String pack=config.get("shader").getAsString();Class<?> iris=Class.forName("net.irisshaders.iris.Iris");
                Object irisConfig=iris.getMethod("getIrisConfig").invoke(null);
                irisConfig.getClass().getMethod("setShadersEnabled",boolean.class).invoke(irisConfig,!pack.equals("off"));
                if(!pack.equals("off"))irisConfig.getClass().getMethod("setShaderPackName",String.class).invoke(irisConfig,pack);
                irisConfig.getClass().getMethod("save").invoke(irisConfig);iris.getMethod("reload").invoke(null);
            }
            if(config.has("benchmark"))PreviewFrameProbe.start(config.get("benchmark").getAsString(),config.has("benchmarkSeconds")?config.get("benchmarkSeconds").getAsInt():6);
            Files.createDirectories(OUT);
            Object state=server.getClass().getMethod("getEditorState").invoke(server);
            if (config.has("scene")) {
                long lock=(long)state.getClass().getMethod("acquireWrite").invoke(state);
                try {
                    state.getClass().getMethod("setSceneIndex",int.class,long.class)
                            .invoke(state,config.get("scene").getAsInt(),lock);
                    state.getClass().getMethod("markDirty").invoke(state);
                } finally {state.getClass().getMethod("release",long.class).invoke(state,lock);}
            }
            if (config.has("history")) {
                String action=config.get("history").getAsString();
                if (!action.equals("undo") && !action.equals("redo")) throw new IllegalArgumentException(action);
                long lock=(long)state.getClass().getMethod("acquireWrite").invoke(state);
                try {
                    Object scene=state.getClass().getMethod("getCurrentScene",long.class).invoke(state,lock);
                    scene.getClass().getMethod(action,java.util.function.Consumer.class)
                            .invoke(scene,(java.util.function.Consumer<String>)System.out::println);
                    state.getClass().getMethod("markDirty").invoke(state);
                } finally {state.getClass().getMethod("release",long.class).invoke(state,lock);}
            }
            if (config.has("snapshot")) {
                String name=config.get("snapshot").getAsString().replaceAll("[^a-zA-Z0-9_-]","_");
                Object snapshot=state.getClass().getMethod("copy").invoke(state);
                state.getClass().getMethod("save",Path.class).invoke(snapshot,OUT.resolve(name+".json"));
            }
            if(config.has("preset")) {
                preset=FlashbackAircraftCamera.PRESETS[config.get("preset").getAsInt()];
                if(config.has("mount")) {
                    var a=config.getAsJsonArray("mount");
                    preset=new FlashbackAircraftCamera.Preset("QA",a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble(),
                            config.get("yaw").getAsFloat(),config.get("pitch").getAsFloat());
                }
                long lock=(long)state.getClass().getMethod("acquireWrite").invoke(state);
                try {
                    Object scene=state.getClass().getMethod("getCurrentScene",long.class).invoke(state,lock);
                    for(Object track:(List<?>)scene.getClass().getField("keyframeTracks").get(scene))
                        for(Object frame:((Map<?,?>)track.getClass().getField("keyframesByTick").get(track)).values())
                            if(frame.getClass().getSimpleName().equals("TrackEntityKeyframe"))FlashbackAircraftCamera.preset(frame,preset);
                } finally {state.getClass().getMethod("release",long.class).invoke(state,lock);}
                state.getClass().getMethod("markDirty").invoke(state);
            }
            var visuals=state.getClass().getField("replayVisuals").get(state);
            if(config.has("dayTime")) {
                var field=visuals.getClass().getField("overrideTimeOfDay");
                if(field.getType()==long.class)field.setLong(visuals,config.get("dayTime").getAsLong());
                else field.setInt(visuals,config.get("dayTime").getAsInt());
            }
            visuals.getClass().getField("overrideFov").setBoolean(visuals,true);
            visuals.getClass().getField("overrideFovAmount").setFloat(visuals,config.has("fov")?config.get("fov").getAsFloat():75);
            visuals.getClass().getField("cameraPath").setBoolean(visuals,false);
            mc.options.hideGui=!config.has("ui")||!config.get("ui").getAsBoolean();mc.options.pauseOnLostFocus=false;
            openEditor=config.has("ui")&&config.get("ui").getAsBoolean();
            editTick=config.has("editTick")?config.get("editTick").getAsInt():0;
            if(openEditor && config.has("seconds"))
                requestedOptions=new CameraMove.Options(config.get("seconds").getAsInt(),
                        config.has("mirror")&&config.get("mirror").getAsBoolean(),
                        config.has("reverse")&&config.get("reverse").getAsBoolean());
            if(config.has("gain"))CabinScreen.set(config.get("gain").getAsInt(),
                    !config.has("heading")||config.get("heading").getAsBoolean());
            requestedMove=openEditor&&config.has("move")?CameraMove.valueOf(config.get("move").getAsString()):null;
            requestedEvent=openEditor&&config.has("event")?ReplayCameraEvents.Kind.valueOf(config.get("event").getAsString()):null;
            requestedGroup=openEditor&&config.has("multi")?config.get("multi").getAsString():null;
            if(config.has("tick"))server.getClass().getMethod("goToReplayTick",int.class).invoke(server,config.get("tick").getAsInt());
            if(config.has("dropReplayPilot")&&config.get("dropReplayPilot").getAsBoolean()) {
                for(var entity:mc.level.entitiesForRendering())if(entity instanceof J35AEntity plane)
                    for(var passenger:List.copyOf(plane.getPassengers()))if(passenger!=mc.player) {
                        passenger.stopRiding();passenger.remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                    }
            }
            ((java.util.concurrent.atomic.AtomicBoolean)server.getClass().getField("forceApplyKeyframes").get(server)).set(true);
            server.getClass().getField("replayPaused").setBoolean(server,!config.has("play")||!config.get("play").getAsBoolean());
            if(config.has("rate"))server.getClass().getMethod("setDesiredTickRate",float.class,boolean.class).invoke(server,config.get("rate").getAsFloat(),true);
            if(config.has("camera")) {
                var a=config.getAsJsonArray("camera");
                mc.player.setPos(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
                mc.player.setYRot(a.get(3).getAsFloat());mc.player.setXRot(a.get(4).getAsFloat());
                mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot(
                    mc.player.getX(),mc.player.getY(),mc.player.getZ(),mc.player.getYRot(),mc.player.getXRot(),false));
            }
            if(config.has("shot")){shot=config.get("shot").getAsString().replaceAll("[^a-zA-Z0-9_-]","_");shotDelay=50;}
            videoSeconds=config.has("video")?config.get("video").getAsInt():0;
            if(config.has("export")) {
                String name=config.get("export").getAsString().replaceAll("[^a-zA-Z0-9_-]","_");
                Path directory=OUT.resolve(name).toAbsolutePath();Files.createDirectories(directory);
                Class<?> settings=Class.forName("com.moulberry.flashback.exporting.ExportSettings");
                Object options=settings.getConstructors()[0].newInstance(name,state.getClass().getMethod("copy").invoke(state),
                        mc.player.position(),mc.player.getYRot(),mc.player.getXRot(),1280,720,
                        config.has("start")?config.get("start").getAsInt():0,config.has("end")?config.get("end").getAsInt():160,
                        config.has("fps")?config.get("fps").getAsDouble():30.0,true,
                        enumValue("VideoContainer","PNG_SEQUENCE"),enumValue("VideoCodec","H264"),"libx264",12000000,
                        false,false,true,false,false,enumValue("AudioCodec","AAC"),directory,"%06d.png");
                Class<?> job=Class.forName("com.moulberry.flashback.exporting.ExportJob");
                Class.forName("com.moulberry.flashback.Flashback").getField("EXPORT_JOB").set(null,job.getConstructor(settings).newInstance(options));
            }
            System.out.println("J35A_FLASHBACK_QA "+config);
        } catch(Exception e){e.printStackTrace();}
    }
    private static Object enumValue(String name,String constant)throws Exception {
        return Class.forName("com.moulberry.flashback.combo_options."+name).getField(constant).get(null);
    }
    /** Trigger the same one-shot button path inside Flashback's own timeline render and lock. */
    private static CameraMove.Options requestedOptions;
    public static CameraMove.Options takeOptions() {
        if(!ENABLED)return null;
        var result=requestedOptions;
        requestedOptions=null;
        return result;
    }
    public static boolean takeGroup(String group,int selected) {
        if (!ENABLED || !group.equals(requestedGroup) || editTick!=selected) return false;
        requestedGroup=null;
        return true;
    }
    public static boolean takeEvent(ReplayCameraEvents.Kind event, int selected) {
        if (!ENABLED || requestedEvent!=event || editTick!=selected) return false;
        requestedEvent=null;
        return true;
    }
    public static boolean takeMove(CameraMove move, int start) {
        if (!ENABLED || requestedMove != move || editTick != start) return false;
        requestedMove=null;
        return true;
    }
    public static void editorUi() {
        if(!ENABLED||!openEditor)return;openEditor=false;
        try {
            Class<?> timeline=Class.forName("com.moulberry.flashback.editor.ui.windows.TimelineWindow");
            var sceneField=timeline.getDeclaredField("editorScene");sceneField.setAccessible(true);var scene=sceneField.get(null);
            var track=((List<?>)scene.getClass().getField("keyframeTracks").get(scene)).getFirst();
            var type=track.getClass().getField("keyframeType").get(track);
            var selected=Class.forName("com.moulberry.flashback.editor.SelectedKeyframes").getConstructors()[0]
                    .newInstance(type,0,new it.unimi.dsi.fastutil.ints.IntOpenHashSet(new int[]{editTick}));
            var listField=timeline.getDeclaredField("selectedKeyframesList");listField.setAccessible(true);
            @SuppressWarnings("unchecked") List<Object> list=(List<Object>)listField.get(null);list.clear();list.add(selected);
            for(String field:List.of("editingKeyframeTrack","editingKeyframeTick")) {
                var f=timeline.getDeclaredField(field);f.setAccessible(true);f.setInt(null,field.equals("editingKeyframeTick")?editTick:0);
            }
            Class.forName("imgui.moulberry90.ImGui").getMethod("openPopup",String.class).invoke(null,"##KeyframePopup");
        }catch(Exception e){e.printStackTrace();}
    }
    public static void frame() {
        if(!ENABLED||server==null)return;
        com.example.j35a.client.model.AircraftRenderAudit.count("frames",1);
        try {
            Minecraft mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
            J35AEntity plane=null;
            for(var e:mc.level.entitiesForRendering())if(e instanceof J35AEntity p){plane=p;break;}
            if(poseAudit)for(var e:mc.level.entitiesForRendering())if(e instanceof J35AEntity p)
                writePose("client",((Number)server.getClass().getMethod("getPartialReplayTick").invoke(server)).doubleValue(),
                        p,FlashbackAircraftCamera.renderPartial(mc,p));
            if(shotDelay>0&&--shotDelay==0) {
                if(shot!=null) {
                    if(mc.options.hideGui)try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(OUT.resolve(shot+".png"));}
                    else captureUi(mc,OUT.resolve(shot+".png"));
                }
                if(videoSeconds>0){PreviewRecorder.start(shot,videoSeconds);videoSeconds=0;}
            }
            if(!poseAudit||++count%12!=0)return;
            if(plane==null) {
                if(count%120==0)System.out.println("J35A_FLASHBACK_NO_PLANE tick="+server.getClass().getMethod("getReplayTick").invoke(server)
                    +" entities="+java.util.stream.StreamSupport.stream(mc.level.entitiesForRendering().spliterator(),false)
                    .map(e->e.getType()+":"+e.getUUID()).toList()+" screen="+mc.screen);
                return;
            }
            float partial=FlashbackAircraftCamera.renderPartial(mc,plane);
            var origin=plane.getModelOrigin(partial);var camera=mc.gameRenderer.getMainCamera();
            var rotation=(Quaternionf)Class.forName("com.moulberry.flashback.visuals.CameraRotation")
                    .getMethod("modifyViewQuaternion",Quaternionf.class).invoke(null,camera.rotation());
            Quaterniond inverse=new Quaterniond(plane.getAttitude(partial)).normalize().conjugate();
            Vector3d localPosition=inverse.transform(new Vector3d(camera.getPosition().x-origin.x,camera.getPosition().y-origin.y,camera.getPosition().z-origin.z));
            Quaterniond localRotation=new Quaterniond(inverse).mul(new Quaterniond(rotation)).normalize();
            var q=plane.getAttitude(partial);
            String line=String.format(java.util.Locale.ROOT,"%.5f,%d,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f,%.7f%n",
                    ((Number)server.getClass().getMethod("getPartialReplayTick").invoke(server)).doubleValue(),
                    java.util.Arrays.asList(FlashbackAircraftCamera.PRESETS).indexOf(preset),
                    localPosition.x,localPosition.y,localPosition.z,localRotation.x,localRotation.y,localRotation.z,localRotation.w,q.x,q.y,q.z,q.w);
            Files.writeString(OUT.resolve("frames.csv"),line,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }catch(Exception e){e.printStackTrace();}
    }
    /** Runs in Flashback's export loop, which bypasses the normal render tail. */
    public static void exportFrame() {
        if(!ENABLED||server==null)return;
        try {
            Minecraft mc=Minecraft.getInstance();if(mc.level==null)return;
            double tick=((Number)server.getClass().getMethod("getPartialReplayTick").invoke(server)).doubleValue();
            for(var e:mc.level.entitiesForRendering())if(e instanceof J35AEntity plane)
                writePose("export",tick,plane,FlashbackAircraftCamera.renderPartial(mc,plane));
        }catch(Exception e){e.printStackTrace();}
    }
    private static synchronized void writePose(String side,double tick,J35AEntity plane,float partial)throws Exception {
        Files.createDirectories(OUT);
        var q=plane.getAttitude(partial);var synced=plane.getSyncedAttitude();var p=plane.getPosition(partial);
        JsonObject sample=new JsonObject();sample.addProperty("label",sampleLabel);sample.addProperty("side",side);
        sample.addProperty("tick",tick);sample.addProperty("id",plane.getId());sample.addProperty("uuid",plane.getUUID().toString());
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        var eye=camera.getPosition();
        sample.addProperty("cameraX",eye.x);sample.addProperty("cameraY",eye.y);sample.addProperty("cameraZ",eye.z);
        sample.addProperty("modelY",plane.getModelOrigin(partial).y);
        var look=camera.getLookVector();
        sample.addProperty("lookX",look.x());sample.addProperty("lookY",look.y());sample.addProperty("lookZ",look.z());
        sample.addProperty("x",p.x);sample.addProperty("y",p.y);sample.addProperty("z",p.z);
        sample.addProperty("qx",q.x);sample.addProperty("qy",q.y);sample.addProperty("qz",q.z);sample.addProperty("qw",q.w);
        sample.addProperty("sx",synced.x);sample.addProperty("sy",synced.y);sample.addProperty("sz",synced.z);sample.addProperty("sw",synced.w);
        sample.addProperty("yaw",plane.getYRot());sample.addProperty("frozen",plane.level().tickRateManager().isFrozen());
        sample.addProperty("gear",plane.gearProgress(partial));sample.addProperty("recordedGearDown",plane.isGearDown());
        sample.addProperty("cabinPhase",plane.cabinPhase());sample.addProperty("canopy",plane.canopyProgress(partial));sample.addProperty("canopyOpen",plane.isCanopyOpen());
        sample.addProperty("animationRecorded",plane.hasRecordedAnimation());
        sample.addProperty("elevatorSurface",plane.elevatorSurface(partial));
        sample.addProperty("aileronSurface",plane.aileronSurface(partial));sample.addProperty("rudderSurface",plane.rudderSurface(partial));
        sample.addProperty("elevatorTarget",plane.isParked()?0:plane.elevator());
        sample.addProperty("aileronTarget",plane.isParked()?0:plane.aileron());sample.addProperty("rudderTarget",plane.isParked()?0:plane.rudder());
        sample.addProperty("lightMode",plane.lightMode());sample.addProperty("navLight",plane.lights(partial).navigation());sample.addProperty("landingLight",plane.lights(partial).landing());
        com.example.j35a.client.renderer.FlightEffectRenderer.appendAudit(sample,plane,partial);
        var mechanics=plane.mechanicalPose(partial);
        sample.addProperty("mechanicsRecorded",plane.hasRecordedMechanics());
        var axes=plane.cockpitAxes(partial);var readout=plane.flightReadout(partial);
        sample.addProperty("cockpitRecorded",plane.hasRecordedCockpit());sample.addProperty("pilotPresent",plane.hasVisualPilot());
        var pilotLook=plane.pilotLook(partial);sample.addProperty("pilotYaw",pilotLook.x);sample.addProperty("pilotPitch",pilotLook.y);
        sample.addProperty("pilotLookRecorded",plane.hasRecordedPilotLook());
        var appearance=plane.pilotAppearance();sample.addProperty("pilotSkinSaved",appearance.hasPixels());
        sample.addProperty("pilotSkinHash",appearance.digest());sample.addProperty("pilotSkinSlim",appearance.slim());
        sample.addProperty("pilotLayers",appearance.layers());sample.addProperty("passengers",plane.getPassengers().size());
        if(appearance.present())sample.addProperty("pilotIdentity",appearance.id().toString());
        sample.addProperty("stickPitch",axes.x);sample.addProperty("stickRoll",axes.y);sample.addProperty("cockpitRudder",axes.z);
        sample.addProperty("cockpitPower",plane.cockpitPower(partial));
        sample.addProperty("readSpeed",readout.x);sample.addProperty("readAltitude",readout.y);sample.addProperty("readClimb",readout.z);
        sample.addProperty("wheelPort",mechanics.turns().x);sample.addProperty("wheelStarboard",mechanics.turns().y);sample.addProperty("wheelNose",mechanics.turns().z);
        sample.addProperty("noseSteering",mechanics.steering());sample.addProperty("suspension",mechanics.compression());sample.addProperty("nozzleOpening",mechanics.nozzle());
        if(plane.level().isClientSide) {
            sample.addProperty("gearTimelineReady",com.example.j35a.client.compat.FlashbackGearTimeline.ready());
            double frameTick=com.example.j35a.client.compat.FlashbackGearOverride.frameTick();
            if(Double.isFinite(frameTick))sample.addProperty("gearTick",frameTick);
        }
        Files.writeString(OUT.resolve("poses.jsonl"),sample+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private static void captureUi(Minecraft mc,Path path)throws Exception {
        int[] width={0},height={0};
        org.lwjgl.glfw.GLFW.glfwGetFramebufferSize(mc.getWindow().getWindow(),width,height);
        int w=width[0],h=height[0];
        int previous=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
        var pixels=org.lwjgl.BufferUtils.createByteBuffer(w*h*4);
        org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,0);
        int readBuffer=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_READ_BUFFER);
        org.lwjgl.opengl.GL11.glReadBuffer(org.lwjgl.opengl.GL11.GL_FRONT);
        org.lwjgl.opengl.GL11.glReadPixels(0,0,w,h,org.lwjgl.opengl.GL11.GL_RGBA,org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE,pixels);
        org.lwjgl.opengl.GL11.glReadBuffer(readBuffer);
        org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,previous);
        try(var image=new com.mojang.blaze3d.platform.NativeImage(w,h,false)) {
            pixels.order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)image.setPixelRGBA(x,h-1-y,pixels.getInt((y*w+x)*4));
            image.writeToFile(path);
        }
    }
}
