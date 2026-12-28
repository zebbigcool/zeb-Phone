package com.strenthphone.ui;

import net.minecraft.client.gui.Click;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;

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

    private Click lastClick;
    private KeyInput lastKey;
    private CharInput lastChar;

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        lastClick = click;
        return onClick(press(click), doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        lastClick = click;
        return onDrag(press(click), deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        lastClick = click;
        return onRelease(press(click));
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        lastKey = input;
        return onKeyDown(new Key(input.key()));
    }

    @Override
    public boolean keyReleased(KeyInput input) {
        lastKey = input;
        return onKeyUp(new Key(input.key()));
    }

    @Override
    public boolean charTyped(CharInput input) {
        lastChar = input;
        return onChar(new Typed(input.isValidChar(), input.asString()));
    }

    private static Press press(Click click) {
        return new Press(click.x(), click.y(), click.button());
    }

    protected boolean vanillaClick(Press press, boolean doubled) {
        return super.mouseClicked(lastClick, doubled);
    }

    protected boolean vanillaDrag(Press press, double deltaX, double deltaY) {
        return super.mouseDragged(lastClick, deltaX, deltaY);
    }

    protected boolean vanillaRelease(Press press) {
        return super.mouseReleased(lastClick);
    }

    protected boolean vanillaKeyDown() {
        return super.keyPressed(lastKey);
    }

    protected boolean vanillaKeyUp() {
        return super.keyReleased(lastKey);
    }

    protected boolean vanillaChar() {
        return super.charTyped(lastChar);
    }

    protected boolean matches(KeyBinding binding) {
        return binding.matchesKey(lastKey);
    }
}
