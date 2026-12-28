package com.strenthphone.mixin;

import com.strenthphone.render.RenderQueue;
import com.strenthphone.render.ThirdPersonPhoneRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.feature.PlayerHeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.ModelWithArms;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the third-person phone. renderItem is not reached for every empty hand,
 * so this hooks the whole feature to work with empty hands too.
 */
@Mixin(HeldItemFeatureRenderer.class)
public abstract class HeldItemFeatureRendererMixin {
    @Inject(
            method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;ILnet/minecraft/client/render/entity/state/LivingEntityRenderState;FF)V",
            at = @At("TAIL")
    )
    private void strenthphone$renderThirdPersonPhone(
            MatrixStack matrices,
            VertexConsumerProvider vertexConsumers,
            int light,
            LivingEntityRenderState renderState,
            float limbAngle,
            float limbDistance,
            CallbackInfo ci
    ) {
        if (!((Object) this instanceof PlayerHeldItemFeatureRenderer<?, ?>)
                || !(renderState instanceof PlayerEntityRenderState state)) {
            return;
        }
        ThirdPersonPhoneRenderer.HeldPhoneInfo held =
                ThirdPersonPhoneRenderer.resolveHeldPhone(state.id, state.mainArm);
        if (held == null) {
            return;
        }
        matrices.push();
        ((ModelWithArms) ((FeatureRenderer<?, ?>) (Object) this).getContextModel()).setArmAngle(held.phoneArm(), matrices);
        ThirdPersonPhoneRenderer.renderInHand(held, matrices, new RenderQueue(vertexConsumers), light);
        matrices.pop();
    }
}
