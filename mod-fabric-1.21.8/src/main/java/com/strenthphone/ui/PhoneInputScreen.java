package com.strenthphone.ui;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import net.minecraft.util.StringHelper;

/** Turns this Minecraft version's input events into the same calls for PhoneScreen. */
public abstract class PhoneInputScreen extends Screen {
    public record Press(double x, double y, int button) {
    }

    public record Key(int key) {
    }

    public record Typed(boolean isValidChar, String asString) {
    }

    protected PhoneInputScreen(Text title) {
        super(title);
    }

    protected abstract boolean onClick(Press press, boolean doubled);

    protected abstract boolean onDrag(Press press, double deltaX, double deltaY);

    protected abstract boolean onRelease(Press press);

    protected abstract boolean onKeyDown(Key key);

    protected abstract boolean onKeyUp(Key key);

    protected abstract boolean onChar(Typed typed);

    private int lastButton;
    private int lastKey;
    private int lastScancode;
    private int lastModifiers;
    private char lastChar;

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        lastButton = button;
        return onClick(new Press(x, y, button), false);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double deltaX, double deltaY) {
        lastButton = button;
        return onDrag(new Press(x, y, button), deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        lastButton = button;
        return onRelease(new Press(x, y, button));
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        remember(key, scancode, modifiers);
        return onKeyDown(new Key(key));
    }

    @Override
    public boolean keyReleased(int key, int scancode, int modifiers) {
        remember(key, scancode, modifiers);
        return onKeyUp(new Key(key));
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        lastChar = chr;
        lastModifiers = modifiers;
        return onChar(new Typed(StringHelper.isValidChar(chr), String.valueOf(chr)));
    }

    private void remember(int key, int scancode, int modifiers) {
        lastKey = key;
        lastScancode = scancode;
        lastModifiers = modifiers;
    }

    protected boolean vanillaClick(Press press, boolean doubled) {
        return super.mouseClicked(press.x(), press.y(), lastButton);
    }

    protected boolean vanillaDrag(Press press, double deltaX, double deltaY) {
        return super.mouseDragged(press.x(), press.y(), lastButton, deltaX, deltaY);
    }

    protected boolean vanillaRelease(Press press) {
        return super.mouseReleased(press.x(), press.y(), lastButton);
    }

    protected boolean vanillaKeyDown() {
        return super.keyPressed(lastKey, lastScancode, lastModifiers);
    }

    protected boolean vanillaKeyUp() {
        return super.keyReleased(lastKey, lastScancode, lastModifiers);
    }

    protected boolean vanillaChar() {
        return super.charTyped(lastChar, lastModifiers);
    }

    protected boolean matches(KeyBinding binding) {
        return binding.matchesKey(lastKey, lastScancode);
    }
}
