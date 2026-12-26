package io.github.eps0labs.pocketstack.client;

import io.github.eps0labs.pocketstack.config.PocketStackConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

public final class PocketStackClientSounds {
    private PocketStackClientSounds() {
    }

    public static void playTransferSuccess(Minecraft minecraft, PocketStackConfig config) {
        if (!canPlay(minecraft, config)) {
            return;
        }
        minecraft.getSoundManager().play(
            SimpleSoundInstance.forLocalAmbience(SoundEvents.BUNDLE_INSERT, 1.1f, config.soundVolume())
        );
    }

    public static void playNothingMatched(Minecraft minecraft, PocketStackConfig config) {
        if (!canPlay(minecraft, config)) {
            return;
        }
        minecraft.getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.75f, config.soundVolume() * 0.55f)
        );
    }

    public static void playPinToggle(Minecraft minecraft, PocketStackConfig config, boolean pinned) {
        if (!canPlay(minecraft, config)) {
            return;
        }
        float pitch = pinned ? 1.35f : 0.95f;
        minecraft.getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch, config.soundVolume() * 0.65f)
        );
    }

    public static void playDropBlocked(Minecraft minecraft, PocketStackConfig config) {
        if (!canPlay(minecraft, config)) {
            return;
        }
        minecraft.getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, 0.7f, config.soundVolume() * 0.55f)
        );
    }

    private static boolean canPlay(Minecraft minecraft, PocketStackConfig config) {
        return minecraft != null
            && config != null
            && config.enableSoundFeedback()
            && config.soundVolume() > 0.0f;
    }
}
