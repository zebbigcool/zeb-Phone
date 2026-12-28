package com.strenthphone.compat;

import com.mojang.authlib.minecraft.MinecraftSessionService;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/** The Minecraft calls that differ between versions. */
public final class Mc {
    private static final KeyBinding.Category KEY_CATEGORY =
            KeyBinding.Category.create(Identifier.of("strenthphone", "main"));

    private Mc() {
    }

    public static KeyBinding key(String name, int code) {
        return new KeyBinding(name, InputUtil.Type.KEYSYM, code, KEY_CATEGORY);
    }

    public static MinecraftSessionService sessionService(MinecraftClient mc) {
        return mc.getApiServices().sessionService();
    }

    public static PositionedSoundInstance uiSound(SoundEvent sound, float pitch, float volume) {
        return PositionedSoundInstance.ui(sound, pitch, volume);
    }

    public static RenderLayer cutout(Identifier texture) {
        return RenderLayers.entityCutoutNoCull(texture);
    }

    public static RenderLayer glow(Identifier texture) {
        return RenderLayers.beaconBeam(texture, false);
    }

    public static RenderLayer translucent(Identifier texture) {
        return RenderLayers.entityTranslucent(texture);
    }

    public static Identifier skin(AbstractClientPlayerEntity player) {
        return player.getSkin().body().texturePath();
    }

    public static boolean slimArms(AbstractClientPlayerEntity player) {
        return player.getSkin().model() == PlayerSkinType.SLIM;
    }

    /** Hooks up drawing of placed phones where no mixin does it. */
    public static void registerWorldRender() {
    }
}
