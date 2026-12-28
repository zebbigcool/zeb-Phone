package com.strenthphone.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The screen drawing hooks, whose shape differs between versions. */
public abstract class PhoneScreenBase extends Screen {
    protected PhoneScreenBase(Component title) {
        super(title);
    }

    protected abstract void drawPhone(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta);

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        drawPhone(context, mouseX, mouseY, delta);
    }
}
