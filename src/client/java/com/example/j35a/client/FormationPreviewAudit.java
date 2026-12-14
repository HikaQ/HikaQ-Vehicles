package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.registry.ModEntities;
import com.example.j35a.client.renderer.FlightEffectRenderer;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/** Explicit QA-only scripted wingman; does not implement multiplayer or a formation autopilot. */
public final class FormationPreviewAudit {
    private static final Path CONTROL=Path.of("j35a-formation-qa.json"),OUT=Path.of("../artifacts/game");
    private static boolean enabled,follow=true,audit=true,record;
    private static int visible=2,ticks;
    private static long modified;
    private static UUID keep;
    private static J35AEntity wingman;
    private static Vec3 offset=new Vec3(18,4,-12);
    private FormationPreviewAudit() { }
    public static void register() {
        if(!Boolean.getBoolean("j35a.preview")||!Boolean.getBoolean("j35a.formationQa"))return;
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toString().contains("J35A-Filming"))return;
            if(!enabled) {if(wingman!=null){wingman.discard();wingman=null;}return;}
            for(var player:server.getPlayerList().getPlayers())if(player.getVehicle() instanceof J35AEntity leader) {
                if(wingman==null||wingman.isRemoved()||wingman.level()!=leader.level()) {
                    wingman=ModEntities.J35A.create(server.overworld());
                    wingman.setPos(leader.position().add(offset));
                    wingman.setAttitude(leader.getAttitude(1));
                    wingman.setParked(false);wingman.setGearDown(false);wingman.setCanopyOpen(false);
                    server.overworld().addFreshEntity(wingman);
                    System.out.println("J35A_FORMATION_QA leader="+leader.getUUID()+" wingman="+wingman.getUUID());
                }
                if(follow) {
                    // Capture actual separate entity packets and client histories. This visual test
                    // target follows the leader in world space; it is not a second pilot simulation.
                    wingman.setPos(leader.position().add(offset));
                    wingman.setAttitude(leader.getAttitude(1));
                    wingman.setDeltaMovement(leader.getDeltaMovement());
                    wingman.setThrottle(leader.getThrottle());wingman.setAfterburner(leader.isAfterburner());
                    wingman.setGearDown(leader.isGearDown());wingman.setParked(leader.isParked());
                }
                break;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(FormationPreviewAudit::tick);
    }
    private static void tick(Minecraft mc) {
        if(mc.level==null||mc.player==null)return;
        try {
            if(Files.exists(CONTROL)) {
                long stamp=Files.getLastModifiedTime(CONTROL).toMillis();
                if(stamp!=modified) {
                    var c=JsonParser.parseString(Files.readString(CONTROL)).getAsJsonObject();modified=stamp;
                    if(c.has("visible"))visible=c.get("visible").getAsInt();
                    if(c.has("keep"))keep=UUID.fromString(c.get("keep").getAsString());
                    if(c.has("audit"))audit=c.get("audit").getAsBoolean();
                    if(c.has("record"))record=c.get("record").getAsBoolean();
                    var server=mc.getSingleplayerServer();
                    if(server!=null&&server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toString().contains("J35A-Filming"))server.execute(()->{
                        if(c.has("enabled"))enabled=c.get("enabled").getAsBoolean();
                        if(c.has("follow"))follow=c.get("follow").getAsBoolean();
                        if(c.has("offset")){var v=c.getAsJsonArray("offset");offset=new Vec3(v.get(0).getAsDouble(),v.get(1).getAsDouble(),v.get(2).getAsDouble());}
                        if(c.has("levelWingman")&&wingman!=null){wingman.setAttitude(new org.joml.Quaternionf());wingman.setDeltaMovement(new Vec3(0,0,2));wingman.setThrottle(70);wingman.setAfterburner(false);}
                    });
                }
            }
            if(visible==1&&keep!=null) {
                var remove=new java.util.ArrayList<J35AEntity>();
                for(var e:mc.level.entitiesForRendering())if(e instanceof J35AEntity p&&!p.getUUID().equals(keep))remove.add(p);
                remove.forEach(J35AEntity::discard);
            }
            if(++ticks%10!=0||!audit)return;
            var sample=new JsonObject();var planes=new JsonArray();
            for(var e:mc.level.entitiesForRendering())if(e instanceof J35AEntity p&&!p.isRemoved()) {
                var s=new JsonObject();s.addProperty("uuid",p.getUUID().toString());s.addProperty("id",p.getId());
                s.addProperty("x",p.getX());s.addProperty("y",p.getY());s.addProperty("z",p.getZ());
                s.addProperty("parked",p.isParked());s.addProperty("afterburner",p.isAfterburner());
                FlightEffectRenderer.appendAudit(s,p,1);planes.add(s);
            }
            sample.addProperty("clientTick",ticks);sample.addProperty("count",planes.size());
            sample.addProperty("stateCount",AircraftEffects.states().size());sample.add("planes",planes);
            Files.createDirectories(OUT);Files.writeString(OUT.resolve("formation.json"),sample.toString());
            if(record)Files.writeString(OUT.resolve("formation-live.jsonl"),sample+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }catch(Exception error){throw new IllegalStateException("Formation QA failed",error);}
    }
}
