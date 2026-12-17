package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.FlightController;
import com.example.j35a.registry.ModEntities;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in development harness, inert in normal installations. Operates only in the isolated QA save. */
public final class J35APreviewHarness {
    private static int ticks, captureDelay;
    private static boolean setup;
    private static long modified;
    private static String shot = "initial.png";
    public static FlightController.Input controls = FlightController.Input.NONE;
    private static int controlTicks;
    private static boolean keepScreenForShot;
    private static volatile String recordFile;
    private static final Path CONTROL = Path.of("j35a-preview.json");
    public static void register() {
        if (!Boolean.getBoolean("j35a.preview")) return;
        FormationPreviewAudit.register();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            mc.options.pauseOnLostFocus = false;
            mc.mouseHandler.releaseMouse();
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
        });
        ClientTickEvents.END_CLIENT_TICK.register(J35APreviewHarness::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toString().contains("J35A-Filming")) return;
            for (var player : server.getPlayerList().getPlayers()) if (player.getVehicle() instanceof J35AEntity a) {
                var q = a.getAttitude(1); var v = a.getDeltaMovement();
                String line = String.format(java.util.Locale.ROOT, "%d,%.5f,%.5f,%.5f,%.6f,%.6f,%.6f,%.7f,%.7f,%.7f,%.7f,%d,%s,%s,%s%n",
                        server.getTickCount(),a.getX(),a.getY(),a.getZ(),v.x,v.y,v.z,q.x,q.y,q.z,q.w,a.getThrottle(),a.isGearDown(),a.onGround(),a.isParked());
                try {
                    Path dir=Path.of("../artifacts/game"); Files.createDirectories(dir);
                    if (server.getTickCount()%10==0) Files.writeString(dir.resolve("telemetry.csv"),line);
                    if (recordFile != null) Files.writeString(dir.resolve(recordFile+".csv"),line,java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
                    if (recordFile != null) {
                        var s=new JsonObject();s.addProperty("tick",server.getTickCount());s.addProperty("worldTime",a.level().getGameTime());
                        s.addProperty("cabinPhase",a.cabinPhase());s.addProperty("canopyOpen",a.isCanopyOpen());s.addProperty("canopy",a.canopyProgress(1));
                        s.addProperty("bay",a.bayAngle(1));s.addProperty("stores",a.missiles());s.addProperty("rack",a.releaseHeight(1));
                        s.addProperty("projectiles",player.serverLevel().getEntities(ModEntities.MISSILE,m -> true).size());
                        s.addProperty("gear",a.gearProgress(1));s.addProperty("elevatorSurface",a.elevatorSurface(1));
                        s.addProperty("aileronSurface",a.aileronSurface(1));s.addProperty("rudderSurface",a.rudderSurface(1));
                        Files.writeString(dir.resolve(recordFile+"-server.jsonl"),s+"\n",java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
                    }
                } catch (Exception ex) { System.err.println("J35A telemetry: "+ex); }
            }
        });
    }
    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        if (!mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toString().contains("J35A-Filming")) return;
        ticks++;
        if (controlTicks > 0 && --controlTicks == 0) controls = FlightController.Input.NONE;
        mc.options.pauseOnLostFocus = false;
        if (!setup && ticks > 40) {
            setup = true;
            mc.getSingleplayerServer().execute(() -> {
                var server = mc.getSingleplayerServer(); var level = server.overworld();
                level.getEntities(ModEntities.J35A, e -> true).forEach(net.minecraft.world.entity.Entity::discard);
                level.setDayTime(6000); level.setWeatherParameters(0, 1000000, false, false);
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0) - 1;
                for (int x = -18; x <= 18; x++) for (int z = -60; z <= 400; z++) {
                    var block = (Math.abs(x) == 16 || Math.abs(x) <= 0 && Math.floorMod(z, 20) < 10) ? Blocks.WHITE_CONCRETE : Blocks.GRAY_CONCRETE;
                    level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), 2);
                }
                // A simple original airshow apron; all edits remain inside this isolated save.
                for (int x = 19; x <= 100; x++) for (int z = -45; z <= 65; z++) {
                    var block = x == 58 && z > -7 ? Blocks.YELLOW_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE;
                    level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), 2);
                }
                for (int x = 42; x <= 96; x++) for (int z = -42; z <= -12; z++) for (int h = 1; h <= 13; h++) {
                    if (h == 13 || z == -42 || x == 42 || x == 96) {
                        var block = h == 13 ? Blocks.GRAY_CONCRETE : h >= 8 && h <= 10 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.WHITE_CONCRETE;
                        level.setBlock(new BlockPos(x, y+h, z), block.defaultBlockState(), 2);
                    }
                }
                for (int z = -40; z <= 380; z += 20) for (int s : new int[]{-1, 1})
                    level.setBlock(new BlockPos(s*18, y, z), Blocks.SEA_LANTERN.defaultBlockState(), 2);
                for (int z : new int[]{-42, 370}) for (int x = -12; x <= 12; x += 4) for (int dz = 0; dz < 8; dz++)
                    level.setBlock(new BlockPos(x, y, z+dz), Blocks.WHITE_CONCRETE.defaultBlockState(), 2);
                level.setDefaultSpawnPos(new BlockPos(25, y+1, 8), 90);
                var p = server.getPlayerList().getPlayer(mc.player.getUUID());
                if (p == null) return;
                p.setGameMode(GameType.CREATIVE); p.teleportTo(0, y + 4, -12);
                J35AEntity plane = ModEntities.J35A.create(level);
                plane.moveTo(0, y + 1, 0, 0, 0); level.addFreshEntity(plane); p.startRiding(plane, true);
                System.out.println("J35A_PREVIEW_READY ground=" + (y + 1));
            });
        }
        if (ticks == 180 && mc.player.getVehicle() instanceof J35AEntity) {
            J35AChaseCamera.mode = 2; J35AChaseCamera.resetLook();
            J35AChaseCamera.previewYaw = 140f; J35AChaseCamera.previewPitch = 20f; mc.options.hideGui = true;
            captureDelay = 40;
        }
        try {
            if (ticks % 10 == 0 && mc.player.getVehicle() instanceof J35AEntity a) {
                var state = new JsonObject();
                state.addProperty("gearDown", a.isGearDown()); state.addProperty("gearProgress", a.gearProgress(1));
                state.addProperty("cabinPhase",a.cabinPhase());state.addProperty("canopyOpen",a.isCanopyOpen());state.addProperty("canopy",a.canopyProgress(1));
                state.addProperty("animationRecorded",a.hasRecordedAnimation());
                state.addProperty("throttle", a.getThrottle()); state.addProperty("parked", a.isParked());
                state.addProperty("bay",a.bayAngle(1));state.addProperty("stores",a.missiles());state.addProperty("rack",a.releaseHeight(1));
                state.addProperty("lightMode",a.lightMode());state.addProperty("navLight",a.lights(1).navigation());state.addProperty("landingLight",a.lights(1).landing());
                state.addProperty("afterburner", a.isAfterburner());
                state.addProperty("grounded", a.onGround());
                com.example.j35a.client.renderer.RainRenderer.audit(state,a,1);
                com.example.j35a.client.model.HeatHazeRenderer.audit(state,a,1);
                state.addProperty("effectsPreset", AircraftEffects.preset().name());
                var fx = AircraftEffects.state(a);
                state.addProperty("visualBurner", fx == null ? 0 : fx.burner);
                state.addProperty("visualHeat", fx == null ? 0 : fx.heat);
                state.addProperty("visualTrail", fx == null ? 0 : fx.vapor);
                state.addProperty("visualCloud", fx == null ? 0 : fx.cloud);
                state.addProperty("fxTouchdownAge", fx == null || fx.touchdown == null ? -1 :
                        AircraftEffects.ticks() - fx.touchdown.tick());
                state.addProperty("trailSamples", fx == null ? 0 : fx.trail.size());
                state.addProperty("visualAOA", fx == null ? 0 : fx.aoa);
                state.addProperty("visualTurn", fx == null ? 0 : fx.liftTurn);
                state.addProperty("vx", a.getDeltaMovement().x);
                state.addProperty("vy", a.getDeltaMovement().y);
                state.addProperty("vz", a.getDeltaMovement().z);
                state.addProperty("elevator", a.elevator()); state.addProperty("rudder", a.rudder());
                state.addProperty("aileron", a.aileron());
                state.addProperty("elevatorSurface", a.elevatorSurface(1));
                state.addProperty("aileronSurface", a.aileronSurface(1));
                state.addProperty("rudderSurface", a.rudderSurface(1));
                var mechanical=a.mechanicalPose(1);
                state.addProperty("mechanicsRecorded",a.hasRecordedMechanics());
                var axes=a.cockpitAxes(1);var readout=a.flightReadout(1);
                state.addProperty("cockpitRecorded",a.hasRecordedCockpit());state.addProperty("pilotPresent",a.hasVisualPilot());
                var pilotLook=a.pilotLook(1);state.addProperty("pilotYaw",pilotLook.x);state.addProperty("pilotPitch",pilotLook.y);
                state.addProperty("pilotLookRecorded",a.hasRecordedPilotLook());
                var appearance=a.pilotAppearance();state.addProperty("pilotSkinSaved",appearance.hasPixels());
                state.addProperty("pilotSkinHash",appearance.digest());state.addProperty("pilotSkinSlim",appearance.slim());
                state.addProperty("pilotLayers",appearance.layers());state.addProperty("glazingCompatibility",com.example.j35a.client.model.ShaderGlazing.deferredTransparency());
                state.addProperty("stickPitch",axes.x);state.addProperty("stickRoll",axes.y);state.addProperty("cockpitPower",a.cockpitPower(1));
                state.addProperty("readSpeed",readout.x);state.addProperty("readAltitude",readout.y);state.addProperty("readClimb",readout.z);
                state.addProperty("wheelPort",mechanical.turns().x);state.addProperty("wheelStarboard",mechanical.turns().y);state.addProperty("wheelNose",mechanical.turns().z);
                state.addProperty("noseSteering",mechanical.steering());state.addProperty("suspension",mechanical.compression());state.addProperty("nozzleOpening",mechanical.nozzle());
                state.addProperty("fps", mc.getFps());
                state.addProperty("clientTick", ticks); state.addProperty("entityTick", a.tickCount);
                state.addProperty("entityId", a.getId()); state.addProperty("removed", a.isRemoved());
                state.addProperty("tracked", mc.level.getEntity(a.getId()) == a);
                state.addProperty("chunkLoaded", mc.level.getChunkSource().hasChunk(a.chunkPosition().x, a.chunkPosition().z));
                state.addProperty("x", a.getX()); state.addProperty("y", a.getY()); state.addProperty("z", a.getZ());
                state.addProperty("playerX", mc.player.getX()); state.addProperty("playerY", mc.player.getY()); state.addProperty("playerZ", mc.player.getZ());
                var attitude = a.getAttitude(1);
                state.addProperty("qx", attitude.x); state.addProperty("qy", attitude.y); state.addProperty("qz", attitude.z); state.addProperty("qw", attitude.w);
                Files.createDirectories(Path.of("../artifacts/game"));
                Files.writeString(Path.of("../artifacts/game/systems.json"), state.toString());
                if (recordFile != null) Files.writeString(Path.of("../artifacts/game", recordFile + "-client.jsonl"),
                        state + System.lineSeparator(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            }
            if (ticks % 2 == 0 && Files.isRegularFile(CONTROL)) {
                long time = Files.getLastModifiedTime(CONTROL).toMillis();
                if (time != modified) { modified = time; apply(mc, JsonParser.parseString(Files.readString(CONTROL)).getAsJsonObject()); }
            }
            if (captureDelay > 0 && --captureDelay == 0) {
                if (!keepScreenForShot) mc.setScreen(null);
                Files.createDirectories(Path.of("../artifacts/game/screenshots"));
                var camera = mc.gameRenderer.getMainCamera();
                System.out.println("J35A_CAMERA pos=" + camera.getPosition() + " yaw=" + camera.getYRot() + " pitch=" + camera.getXRot()
                        + " look=" + J35AChaseCamera.lookYaw + "," + J35AChaseCamera.lookPitch + " fps=" + mc.getFps() + " plane=" + (mc.player.getVehicle() == null ? "none" : mc.player.getVehicle().position()));
                Screenshot.grab(Path.of("../artifacts/game").toFile(), shot, mc.getMainRenderTarget(), message -> System.out.println("J35A_SCREENSHOT " + message.getString()));
            }
        } catch (Exception ex) { System.err.println("J35A preview: " + ex); }
    }
    private static void apply(Minecraft mc, JsonObject cmd) {
        for (String name : new String[]{"j35aMissiles","j35aMissileTerrainDamage"})
            if (cmd.has(name)) mc.player.connection.sendCommand("gamerule "+name+" "+cmd.get(name).getAsBoolean());
        if (cmd.has("bayAudit")) mc.getSingleplayerServer().execute(() -> {
            var server=mc.getSingleplayerServer();
            var level=server.overworld();
            var player=server.getPlayerList().getPlayer(mc.player.getUUID());
            if (player==null || !(player.getVehicle() instanceof J35AEntity plane)) return;
            var tag=plane.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            var copy=ModEntities.J35A.create(level);
            copy.load(tag);
            int holes=0;
            int y=cmd.get("bayAudit").getAsInt()-1;
            for (int x=-6;x<=6;x++) for (int z=0;z<=90;z++)
                if (level.getBlockState(new BlockPos(x,y,z)).isAir()) holes++;
            System.out.println("J35A_BAY enabled="+level.getGameRules().getBoolean(com.example.j35a.registry.MissileRules.ENABLED)
                    +" terrain="+level.getGameRules().getBoolean(com.example.j35a.registry.MissileRules.TERRAIN)
                    +" holes="+holes+" ammo="+plane.missiles()+" restored="+copy.missiles()+" angle="+copy.bayAngle(1));
        });
        if(cmd.has("legacyProgramScopes"))System.setProperty("j35a.legacyProgramScopes",cmd.get("legacyProgramScopes").getAsString());
        if(cmd.has("legacyGlazing"))System.setProperty("j35a.legacyGlazing",cmd.get("legacyGlazing").getAsString());
        if(cmd.has("verifyGlazing"))com.example.j35a.client.model.GlazingUploadAudit.request(cmd.get("verifyGlazing").getAsString());
        if(cmd.has("renderAudit"))com.example.j35a.client.model.AircraftRenderAudit.configure(cmd.get("renderAudit").getAsBoolean(),
                cmd.has("label")?cmd.get("label").getAsString():"glazing");
        if(cmd.has("lightAudit"))mc.getSingleplayerServer().execute(()->{
            var world=mc.getSingleplayerServer().overworld();var result=new JsonObject();
            var planes=world.getEntities(ModEntities.J35A,e->true);
            if(planes.isEmpty())return;
            var plane=planes.getFirst();var saved=new net.minecraft.nbt.CompoundTag();plane.saveWithoutId(saved);
            var copy=ModEntities.J35A.create(world);copy.load(saved);
            result.addProperty("liveMode",plane.lightMode());result.addProperty("savedMode",saved.getByte("LightMode"));
            result.addProperty("loadedMode",copy.lightMode());
            saved.remove("LightMode");copy.load(saved);result.addProperty("legacyMode",copy.lightMode());
            try {Files.writeString(Path.of("../artifacts/game/light-audit.json"),result.toString());}
            catch(Exception error){System.err.println("J35A light audit: "+error);}
        });
        if(cmd.has("observer"))mc.getSingleplayerServer().execute(()->{
            var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if(p==null||!p.isSpectator())return;
            var a=cmd.getAsJsonArray("observer");
            p.connection.teleport(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble(),a.get(3).getAsFloat(),a.get(4).getAsFloat());
        });
        if(cmd.has("shader"))try {
            String pack=cmd.get("shader").getAsString();Class<?> iris=Class.forName("net.irisshaders.iris.Iris");
            Object config=iris.getMethod("getIrisConfig").invoke(null);
            config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,!pack.equals("off"));
            if(!pack.equals("off"))config.getClass().getMethod("setShaderPackName",String.class).invoke(config,pack);
            config.getClass().getMethod("save").invoke(config);iris.getMethod("reload").invoke(null);
        }catch(ReflectiveOperationException error){throw new IllegalStateException("QA shader switch failed",error);}
        if(cmd.has("pilotMask")) {
            int mask=cmd.get("pilotMask").getAsInt();
            for(var part:net.minecraft.world.entity.player.PlayerModelPart.values())mc.options.toggleModelPart(part,(mask&part.getMask())!=0);
            mc.options.broadcastOptions();
        }
        if(cmd.has("pilotLook")) {
            var angles=cmd.getAsJsonArray("pilotLook");
            J35APilotLook.previewLook=new org.joml.Vector3f(angles.get(0).getAsFloat(),angles.get(1).getAsFloat(),0);
        }
        if(cmd.has("pilotAudit"))PilotPreviewAudit.request=cmd.get("pilotAudit").getAsString().replaceAll("[^a-zA-Z0-9_-]", "_");
        if(cmd.has("animationAudit"))mc.getSingleplayerServer().execute(()->{
            var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if(p==null||!(p.getVehicle() instanceof J35AEntity a))return;
            var tag=new net.minecraft.nbt.CompoundTag();a.saveWithoutId(tag);
            J35AEntity loaded=ModEntities.J35A.create(a.level());loaded.load(tag);
            var report=new JsonObject();report.addProperty("savedCanopy",tag.getFloat("AnimationCanopy"));
            report.addProperty("loadedCanopy",loaded.canopyProgress(1));report.addProperty("recorded",loaded.hasRecordedAnimation());
            for(var name:new String[]{"X","Y","Z"})report.addProperty("savedSurface"+name,tag.getFloat("AnimationSurfaces"+name));
            report.addProperty("loadedSurfaceX",loaded.elevatorSurface(1));report.addProperty("loadedSurfaceY",loaded.aileronSurface(1));
            report.addProperty("loadedSurfaceZ",loaded.rudderSurface(1));
            try {Files.writeString(Path.of("../artifacts/game/animation-audit.json"),report.toString());}
            catch(Exception error){throw new IllegalStateException("Animation save/load audit failed",error);}
        });
        if(cmd.has("pilotSkin")) com.example.j35a.client.renderer.PlayerPilotRenderer.previewSkin=cmd.get("pilotSkin").getAsString();
        if(cmd.has("pilotLayers")) com.example.j35a.client.renderer.PlayerPilotRenderer.previewLayers=cmd.get("pilotLayers").getAsBoolean();
        if(cmd.has("pilotLegacy")) com.example.j35a.client.renderer.PlayerPilotRenderer.previewLegacy=cmd.get("pilotLegacy").getAsBoolean();
        if(cmd.has("pilotMounted")) mc.getSingleplayerServer().execute(()->{
            var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            var planes=mc.getSingleplayerServer().overworld().getEntities(ModEntities.J35A,e->true);
            if(p==null||planes.isEmpty())return;
            var plane=planes.getFirst();
            if(cmd.get("pilotMounted").getAsBoolean()) {p.setGameMode(GameType.CREATIVE);p.startRiding(plane,true);}
            else {
                p.stopRiding();p.setGameMode(GameType.SPECTATOR);
                var at=plane.modelToWorld(new Vec3(2.5,-.65,4.55),1);p.teleportTo(at.x,at.y,at.z);
                p.connection.teleport(at.x,at.y,at.z,90,8);
            }
        });
        if(cmd.has("recordReplay"))try {
            Class<?> flashback=Class.forName("com.moulberry.flashback.Flashback");
            boolean active=flashback.getField("RECORDER").get(null)!=null;
            if(cmd.get("recordReplay").getAsBoolean()&&!active)flashback.getMethod("startRecordingReplay").invoke(null);
            if(!cmd.get("recordReplay").getAsBoolean()&&active) {
                Object config=flashback.getMethod("getConfig").invoke(null);
                Object recording=config.getClass().getField("recordingControls").get(config);
                recording.getClass().getField("quicksave").setBoolean(recording,true);
                flashback.getMethod("finishRecordingReplay").invoke(null);
            }
        }catch(ReflectiveOperationException error){throw new IllegalStateException("QA recording failed",error);}
        if (!cmd.has("cabinButton")) mc.setScreen(null);
        if(cmd.has("cabinMenu") && mc.player.getVehicle() instanceof J35AEntity plane)mc.setScreen(new CabinScreen(plane));
        if(cmd.has("cabinButton") && mc.screen instanceof CabinScreen screen) {
            int index=cmd.get("cabinButton").getAsInt();
            if(index>=0 && index<screen.children().size() &&
                    screen.children().get(index) instanceof net.minecraft.client.gui.components.Button button && button.active)
                button.onPress();
        }
        if(cmd.has("rain")) mc.getSingleplayerServer().execute(()->{
            float rain=cmd.get("rain").getAsFloat();
            var level=mc.getSingleplayerServer().overworld();
            level.setWeatherParameters(rain>0?0:6000,6000,rain>0,rain>.9f);
            // Let vanilla ramp back to clear weather and send the level changes
            // to the client. Forcing both samples to zero can leave it raining there.
            if(rain>0) level.setRainLevel(rain);
            if(rain>.9f) level.setThunderLevel(rain);
        });
        if (cmd.has("tickRate")) mc.getSingleplayerServer().execute(()->mc.getSingleplayerServer().tickRateManager().setTickRate(cmd.get("tickRate").getAsFloat()));
        if (cmd.has("dismount")) mc.getSingleplayerServer().execute(()->{
            var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if(p!=null)p.stopRiding();
        });
        if (cmd.has("block")) mc.getSingleplayerServer().execute(()->{
            var b=cmd.getAsJsonArray("block");
            mc.getSingleplayerServer().overworld().setBlock(new BlockPos(b.get(0).getAsInt(),b.get(1).getAsInt(),b.get(2).getAsInt()),
                    (b.get(3).getAsBoolean()?Blocks.STONE:Blocks.AIR).defaultBlockState(),3);
        });
        if (cmd.has("effects")) AircraftEffects.setPreset(AircraftEffects.Preset.valueOf(cmd.get("effects").getAsString().toUpperCase(java.util.Locale.ROOT)), false);
        if (cmd.has("keys")) for (var key : cmd.getAsJsonArray("keys"))
            net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(key.getAsInt()));
        // QA only. Simulate a held binding independently of the scripted flight controls.
        if (cmd.has("heldKeys")) for (var item : cmd.getAsJsonObject("heldKeys").entrySet())
            net.minecraft.client.KeyMapping.set(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM
                    .getOrCreate(Integer.parseInt(item.getKey())),item.getValue().getAsBoolean());
        if (cmd.has("record")) recordFile = cmd.get("record").getAsString().isBlank() ? null : cmd.get("record").getAsString().replaceAll("[^a-zA-Z0-9_-]", "_");
        if (cmd.has("exit") && cmd.get("exit").getAsBoolean()) { mc.stop(); return; }
        if (cmd.has("reload")) mc.reloadResourcePacks();
        if (cmd.has("resolution")) mc.getWindow().setWindowed(1600, 900);
        if (cmd.has("film")) PreviewRecorder.start(cmd.get("film").getAsString(), cmd.has("seconds") ? cmd.get("seconds").getAsInt() : 10);
        if (cmd.has("benchmark")) PreviewFrameProbe.start(cmd.get("benchmark").getAsString(),
                cmd.has("benchmarkSeconds") ? cmd.get("benchmarkSeconds").getAsInt() : 20);
        if (cmd.has("mode")) J35AChaseCamera.mode = cmd.get("mode").getAsInt();
        if (cmd.has("distance")) J35AChaseCamera.distance = cmd.get("distance").getAsFloat();
        if (cmd.has("target")) {
            var t = cmd.getAsJsonArray("target");
            J35AChaseCamera.previewTarget = new Vec3(t.get(0).getAsDouble(), t.get(1).getAsDouble(), t.get(2).getAsDouble());
        }
        if (cmd.has("yaw")) J35AChaseCamera.previewYaw = cmd.get("yaw").getAsFloat();
        if (cmd.has("pitch")) J35AChaseCamera.previewPitch = cmd.get("pitch").getAsFloat();
        if (J35AChaseCamera.previewYaw == null) J35AChaseCamera.previewYaw = 0f;
        if (J35AChaseCamera.previewPitch == null) J35AChaseCamera.previewPitch = 0f;
        if (cmd.has("controls")) {
            var c = cmd.getAsJsonArray("controls");
            controls = new FlightController.Input(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt(), c.get(3).getAsInt(), c.get(4).getAsBoolean());
            controlTicks = cmd.has("duration") ? cmd.get("duration").getAsInt() : 200;
        }
        if (cmd.has("gui")) mc.options.hideGui = !cmd.get("gui").getAsBoolean();
        if (cmd.has("shot")) {
            shot = cmd.get("shot").getAsString(); captureDelay = cmd.has("delay") ? cmd.get("delay").getAsInt() : 30;
            keepScreenForShot=cmd.has("keepScreen") && cmd.get("keepScreen").getAsBoolean();
        }
        if (cmd.has("pose") || cmd.has("gear") || cmd.has("canopy") || cmd.has("position") || cmd.has("parked")
                || cmd.has("throttle") || cmd.has("velocity") || cmd.has("smoke") || cmd.has("dayTime") || cmd.has("lights")) mc.getSingleplayerServer().execute(() -> {
            if (cmd.has("dayTime")) mc.getSingleplayerServer().overworld().setDayTime(cmd.get("dayTime").getAsLong());
            var p = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (p == null || !(p.getVehicle() instanceof J35AEntity a)) return;
            if (cmd.has("pose")) {
                var pose = cmd.getAsJsonArray("pose");
                a.setAttitude(new Quaternionf().rotationYXZ((float) Math.toRadians(-pose.get(0).getAsDouble()),
                        (float) Math.toRadians(pose.get(1).getAsDouble()), (float) Math.toRadians(pose.get(2).getAsDouble())));
            }
            if (cmd.has("gear")) a.setGearDown(cmd.get("gear").getAsBoolean());
            if (cmd.has("lights")) a.setLightMode(cmd.get("lights").getAsInt());
            if (cmd.has("canopy")) a.setCanopyOpen(cmd.get("canopy").getAsBoolean());
            if (cmd.has("smoke")) a.setSmoke(cmd.get("smoke").getAsInt());
            if (cmd.has("position")) {
                var pos = cmd.getAsJsonArray("position");
                a.setPos(pos.get(0).getAsDouble(), pos.get(1).getAsDouble(), pos.get(2).getAsDouble());
                // A QA warp must move the local rider too. Merely moving the server vehicle
                // can recreate it outside the client's loaded chunks, preventing interpolation
                // and rideTick from ever catching up. Normal flight does not use this path.
                Vec3 seat = a.modelToWorld(new Vec3(0, .4, 4.65), 1);
                p.teleportTo(seat.x, seat.y, seat.z);
            }
            if (cmd.has("velocity")) { var vel = cmd.getAsJsonArray("velocity"); a.setDeltaMovement(new Vec3(vel.get(0).getAsDouble(), vel.get(1).getAsDouble(), vel.get(2).getAsDouble())); }
            if (cmd.has("throttle")) a.setThrottle(cmd.get("throttle").getAsInt());
            if (cmd.has("parked")) a.setParked(cmd.get("parked").getAsBoolean());
        });
    }
}
