package com.strenthphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public final class LinearDynamicTexture extends DynamicTexture {
    public LinearDynamicTexture(String name, int width, int height) {
        super(() -> name, new NativeImage(width, height, false));
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    public void register(Identifier id) {
        Minecraft.getInstance().getTextureManager().register(id, this);
    }

    /** Draws a whole registered texture onto the HUD. */
    public static void drawHud(GuiGraphicsExtractor context, Identifier id, int x, int y, int width, int height) {
        context.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0.0f, 0.0f, width, height, width, height);
    }
}
