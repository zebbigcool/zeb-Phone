package com.strenthphone.render;

import java.awt.*;

/** A self-contained app: it draws itself and handles its own input. */
public interface ExtraApp {
    void draw(Graphics2D g, PhoneAppRenderer.StatusBarDrawer statusBar);

    void click(float mx, float my);

    /** True while a text box has focus; otherwise keys such as L keep their normal job. */
    default boolean typing() {
        return false;
    }

    default void type(String character) {
    }

    default void backspace() {
    }

    default void enter() {
    }

    /** The mouse moved with the left button still down from a click on this app. */
    default void drag(float mx, float my) {
    }

    /** The left button came back up; safe to call when nothing is held. */
    default void release() {
    }

    /** Mouse wheel over the screen; true if the app used it. */
    default boolean scroll(float mx, float my, double amount) {
        return false;
    }

    /** Any key except Escape, before the phone handles it; true if the app used it. */
    default boolean key(int key, int scancode, int modifiers, boolean phoneKey) {
        return false;
    }

    /** Called every frame while open; a changed value repaints the screen. */
    int stateHash();
}
