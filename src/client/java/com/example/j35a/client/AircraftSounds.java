package com.example.j35a.client;

import com.example.j35a.audio.JetMix;
import com.example.j35a.audio.JetMix.Voice;
import com.example.j35a.client.compat.FlashbackGearOverride;
import com.example.j35a.entity.FlightController;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.registry.ModSounds;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** One local mix per audible jet, never a second set of sounds from server packets. */
public final class AircraftSounds {
    private static final SoundSource CATEGORY = SoundSource.NEUTRAL;
    private static final Voice[] VOICES = Voice.values();
    private static final int LIMIT = 5;
    private static final Map<J35AEntity, Emitter> streams = new IdentityHashMap<>();
    private static final ArrayList<J35AEntity> candidates = new ArrayList<>();
    private static ClientLevel level;
    private static double replayTime = Double.NaN;
    private static int stalled;

    private AircraftSounds() {}
    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(AircraftSounds::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            clear(mc.getSoundManager());
            level = null;
            replayTime = Double.NaN;
        });
    }

    private static void clear(SoundManager manager) {
        streams.values().forEach(s -> s.close(manager));
        streams.clear();
        candidates.clear();
    }

    private static void tick(Minecraft mc) {
        SoundManager manager = mc.getSoundManager();
        double time = FlashbackGearOverride.frameTick();
        boolean replay = Double.isFinite(time);
        boolean cut = replay != Double.isFinite(replayTime) ||
                (replay && (time < replayTime || time - replayTime > 4));
        stalled = replay && time == replayTime ? Math.min(stalled + 1, 4) : 0;
        replayTime = time;
        if (mc.level != level || cut) {
            clear(manager);
            level = mc.level;
        }
        if (level == null || mc.player == null || stalled >= 4
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) == 0
                || mc.options.getSoundSourceVolume(CATEGORY) == 0) {
            if (!streams.isEmpty()) clear(manager);
            return;
        }
        if (mc.isPaused()) return;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        candidates.clear();
        for (var entity : FlightEntities.in(level)) {
            if (entity instanceof J35AEntity jet && !jet.isRemoved() && !jet.isSilent()
                    && jet.distanceToSqr(ear) < JetMix.RANGE*JetMix.RANGE) candidates.add(jet);
        }
        if (candidates.size() > LIMIT) {
            candidates.sort(Comparator.comparingDouble(jet ->
                    jet.distanceToSqr(ear) * (streams.containsKey(jet) ? .85 : 1)));
            candidates.subList(LIMIT, candidates.size()).clear();
        }
        streams.entrySet().removeIf(e -> {
            if (candidates.contains(e.getKey())) return false;
            e.getValue().close(manager);
            return true;
        });
        boolean pilot = J35AChaseCamera.inPilotView(mc);
        for (J35AEntity jet : candidates) {
            Emitter emitter = streams.computeIfAbsent(jet, k -> new Emitter());
            emitter.update(manager, jet, ear, pilot && mc.player.getVehicle() == jet);
        }
        candidates.clear();
    }

    private static final class Emitter {
        private final EnumMap<Voice, Channel> channels = new EnumMap<>(Voice.class);
        private JetMix mix = new JetMix();
        private Vec3 last;

        void close(SoundManager manager) {
            for (Channel channel : channels.values()) channel.release(manager);
            channels.clear();
        }

        void update(SoundManager manager, J35AEntity jet, Vec3 ear, boolean cockpit) {
            Vec3 pos = jet.position();
            if (last != null && last.distanceToSqr(pos) > 144) {
                close(manager);
                mix = new JetMix();
                last = null;
            }
            Vec3 delta = jet.getDeltaMovement();
            double sink = last == null ? 0 : last.y - pos.y;
            last = pos;
            Vec3 origin = jet.getModelOrigin(1);
            Vec3 forward = FlightController.transform(jet.getAttitude(1), new Vec3(0,0,1));
            Vec3 offset = ear.subtract(origin);
            float wet = level.getRainLevel(1);
            if (wet > 0 && !level.isRainingAt(BlockPos.containing(origin.add(0,1.6,0)))) wet = 0;
            mix.step(new JetMix.Input(offset.length(), offset.normalize().dot(forward), delta.length(),
                    jet.getThrottle(), jet.isAfterburner(), jet.isParked(), jet.onGround(), cockpit,
                    jet.canopyProgress(1), jet.gearProgress(1), wet, sink,
                    jet.bayStep(), jet.dropStep(), jet.missiles()));
            for (Voice voice : VOICES) {
                Channel sound = channels.get(voice);
                float gain = mix.gain(voice);
                if (sound != null && sound.expired(manager)) {
                    channels.remove(voice);
                    sound = null;
                }
                boolean audible = gain > (sound == null ? .005f : .002f);
                if (voice.loop() && !audible) {
                    if (sound != null) {
                        sound.release(manager);
                        channels.remove(voice);
                    }
                    continue;
                }
                if (sound == null && !audible) continue;
                // Listener-relative sources avoid a stereo pull as the moving camera
                // advances between client ticks. OpenAL binds this flag at play time.
                boolean start = sound == null || !voice.loop() && audible
                        || voice.loop() && sound.isRelative() != cockpit;
                if (start) {
                    if (sound != null) sound.release(manager);
                    sound = new Channel(voice, cockpit);
                    channels.put(voice, sound);
                }
                double axis = switch (voice) {
                    case CORE, REHEAT, LIGHTOFF -> -5;
                    case INLET -> 3;
                    case RAIN, LATCH -> 4;
                    default -> 0;
                };
                // Leave the short ignition report at the release point as the
                // aircraft flies away. Mechanical sounds travel with the jet.
                if (start || voice != Voice.IGNITION)
                    sound.move(sound.isRelative() ? Vec3.ZERO : origin.add(forward.scale(axis)));
                if (voice.loop() || start) sound.mix(gain, mix.pitch(voice));
                if (start) manager.play(sound);
            }
        }
    }

    private static final class Channel extends AbstractTickableSoundInstance {
        private int age;

        Channel(Voice voice, boolean cockpit) {
            super(ModSounds.event(voice), CATEGORY, SoundInstance.createUnseededRandom());
            looping = voice.loop();
            relative = cockpit;
            // The mixer applies the distance curve. Retain world-space panning by OpenAL.
            attenuation = SoundInstance.Attenuation.NONE;
        }
        void move(Vec3 point) { x=point.x; y=point.y; z=point.z; }
        void mix(float gain, float ratio) { volume=gain; pitch=ratio; }
        boolean expired(SoundManager manager) {
            return isStopped() || ++age>8 && !manager.isActive(this);
        }
        void release(SoundManager manager) {
            stop();
            manager.stop(this);
        }
        @Override public void tick() {
            // Updated by the shared client tick. The engine also ticks new voices on insertion.
        }
    }
}
