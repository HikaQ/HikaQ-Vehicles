package com.example.j35a.client.mixin;

import net.minecraft.client.Options;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Options.class)
public abstract class PitchKeyOptionsMixin {
    @Inject(method = "dataFix", at = @At("RETURN"))
    private void j35a$migratePitchKeys(CompoundTag original, CallbackInfoReturnable<CompoundTag> response) {
        CompoundTag options = response.getReturnValue();
        String oldUp = "key_key.j35a.pitch_up";
        String oldDown = "key_key.j35a.pitch_down";
        String up = options.contains(oldUp) ? options.getString(oldUp) : "key.keyboard.up";
        String down = options.contains(oldDown) ? options.getString(oldDown) : "key.keyboard.down";
        if (up.equals("key.keyboard.up") && down.equals("key.keyboard.down")) {
            return; // Old defaults (or a new installation) pick up the new registration defaults.
        }

        // Carry over custom bindings, including unbound keys. New entries take precedence on reload.
        if (!options.contains("key_key.j35a.nose_up")) options.putString("key_key.j35a.nose_up", up);
        if (!options.contains("key_key.j35a.nose_down")) options.putString("key_key.j35a.nose_down", down);
    }
}
