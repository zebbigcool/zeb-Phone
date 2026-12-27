package com.strenthphone.mixin;

import com.strenthphone.StrenthphoneClient;
import com.strenthphone.phone.CameraAppState;
import com.strenthphone.render.ThirdPersonPhoneRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.PlayerHeldItemFeatureRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the held item where the phone takes its place. */
@Mixin(PlayerHeldItemFeatureRenderer.class)
public abstract class PlayerHeldItemFeatureRendererMixin {
    @Inject(
            method = "renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/json/ModelTransformationMode;Lnet/minecraft/util/Arm;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void strenthphone$hideItem(
            LivingEntity entity,
            ItemStack stack,
            ModelTransformationMode mode,
            Arm arm,
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            CallbackInfo ci
    ) {
        ThirdPersonPhoneRenderer.HeldPhoneInfo held =
                ThirdPersonPhoneRenderer.resolveHeldPhone(entity.getId(), entity.getMainArm());
        if (held != null && (arm == held.phoneArm() || held.landscape() > 0.001f)) {
            ci.cancel();
            return;
        }

        if (!CameraAppState.selfiePassActive) {
            return;
        }
        if (StrenthphoneClient.config() != null && StrenthphoneClient.config().isShowUsingItemInSelfie()) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || entity.getId() != mc.player.getId() || !mc.player.isUsingItem()) {
            return;
        }
        Arm usedArm = mc.player.getActiveHand() == Hand.MAIN_HAND
                ? mc.player.getMainArm()
                : mc.player.getMainArm().getOpposite();
        if (arm == usedArm) {
            ci.cancel();
        }
    }
}
