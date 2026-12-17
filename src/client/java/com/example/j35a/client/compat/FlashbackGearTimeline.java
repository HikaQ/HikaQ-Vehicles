package com.example.j35a.client.compat;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.MissileEntity;
import com.example.j35a.visual.MissileTrail;
import com.example.j35a.registry.ModEntities;
import com.example.j35a.visual.RecordedGearTrack;
import com.example.j35a.visual.ReplayCameraEvents;
import com.example.j35a.visual.ReplayGearAnimation;
import com.example.j35a.visual.RecordedAnimationTrack;
import com.example.j35a.visual.RecordedVisualTrack;
import com.example.j35a.visual.RecordedFlightEffectTrack;
import static com.example.j35a.visual.RecordedVisualTrack.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.world.phys.Vec3;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Read-only index of recorded metadata, independent of live packet delivery.
 * Only spawn, metadata, removal and recorded movement are decoded, using Flashback's own
 * bound game codec. Other actions (including terrain) are streamed past.
 */
public final class FlashbackGearTimeline {
    private record Source(FileSystem files,Map<String,Integer> chunks,StreamCodec<ByteBuf,Packet<?>> codec,int magic,
                          UUID replay,List<ReplayGearAnimation> corrections) {}
    private static Object owner;
    private record Index(Map<UUID,RecordedGearTrack> gear,Map<UUID,RecordedAnimationTrack> animation,Map<UUID,RecordedVisualTrack> visual,
                         Map<UUID,RecordedFlightEffectTrack> effects,Map<UUID,ReplayCameraEvents> events,
                         Map<Integer,List<MissileTrail>> exhaust) {
        static final Index EMPTY=new Index(Map.of(),Map.of(),Map.of(),Map.of(),Map.of(),Map.of());
    }
    private static CompletableFuture<Index> pending;
    private static Index tracks=Index.EMPTY;
    private static boolean reported;
    private FlashbackGearTimeline() {}

    public static void prepare(Object server) {
        if(owner!=server) {
            clear();owner=server;if(server==null)return;
            try {
                var files=server.getClass().getDeclaredField("playbackFileSystem");files.setAccessible(true);
                var codec=server.getClass().getDeclaredField("gamePacketCodec");codec.setAccessible(true);
                Object metadata=server.getClass().getMethod("getMetadata").invoke(server);
                Map<String,Integer> chunks=new LinkedHashMap<>();
                for(var entry:((Map<?,?>)metadata.getClass().getField("chunks").get(metadata)).entrySet())
                    chunks.put((String)entry.getKey(),entry.getValue().getClass().getField("duration").getInt(entry.getValue()));
                @SuppressWarnings("unchecked") var gameCodec=(StreamCodec<ByteBuf,Packet<?>>)codec.get(server);
                var source=new Source((FileSystem)files.get(server),Collections.unmodifiableMap(chunks),gameCodec,
                        Class.forName("com.moulberry.flashback.Flashback").getField("MAGIC").getInt(null),
                        (UUID)metadata.getClass().getField("replayIdentifier").get(metadata),FlashbackGearOverride.corrections());
                pending=CompletableFuture.supplyAsync(()->{
                    try{return read(source);}catch(Exception error){throw new CompletionException(error);}
                });
            }catch(ReflectiveOperationException|LinkageError error){failed(error);}
        }
        if(pending!=null&&pending.isDone())try {tracks=pending.join();pending=null;}
        catch(CompletionException error){pending=null;failed(error.getCause());}
    }
    public static void awaitReady(Object server) {
        prepare(server);if(pending==null)return;
        try {tracks=pending.get(60,TimeUnit.SECONDS);pending=null;}
        catch(InterruptedException error){pending.cancel(true);pending=null;Thread.currentThread().interrupt();}
        catch(ExecutionException|TimeoutException error){pending.cancel(true);pending=null;failed(error);}
    }
    public static float progress(UUID aircraft,double tick,float fallback) {
        var track=tracks.gear.get(aircraft);return track==null?fallback:track.at(tick,fallback);
    }
    public static float animation(UUID aircraft,int channel,double tick,float fallback) {
        var track=tracks.animation.get(aircraft);return track==null?fallback:track.at(channel,tick,fallback);
    }
    public static double[] visual(UUID aircraft,int channel,double tick) {
        var track=tracks.visual.get(aircraft);return track==null?null:track.at(channel,tick);
    }
    static double runwayY(UUID aircraft,double tick) {
        var track=tracks.visual.get(aircraft);
        return track==null?Double.NaN:track.runwayY(tick);
    }
    public static RecordedFlightEffectTrack.Sample effects(UUID aircraft,double tick,boolean filming) {
        var track=tracks.effects.get(aircraft);return track==null?null:track.at(tick,filming);
    }
    public static List<MissileTrail> exhaust(double tick) {
        return tracks.exhaust.getOrDefault((int)Math.floor(tick)>>5,List.of());
    }
    public static MissileTrail projectileTrack(UUID id,double tick) {
        if (Double.isFinite(tick))
            for (var trace:exhaust(tick)) if (trace.id().equals(id)) return trace;
        return null;
    }
    public static Vec3 projectile(UUID id,double tick) {
        var trace=projectileTrack(id,tick);
        return trace==null?null:trace.tipAt(tick);
    }
    public static com.example.j35a.visual.RainEffects.Motion rain(UUID aircraft,double tick) {
        var track=tracks.effects.get(aircraft);
        return track==null ? com.example.j35a.visual.RainEffects.STILL : track.rainAt(tick);
    }
    public static com.example.j35a.visual.TouchdownSmoke.Burst touchdown(UUID aircraft, double tick) {
        var track = tracks.effects.get(aircraft);
        if (track == null) return null;
        var landing = track.touchdownAt(tick);
        // Missing wheel data in an early recording cannot confirm a touchdown.
        return landing != null && FlashbackGearOverride.progressAt(aircraft, landing.tick(), 0) > .98f ? landing : null;
    }
    public static boolean ready(){return pending==null&&(!tracks.gear.isEmpty()||!tracks.animation.isEmpty());}
    static ReplayCameraEvents events(Object server,UUID target) {
        return server==owner && target!=null ? tracks.events.get(target) : null;
    }
    static boolean loading(Object server){return server!=owner || pending!=null;}
    public static void clear(){if(pending!=null)pending.cancel(true);pending=null;owner=null;tracks=Index.EMPTY;reported=false;}
    private static void failed(Throwable error) {
        if(!reported){reported=true;System.err.println("J35A recorded gear timeline unavailable; retaining recorded client animation: "+error);}
    }
    private static final class Actor {
        final UUID uuid;int version;float gear=1;
        int animationVersion;float canopy;boolean open,parked=true;
        final Vector3f surfaces=new Vector3f(),input=new Vector3f();
        int cockpitVersion,throttle;float power;boolean hasAttitude,burner;
        final Quaternionf attitude=new Quaternionf();
        final Vector3f axes=new Vector3f(),readout=new Vector3f(),look=new Vector3f(),wheels=new Vector3f(),mechanics=new Vector3f();
        Actor(UUID uuid){this.uuid=uuid;}
    }
    // Keep the brief smoke window addressable after the projectile has left
    // the view. Reading an export frame never advances or mutates a trail.
    private static final class Shots {
        final Map<Integer,MissileTrail> current=new HashMap<>();
        final Map<UUID,MissileTrail> recorded=new LinkedHashMap<>();
        Map<Integer,List<MissileTrail>> index() {
            Map<Integer,List<MissileTrail>> result=new HashMap<>();
            for(var trace:recorded.values()) {
                if(trace.size()<2)continue;
                for(int bin=trace.firstTick()>>5;bin<=((trace.lastTick()+MissileTrail.LIFE)>>5);bin++)
                    result.computeIfAbsent(bin,k->new ArrayList<>()).add(trace);
            }
            result.replaceAll((k,v)->List.copyOf(v));
            return Map.copyOf(result);
        }
    }
    private static Index read(Source source)throws Exception {
        long start=System.nanoTime();
        int spawnId=packetId(source.codec,new ClientboundAddEntityPacket(0,new UUID(0,1),0,0,0,0,0,ModEntities.J35A,0,Vec3.ZERO,0));
        int dataId=packetId(source.codec,new ClientboundSetEntityDataPacket(0,List.of()));
        int removeId=packetId(source.codec,new ClientboundRemoveEntitiesPacket(0));
        Map<UUID,NavigableMap<Integer,Float>> values=new HashMap<>();Map<Integer,Actor> actors=new HashMap<>();
        Map<UUID,RecordedAnimationTrack.Builder> animations=new HashMap<>();
        Map<UUID,RecordedVisualTrack.Builder> visuals=new HashMap<>();
        var shots=new Shots();
        int base=0;
        for(var chunk:source.chunks.entrySet()) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            try(var input=new DataInputStream(new BufferedInputStream(Files.newInputStream(source.files.getPath("/"+chunk.getKey()))))) {
                if(input.readInt()!=source.magic)throw new IOException("Unknown Flashback chunk format");
                int count=varInt(input);if(count<1||count>1024)throw new IOException("Invalid action count");
                String[] actions=new String[count];
                for(int i=0;i<count;i++) {
                    int n=varInt(input);if(n<0||n>4096)throw new IOException("Invalid action name");
                    byte[] bytes=input.readNBytes(n);if(bytes.length!=n)throw new EOFException();
                    actions[i]=new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
                }
                int snapshot=input.readInt();if(snapshot<0)throw new IOException("Invalid snapshot length");
                // Each chunk snapshot supplies its complete starting identities.
                for(var actor:actors.values()) {
                    sample(values,actor.uuid,base,Float.NaN);
                    animations.computeIfAbsent(actor.uuid,k->new RecordedAnimationTrack.Builder()).gap(base,false);
                    visuals.computeIfAbsent(actor.uuid,k->new RecordedVisualTrack.Builder()).gap(base,false);
                }
                actors.clear();shots.current.clear();int remaining=snapshot;
                while(remaining>0) {
                    int[] id=varIntWithLength(input);int size=input.readInt();
                    if(size<0||size>remaining-id[1]-4)throw new IOException("Invalid snapshot action length");
                    action(input,id[0],size,actions,base,source,spawnId,dataId,removeId,actors,values,animations,visuals,shots);
                    remaining-=id[1]+4+size;
                }
                int tick=base+1;
                while(true) {
                    int first=input.read();if(first<0)break;
                    int id=varIntWithLength(input,first)[0];
                    int size=input.readInt();if(size<0)throw new IOException("Invalid action length");
                    if(id<0||id>=actions.length)throw new IOException("Invalid action id");
                    action(input,id,size,actions,tick,source,spawnId,dataId,removeId,actors,values,animations,visuals,shots);
                    if(actions[id].equals("flashback:action/next_tick"))tick++;
                }
                if(tick!=base+chunk.getValue()+1)throw new IOException("Replay duration mismatch");
            }
            base+=chunk.getValue();
        }
        Map<UUID,RecordedGearTrack> result=new HashMap<>();values.forEach((uuid,samples)->result.put(uuid,new RecordedGearTrack(samples)));
        Map<UUID,RecordedAnimationTrack> poses=new HashMap<>();animations.forEach((uuid,builder)->poses.put(uuid,builder.build()));
        System.out.println("J35A recorded animation timeline: "+poses.size()+" aircraft, "+base+" ticks, "+(System.nanoTime()-start)/1_000_000+" ms");
        Map<UUID,RecordedVisualTrack> visualTracks=new HashMap<>();visuals.forEach((uuid,builder)->visualTracks.put(uuid,builder.build()));
        Map<UUID,RecordedFlightEffectTrack> effectTracks=new HashMap<>();
        for(var entry:visualTracks.entrySet())effectTracks.put(entry.getKey(),new RecordedFlightEffectTrack(entry.getValue(),base));
        System.out.println("J35A recorded effects ready: "+effectTracks.size()+" aircraft, "+(System.nanoTime()-start)/1_000_000+" ms total");
        Map<UUID,ReplayCameraEvents> events=new HashMap<>();
        for(var entry:visualTracks.entrySet()) {
            UUID id=entry.getKey();
            events.put(id,new ReplayCameraEvents(entry.getValue(),result.get(id),base,source.replay,id,source.corrections));
        }
        return new Index(Map.copyOf(result),Map.copyOf(poses),Map.copyOf(visualTracks),Map.copyOf(effectTracks),Map.copyOf(events),shots.index());
    }
    private static void action(DataInputStream input,int id,int size,String[] actions,int tick,Source source,
                               int spawnId,int dataId,int removeId,Map<Integer,Actor> actors,Map<UUID,NavigableMap<Integer,Float>> values,
                               Map<UUID,RecordedAnimationTrack.Builder> animations,Map<UUID,RecordedVisualTrack.Builder> visuals,Shots shots)throws IOException {
        if(id<0||id>=actions.length)throw new IOException("Invalid action id");
        if(actions[id].equals("flashback:action/move_entities")) {
            movement(input,size,tick,actors,visuals,shots);return;
        }
        if(!actions[id].equals("flashback:action/game_packet")){input.skipNBytes(size);return;}
        if(size<1)throw new IOException("Empty game packet");
        int[] packet=varIntWithLength(input);int remaining=size-packet[1];if(remaining<0)throw new IOException("Truncated game packet");
        if(packet[0]!=spawnId&&packet[0]!=dataId&&packet[0]!=removeId){input.skipNBytes(remaining);return;}
        if(size>16*1024*1024)throw new IOException("Oversized entity packet");
        byte[] data=input.readNBytes(remaining);if(data.length!=remaining)throw new EOFException();
        var buffer=new FriendlyByteBuf(Unpooled.buffer(size));
        try {
            buffer.writeVarInt(packet[0]);buffer.writeBytes(data);Packet<?> decoded=source.codec.decode(buffer);
            if(decoded instanceof ClientboundAddEntityPacket spawn) {
                shots.current.remove(spawn.getId());
                Actor previous=actors.remove(spawn.getId());if(previous!=null) {
                    sample(values,previous.uuid,tick,Float.NaN);
                    animations.computeIfAbsent(previous.uuid,k->new RecordedAnimationTrack.Builder()).gap(tick,true);
                    visuals.computeIfAbsent(previous.uuid,k->new RecordedVisualTrack.Builder()).gap(tick,true);
                }
                if(spawn.getType()==ModEntities.MISSILE) {
                    var trace=shots.recorded.computeIfAbsent(spawn.getUUID(),MissileTrail::new);
                    trace.add(tick,new Vec3(spawn.getX(),spawn.getY(),spawn.getZ()));
                    shots.current.put(spawn.getId(),trace);
                } else if(spawn.getType()==ModEntities.J35A) {
                    actors.put(spawn.getId(),new Actor(spawn.getUUID()));
                    visuals.computeIfAbsent(spawn.getUUID(),k->new RecordedVisualTrack.Builder())
                            .sample(POSITION,tick,spawn.getX(),spawn.getY(),spawn.getZ());
                }
            } else if(decoded instanceof ClientboundRemoveEntitiesPacket removal) {
                for(int entity:removal.getEntityIds()){
                    shots.current.remove(entity);
                    var a=actors.remove(entity);if(a!=null) {
                    sample(values,a.uuid,tick,Float.NaN);
                    animations.computeIfAbsent(a.uuid,k->new RecordedAnimationTrack.Builder()).gap(tick,true);
                    visuals.computeIfAbsent(a.uuid,k->new RecordedVisualTrack.Builder()).gap(tick,true);
                }}
            } else if(decoded instanceof ClientboundSetEntityDataPacket metadata) {
                var trace=shots.current.get(metadata.id());
                if(trace!=null) {
                    for(var field:metadata.packedItems())
                        if(field.id()==MissileEntity.rotationDataId() && field.value() instanceof Quaternionf q)
                            trace.orientation(q);
                    return;
                }
                var a=actors.get(metadata.id());if(a==null)return;
                var ids=J35AEntity.animationDataIds();var visualIds=J35AEntity.visualDataIds();var effectIds=J35AEntity.effectDataIds();
                for(var field:metadata.packedItems()) {
                    if(field.id()==J35AEntity.recordedGearDataId()&&field.value() instanceof Float value)a.gear=value;
                    if(field.id()==J35AEntity.mechanicsVersionDataId()&&field.value() instanceof Byte value)a.version=value;
                    if(field.id()==ids.canopyTarget()&&field.value() instanceof Boolean value)a.open=value;
                    if(field.id()==ids.parked()&&field.value() instanceof Boolean value)a.parked=value;
                    if(field.id()==effectIds.throttle()&&field.value() instanceof Integer value)a.throttle=value;
                    if(field.id()==effectIds.burner()&&field.value() instanceof Boolean value)a.burner=value;
                    if(field.id()==ids.elevatorTarget()&&field.value() instanceof Float value)a.input.x=value;
                    if(field.id()==ids.aileronTarget()&&field.value() instanceof Float value)a.input.y=value;
                    if(field.id()==ids.rudderTarget()&&field.value() instanceof Float value)a.input.z=value;
                    if(field.id()==ids.canopy()&&field.value() instanceof Float value)a.canopy=value;
                    if(field.id()==ids.surfaces()&&field.value() instanceof Vector3f value)a.surfaces.set(value);
                    if(field.id()==visualIds.attitude()&&field.value() instanceof Quaternionf value){a.attitude.set(value);a.hasAttitude=true;}
                    if(field.id()==visualIds.axes()&&field.value() instanceof Vector3f value)a.axes.set(value);
                    if(field.id()==visualIds.power()&&field.value() instanceof Float value)a.power=value;
                    if(field.id()==visualIds.readout()&&field.value() instanceof Vector3f value)a.readout.set(value);
                    if(field.id()==visualIds.cockpitVersion()&&field.value() instanceof Byte value)a.cockpitVersion=value;
                    if(field.id()==visualIds.look()&&field.value() instanceof Vector3f value)a.look.set(value);
                    if(field.id()==visualIds.wheels()&&field.value() instanceof Vector3f value)a.wheels.set(value);
                    if(field.id()==visualIds.mechanics()&&field.value() instanceof Vector3f value)a.mechanics.set(value);
                    if(field.id()==ids.version()&&field.value() instanceof Byte value)a.animationVersion=value;
                }
                if(a.version>=2&&Float.isFinite(a.gear)&&a.gear>=0&&a.gear<=1)sample(values,a.uuid,tick,a.gear);
                else if(values.containsKey(a.uuid))sample(values,a.uuid,tick,Float.NaN);
                animations.computeIfAbsent(a.uuid,k->new RecordedAnimationTrack.Builder())
                        .sample(tick,a.animationVersion>0,a.canopy,a.surfaces,a.open,a.parked,a.input);
                var visual=visuals.computeIfAbsent(a.uuid,k->new RecordedVisualTrack.Builder());
                visual.sample(EFFECT_CONTROL,tick,a.throttle,a.burner?1:0,a.parked?1:0);
                if(a.hasAttitude)visual.sample(ATTITUDE,tick,a.attitude.x,a.attitude.y,a.attitude.z,a.attitude.w);
                if(a.cockpitVersion>0) {
                    vector(visual,COCKPIT,tick,a.axes);visual.sample(POWER,tick,a.power);vector(visual,READOUT,tick,a.readout);
                    if(a.cockpitVersion>=2)vector(visual,LOOK,tick,a.look);
                }
                if(a.version>0){vector(visual,WHEELS,tick,a.wheels);vector(visual,MECHANICS,tick,a.mechanics);}
            }
        }finally{buffer.release();}
    }
    private static void vector(RecordedVisualTrack.Builder builder,int channel,int tick,Vector3f value) {
        builder.sample(channel,tick,value.x,value.y,value.z);
    }
    /** Same movement action layout as Flashback's ReplayServer, without loading terrain. */
    private static void movement(DataInputStream source,int size,int tick,Map<Integer,Actor> actors,
                                 Map<UUID,RecordedVisualTrack.Builder> visuals,Shots shots)throws IOException {
        if(size<1||size>16*1024*1024)throw new IOException("Invalid movement action size");
        byte[] data=source.readNBytes(size);if(data.length!=size)throw new EOFException();
        try(var input=new DataInputStream(new ByteArrayInputStream(data))) {
            int levels=varInt(input);if(levels<0||levels>1024)throw new IOException("Invalid movement dimensions");
            for(int i=0;i<levels;i++) {
                int name=varInt(input);if(name<0||name>32767)throw new IOException("Invalid movement dimension name");
                input.skipNBytes(name);
                int count=varInt(input);if(count<0||count>size/38)throw new IOException("Invalid movement entity count");
                for(int j=0;j<count;j++) {
                    int id=varInt(input);double x=input.readDouble(),y=input.readDouble(),z=input.readDouble();
                    input.skipNBytes(12); // yaw, pitch, head yaw
                    boolean grounded=input.readBoolean();
                    var trace=shots.current.get(id);
                    if(trace!=null)trace.add(tick,new Vec3(x,y,z));
                    var actor=actors.get(id);
                    if(actor!=null) {
                        var visual=visuals.computeIfAbsent(actor.uuid,k->new RecordedVisualTrack.Builder());
                        visual.sample(POSITION,tick,x,y,z);visual.sample(GROUND,tick,grounded?1:0);
                    }
                }
            }
            if(input.available()!=0)throw new IOException("Unknown movement action layout");
        }
    }
    private static void sample(Map<UUID,NavigableMap<Integer,Float>> all,UUID uuid,int tick,float value) {
        var samples=all.computeIfAbsent(uuid,key->new TreeMap<>());var previous=samples.floorEntry(tick);
        if(previous==null||previous.getKey()==tick||Float.compare(previous.getValue(),value)!=0)samples.put(tick,value);
    }
    private static int packetId(StreamCodec<ByteBuf,Packet<?>> codec,Packet<?> packet) {
        var buffer=new FriendlyByteBuf(Unpooled.buffer());try{codec.encode(buffer,packet);return buffer.readVarInt();}finally{buffer.release();}
    }
    private static int varInt(DataInputStream input)throws IOException {return varIntWithLength(input)[0];}
    private static int[] varIntWithLength(DataInputStream input)throws IOException {
        return varIntWithLength(input,input.readUnsignedByte());
    }
    private static int[] varIntWithLength(DataInputStream input,int first)throws IOException {
        int value=0,b=first;
        for(int i=0;i<5;i++) {
            value|=(b&127)<<(7*i);if((b&128)==0)return new int[]{value,i+1};
            if(i<4)b=input.readUnsignedByte();
        }
        throw new IOException("Invalid VarInt");
    }
}
