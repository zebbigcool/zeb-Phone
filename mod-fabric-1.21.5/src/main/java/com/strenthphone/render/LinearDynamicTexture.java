package com.strenthphone.render;

import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;

public final class LinearDynamicTexture extends NativeImageBackedTexture {
    public LinearDynamicTexture(String name, int width, int height) {
        super(() -> name, new NativeImage(width, height, false));
        setFilter(true, false);
    }

    /** Render layers ask for nearest filtering on every draw, so force linear. */
    @Override
    public void setFilter(boolean bilinear, boolean mipmap) {
        super.setFilter(true, mipmap);
    }

    /** Uploading resets the filter. */
    @Override
    public void upload() {
        super.upload();
        setFilter(true, false);
    }
}
