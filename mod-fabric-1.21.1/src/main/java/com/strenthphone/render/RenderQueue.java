package com.strenthphone.render;

import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;

/** Draws custom geometry straight into 1.21.1's vertex consumers. */
public final class RenderQueue {
    @FunctionalInterface
    public interface Geometry {
        void emit(MatrixStack.Entry entry, VertexConsumer consumer);
    }

    private final VertexConsumerProvider provider;

    public RenderQueue(VertexConsumerProvider provider) {
        this.provider = provider;
    }

    public void submitCustom(MatrixStack matrices, RenderLayer layer, Geometry geometry) {
        geometry.emit(matrices.peek(), provider.getBuffer(layer));
    }
}
