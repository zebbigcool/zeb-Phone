package com.strenthphone.mixin;

import com.strenthphone.StrenthphoneClient;
import com.strenthphone.render.FirstPersonPhoneRenderer;
import com.strenthphone.ui.PhoneDevState;
import com.strenthphone.ui.PhoneScreen;
import com.strenthphone.render.RenderQueue;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
    @Shadow
    private void renderArmHoldingItem(
            MatrixStack matrices,
            OrderedRenderCommandQueue orderedRenderCommandQueue,
            int light,
            float equipProgress,
            float swingProgress,
            Arm arm
    ) {
    }

    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
    private void strenthphone$renderOffhandPhone(
            AbstractClientPlayerEntity player,
            float tickProgress,
            float pitch,
            Hand hand,
            float swingProgress,
            ItemStack item,
            float equipProgress,
            MatrixStack matrices,
            OrderedRenderCommandQueue orderedRenderCommandQueue,
            int light,
            CallbackInfo ci
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        PhoneScreen phoneScreen = StrenthphoneClient.activePhoneScreen(client);
        if (phoneScreen == null) {
            return;
        }
        float landscape = phoneScreen.landscapePose();
        if (hand != Hand.OFF_HAND) {
            if (landscape > 0.001f) {
                if (landscape < 0.45f) {
                    Arm mainArm = player.getMainArm();
                    float side = mainArm == Arm.RIGHT ? 1.0f : -1.0f;
                    float hide = Math.min(1.0f, landscape / 0.45f);
                    matrices.push();
                    matrices.translate(-side * 0.12f * landscape, -0.35f * hide, -0.08f * landscape);
                    this.renderArmHoldingItem(matrices, orderedRenderCommandQueue, light, hide, 0.0f, mainArm);
                    matrices.pop();
                }
                ci.cancel();
            }
            return;
        }
        if (!(client.currentScreen instanceof PhoneScreen)) {
            phoneScreen.renderPinnedTick(client);
        }

        Arm offhandArm = player.getMainArm().getOpposite();
        boolean phoneRight = offhandArm == Arm.RIGHT;
        float sideSign = phoneRight ? 1.0f : -1.0f;

        com.strenthphone.anim.PhoneAnims.Pose anim = phoneScreen.animationPose();
        if (landscape <= 0.45f && anim.handHide < 0.99f && (phoneScreen.isOffhandArmActive() || landscape > 0.001f)) {
            float hide = Math.min(1.0f, landscape / 0.45f);
            float progress = phoneScreen.getOffhandArmProgress();
            float equip = Math.max(1.0f - progress, Math.max(hide, anim.handHide));
            matrices.push();
            matrices.translate(anim.handX * (phoneRight ? 1.7f : 1.0f) + sideSign * (PhoneDevState.armX * (1.0f - landscape) - 0.12f * landscape),
                    PhoneDevState.armY * (1.0f - landscape) - 0.35f * Math.max(hide, anim.handHide) + anim.handY,
                    PhoneDevState.armZ * (1.0f - landscape) - 0.08f * landscape);
            this.renderArmHoldingItem(matrices, orderedRenderCommandQueue, light, equip, 0.0f, offhandArm);
            matrices.pop();
        }

        FirstPersonPhoneRenderer.render(phoneScreen, phoneRight, matrices, new RenderQueue(orderedRenderCommandQueue), light);
        // With the phone floating, the game goes on to draw the offhand item and its animations.
        if (!anim.freeHand) {
            ci.cancel();
        }
    }
}
