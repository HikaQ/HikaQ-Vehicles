package com.example.j35a.client.compat;

import com.example.j35a.client.FlightEntities;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.ReplayGearAnimation;
import com.example.j35a.visual.RecordedVisualTrack;
import com.example.j35a.visual.AircraftMechanics;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Optional, per-recording visual correction; does not rewrite packets or camera keyframes. */
public final class FlashbackGearOverride {
    private static List<ReplayGearAnimation> animations=List.of();
    private record Api(Method server,Method metadata,Field replayId,Method partialTick,
                       Field export,Method exporting,Method exportTick,Method settings,Method startTick) { }
    private static Api api;
    private static boolean unavailable;
    private static boolean enabled;
    private static Object previousServer;
    private static UUID replay;
    private static double tick=Double.NaN;
    private static boolean exporting;
    private FlashbackGearOverride() { }
    static List<ReplayGearAnimation> corrections(){return animations;}
    public static void register() {
        enabled=FabricLoader.getInstance().isModLoaded("flashback");if(!enabled)return;
        var path=FabricLoader.getInstance().getConfigDir().resolve("j35a-replay-gear.json");
        if(!Files.isRegularFile(path))return;
        try {
            var root=JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            if(root.get("schema").getAsInt()!=1)throw new IllegalArgumentException("Unknown gear edit schema");
            var entries=new ArrayList<ReplayGearAnimation>();
            for(var element:root.getAsJsonArray("retractions")) {
                var e=element.getAsJsonObject();
                entries.add(new ReplayGearAnimation(UUID.fromString(e.get("replay").getAsString()),
                        UUID.fromString(e.get("aircraft").getAsString()),e.get("startTick").getAsDouble(),
                        e.get("durationTicks").getAsDouble(),e.get("untilTick").getAsDouble()));
            }
            animations=List.copyOf(entries);
        }catch(Exception error){System.err.println("J35A replay gear config ignored: "+error);}
    }
    /** Called once before each rendered world frame, including shadow and export passes. */
    public static void prepareFrame() {
        tick=Double.NaN;
        exporting=false;
        if(!enabled||unavailable)return;
        try {
            if(api==null) {
                Class<?> flashback=Class.forName("com.moulberry.flashback.Flashback");
                Class<?> server=Class.forName("com.moulberry.flashback.playback.ReplayServer");
                Class<?> meta=Class.forName("com.moulberry.flashback.record.FlashbackMeta");
                Class<?> job=Class.forName("com.moulberry.flashback.exporting.ExportJob");
                api=new Api(flashback.getMethod("getReplayServer"),server.getMethod("getMetadata"),
                        meta.getField("replayIdentifier"),server.getMethod("getPartialReplayTick"),
                        flashback.getField("EXPORT_JOB"),job.getMethod("isRunning"),job.getMethod("getCurrentTickDouble"),
                        job.getMethod("getSettings"),Class.forName("com.moulberry.flashback.exporting.ExportSettings").getMethod("startTick"));
            }
            Object server=api.server.invoke(null);
            FlashbackGearTimeline.prepare(server);
            if(server==null){replay=null;previousServer=null;return;}
            if(server!=previousServer) {
                replay=(UUID)api.replayId.get(api.metadata.invoke(server));previousServer=server;
            }
            Object export=api.export.get(null);
            if(export!=null&&(boolean)api.exporting.invoke(export)) {
                // Flashback's export clock is relative to the selected export start.
                // Use the same absolute clock as its camera keyframe evaluation.
                tick=((Number)api.startTick.invoke(api.settings.invoke(export))).doubleValue()
                        +((Number)api.exportTick.invoke(export)).doubleValue();
                exporting=true;
            } else tick=((Number)api.partialTick.invoke(server)).doubleValue();
            // The camera and all render passes share this recorded origin. This
            // only touches already-tracked replay entities, never live physics.
            var level=Minecraft.getInstance().level;
            if(level!=null)for(var entity:FlightEntities.in(level))if(entity instanceof J35AEntity plane && !plane.isRemoved()) {
                var position=visual(plane,RecordedVisualTrack.POSITION);
                if(position!=null) {plane.setPos(position[0],position[1],position[2]);plane.setOldPosAndRot();}
            }
        }catch(ReflectiveOperationException|LinkageError error) {
            unavailable=true;replay=null;
            System.err.println("J35A replay gear correction unavailable; recorded animation retained: "+error);
        }
    }
    public static float progress(J35AEntity plane,float recorded) {
        if(!plane.level().isClientSide||replay==null||!Double.isFinite(tick))return recorded;
        return progressAt(plane.getUUID(), tick, recorded);
    }
    static float progressAt(UUID aircraft, double at, float recorded) {
        float result=FlashbackGearTimeline.progress(aircraft,at,recorded);
        for(var animation:animations)result=animation.progress(replay,aircraft,at,result);
        return result;
    }
    private static double[] visual(J35AEntity plane,int channel) {
        if(!plane.level().isClientSide||replay==null||!Double.isFinite(tick))return null;
        return FlashbackGearTimeline.visual(plane.getUUID(),channel,tick);
    }
    public static Vector3f vector(J35AEntity plane,int channel,Vector3f fallback) {
        var value=visual(plane,channel);
        return value==null?fallback:new Vector3f((float)value[0],(float)value[1],(float)value[2]);
    }
    public static float power(J35AEntity plane,float fallback) {
        var value=visual(plane,RecordedVisualTrack.POWER);return value==null?fallback:(float)value[0];
    }
    public static Quaternionf attitude(J35AEntity plane,Quaternionf fallback) {
        var value=visual(plane,RecordedVisualTrack.ATTITUDE);
        return value==null?fallback:new Quaternionf((float)value[0],(float)value[1],(float)value[2],(float)value[3]);
    }
    public static AircraftMechanics.Pose mechanics(J35AEntity plane,AircraftMechanics.Pose fallback) {
        var wheels=vector(plane,RecordedVisualTrack.WHEELS,fallback.turns());
        var controls=visual(plane,RecordedVisualTrack.MECHANICS);
        return controls==null?new AircraftMechanics.Pose(wheels,fallback.steering(),fallback.compression(),fallback.nozzle()):
                new AircraftMechanics.Pose(wheels,(float)controls[0],(float)controls[1],(float)controls[2]);
    }
    public static double frameTick(){return tick;}
    public static boolean exporting(){return exporting && Double.isFinite(tick);}
    public static float animation(J35AEntity plane,int channel,float fallback) {
        if(!plane.level().isClientSide||replay==null||!Double.isFinite(tick))return fallback;
        return FlashbackGearTimeline.animation(plane.getUUID(),channel,tick,fallback);
    }
}
