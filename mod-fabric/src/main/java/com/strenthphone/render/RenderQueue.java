package com.strenthphone.render;

import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.util.math.MatrixStack;

/** Lets the phone renderers stay the same on every version. */
public final class RenderQueue {
    @FunctionalInterface
    public interface Geometry {
        void emit(MatrixStack.Entry entry, VertexConsumer consumer);
    }

    private final OrderedRenderCommandQueue queue;

    public RenderQueue(OrderedRenderCommandQueue queue) {
        this.queue = queue;
    }

    public void submitCustom(MatrixStack matrices, RenderLayer layer, Geometry geometry) {
        queue.submitCustom(matrices, layer, geometry::emit);
    }
}
