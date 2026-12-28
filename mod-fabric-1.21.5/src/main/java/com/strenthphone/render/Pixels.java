package com.strenthphone.render;

import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;
import java.util.function.Consumer;

/** Image and texture calls that differ between versions. Colors are ARGB. */
public final class Pixels {
    private Pixels() {
    }

    public static int getArgb(NativeImage image, int x, int y) {
        return image.getColorArgb(x, y);
    }

    public static void setArgb(NativeImage image, int x, int y, int color) {
        image.setColorArgb(x, y, color);
    }

    public static NativeImageBackedTexture texture(String name, NativeImage image) {
        return new NativeImageBackedTexture(() -> name, image);
    }

    public static void screenshot(Framebuffer framebuffer, Consumer<NativeImage> consumer) {
        ScreenshotRecorder.takeScreenshot(framebuffer, consumer);
    }

    public static void drawHud(DrawContext context, Identifier texture, int x, int y, int width, int height) {
        context.drawTexture(RenderLayer::getGuiTextured, texture, x, y, 0.0f, 0.0f, width, height, width, height);
    }
}
