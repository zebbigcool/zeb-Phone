package com.strenthphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/** A texture redrawn by the mod. 26.4 dropped DynamicTexture, so this owns the GPU texture itself. */
public final class LinearDynamicTexture {
    private final NativeImage pixels;
    private final TextureResources resources;

    public LinearDynamicTexture(String name, int width, int height) {
        this.pixels = new NativeImage(width, height, false);
        this.resources = TextureResources.from2dImage(() -> name, pixels,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }

    public NativeImage getPixels() {
        return pixels;
    }

    public void upload() {
        pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.texture());
    }

    public void register(Identifier id) {
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
    }

    /** Draws a whole registered texture onto the HUD. */
    public static void drawHud(GuiGraphicsExtractor context, Identifier id, int x, int y, int width, int height) {
        context.blit(GuiPipeline.TEXTURED, id, x, y, 0.0f, 0.0f, width, height, width, height);
    }
}
