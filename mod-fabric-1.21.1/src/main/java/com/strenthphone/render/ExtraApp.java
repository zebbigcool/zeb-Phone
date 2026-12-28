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

    /** Called every frame while open; a changed value repaints the screen. */
    int stateHash();
}
