package com.strenthphone.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.strenthphone.StrenthphoneClient;
import com.strenthphone.render.FirstPersonPhoneRenderer;
import com.strenthphone.ui.PhoneDevState;
import com.strenthphone.ui.PhoneScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow
    private void submitPlayerArm(
            PoseStack matrices,
            SubmitNodeCollector orderedRenderCommandQueue,
            int light,
            float equipProgress,
            float swingProgress,
            InteractionHand hand,
            HumanoidArm arm,
            PlayerRenderState player
    ) {
    }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void strenthphone$renderOffhandPhone(
            PlayerRenderState player,
            FirstPersonHandsAndItemsRenderState hands,
            float tickProgress,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack item,
            float equipProgress,
            PoseStack matrices,
            SubmitNodeCollector orderedRenderCommandQueue,
            int light,
            CallbackInfo ci
    ) {
        Minecraft client = Minecraft.getInstance();
        PhoneScreen phoneScreen = StrenthphoneClient.activePhoneScreen(client);
        if (phoneScreen == null) {
            return;
        }
        float landscape = phoneScreen.landscapePose();
        if (hand != InteractionHand.OFF_HAND) {
            if (landscape > 0.001f) {
                if (landscape < 0.45f) {
                    HumanoidArm mainArm = player.avatarRenderState.mainArm;
                    float side = mainArm == HumanoidArm.RIGHT ? 1.0f : -1.0f;
                    float hide = Math.min(1.0f, landscape / 0.45f);
                    matrices.pushPose();
                    matrices.translate(-side * 0.12f * landscape, -0.35f * hide, -0.08f * landscape);
                    this.submitPlayerArm(matrices, orderedRenderCommandQueue, light, hide, 0.0f, InteractionHand.MAIN_HAND, mainArm, player);
                    matrices.popPose();
                }
                ci.cancel();
            }
            return;
        }
        if (!(client.gui.screen() instanceof PhoneScreen)) {
            phoneScreen.renderPinnedTick(client);
        }

        HumanoidArm offhandArm = player.avatarRenderState.mainArm.getOpposite();
        boolean phoneRight = offhandArm == HumanoidArm.RIGHT;
        float sideSign = phoneRight ? 1.0f : -1.0f;

        com.strenthphone.anim.PhoneAnims.Pose anim = phoneScreen.animationPose();
        if (landscape <= 0.45f && anim.handHide < 0.99f && (phoneScreen.isOffhandArmActive() || landscape > 0.001f)) {
            float hide = Math.min(1.0f, landscape / 0.45f);
            float progress = phoneScreen.getOffhandArmProgress();
            float equip = Math.max(1.0f - progress, Math.max(hide, anim.handHide));
            matrices.pushPose();
            matrices.translate(anim.handX * (phoneRight ? 1.7f : 1.0f) + sideSign * (PhoneDevState.armX * (1.0f - landscape) - 0.12f * landscape),
                    PhoneDevState.armY * (1.0f - landscape) - 0.35f * Math.max(hide, anim.handHide) + anim.handY,
                    PhoneDevState.armZ * (1.0f - landscape) - 0.08f * landscape);
            this.submitPlayerArm(matrices, orderedRenderCommandQueue, light, equip, 0.0f, InteractionHand.OFF_HAND, offhandArm, player);
            matrices.popPose();
        }

        FirstPersonPhoneRenderer.render(phoneScreen, phoneRight, matrices, orderedRenderCommandQueue, light);
        // With the phone floating, the game goes on to draw the offhand item and its animations.
        if (!anim.freeHand) {
            ci.cancel();
        }
    }
}
