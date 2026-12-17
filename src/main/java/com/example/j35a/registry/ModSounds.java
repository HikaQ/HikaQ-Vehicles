package com.example.j35a.registry;

import com.example.j35a.J35AMod;
import com.example.j35a.audio.JetMix.Voice;
import java.util.EnumMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
    private static final EnumMap<Voice, SoundEvent> EVENTS = new EnumMap<>(Voice.class);

    private ModSounds() {}

    public static void initialize() {
        for (Voice voice : Voice.values()) {
            var id = J35AMod.id(voice.path());
            EVENTS.put(voice, Registry.register(BuiltInRegistries.SOUND_EVENT, id,
                    SoundEvent.createVariableRangeEvent(id)));
        }
    }

    public static SoundEvent event(Voice voice) { return EVENTS.get(voice); }
}
