package com.strenthphone.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;
import java.util.function.Consumer;

/** Image and texture calls that differ between versions. Colors are ARGB. */
public final class Pixels {
    private Pixels() {
    }

    /** NativeImage stores ABGR here; converts ARGB to ABGR and back. */
    private static int swapRedBlue(int color) {
        return (color & 0xFF00FF00) | ((color & 0x00FF0000) >>> 16) | ((color & 0x000000FF) << 16);
    }

    public static int getArgb(NativeImage image, int x, int y) {
        return swapRedBlue(image.getColor(x, y));
    }

    public static void setArgb(NativeImage image, int x, int y, int color) {
        image.setColor(x, y, swapRedBlue(color));
    }

    public static NativeImageBackedTexture texture(String name, NativeImage image) {
        return new NativeImageBackedTexture(image);
    }

    public static void screenshot(Framebuffer framebuffer, Consumer<NativeImage> consumer) {
        consumer.accept(ScreenshotRecorder.takeScreenshot(framebuffer));
    }

    public static void drawHud(DrawContext context, Identifier texture, int x, int y, int width, int height) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        context.drawTexture(texture, x, y, 0.0f, 0.0f, width, height, width, height);
        RenderSystem.disableBlend();
    }
}
