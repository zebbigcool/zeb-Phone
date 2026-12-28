package com.strenthphone.render;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Sounds whose form differs between versions. */
public final class Sfx {
    private Sfx() {
    }

    public static SimpleSoundInstance chime(float pitch, float volume) {
        return SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, pitch, volume);
    }

    public static SimpleSoundInstance bell(float pitch, float volume) {
        return SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, pitch, volume);
    }

    public static SoundEvent tripodPlace() {
        return SoundEvents.ARMOR_STAND_PLACE;
    }
}
