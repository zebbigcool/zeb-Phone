package com.strenthphone.compat;

import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.strenthphone.render.RenderQueue;
import com.strenthphone.render.ThirdPersonPhoneRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/** The Minecraft calls that differ between versions. */
public final class Mc {
    private Mc() {
    }

    public static KeyBinding key(String name, int code) {
        return new KeyBinding(name, InputUtil.Type.KEYSYM, code, "key.category.strenthphone.main");
    }

    public static MinecraftSessionService sessionService(MinecraftClient mc) {
        return mc.getSessionService();
    }

    public static PositionedSoundInstance uiSound(SoundEvent sound, float pitch, float volume) {
        return PositionedSoundInstance.master(sound, pitch, volume);
    }

    public static RenderLayer cutout(Identifier texture) {
        return RenderLayer.getEntityCutoutNoCull(texture);
    }

    public static RenderLayer glow(Identifier texture) {
        return RenderLayer.getBeaconBeam(texture, false);
    }

    public static RenderLayer translucent(Identifier texture) {
        return RenderLayer.getEntityTranslucent(texture);
    }

    public static Identifier skin(AbstractClientPlayerEntity player) {
        return player.getSkinTextures().texture();
    }

    public static boolean slimArms(AbstractClientPlayerEntity player) {
        return player.getSkinTextures().model() == SkinTextures.Model.SLIM;
    }

    /** Hooks up drawing of placed phones where no mixin does it. */
    public static void registerWorldRender() {
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            if (context.matrixStack() != null && context.consumers() != null) {
                ThirdPersonPhoneRenderer.renderPlacedPhones(
                        context.matrixStack(), new RenderQueue(context.consumers()), context.camera().getPos());
            }
        });
    }
}
