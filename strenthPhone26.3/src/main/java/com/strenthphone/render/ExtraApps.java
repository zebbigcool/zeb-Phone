package com.strenthphone.render;

import com.strenthphone.ui.PhoneApp;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;

public final class ExtraApps {
    /** Something only the phone screen can do, asked for by an app. */
    public enum Kind { MESSAGE, CALL, FACETIME }

    public record Action(Kind kind, String username) {}

    private static final FindMyApp FIND_MY = new FindMyApp();
    private static final StrangerApp STRANGERS = new StrangerApp();
    private static final BrowserApp BROWSER = new BrowserApp("about:start", true);
    private static final BrowserApp YOUTUBE = new BrowserApp("https://www.youtube.com/", false);
    private static final BrowserApp TIKTOK = new BrowserApp("https://www.tiktok.com/", false);
    /** The left mouse button as this version's web engine numbers it. */
    static final int LEFT_BUTTON = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
    private static Action pending;

    private ExtraApps() {
    }

    public static ExtraApp get(PhoneApp app) {
        if (app == PhoneApp.FIND_MY) {
            return FIND_MY;
        }
        if (app == PhoneApp.BROWSER) {
            return BROWSER;
        }
        if (app == PhoneApp.YOUTUBE) {
            return YOUTUBE;
        }
        if (app == PhoneApp.TIKTOK) {
            return TIKTOK;
        }
        return app == PhoneApp.STRANGERS ? STRANGERS : null;
    }

    static void request(Kind kind, String username) {
        pending = new Action(kind, username);
    }

    public static Action takeAction() {
        Action action = pending;
        pending = null;
        return action;
    }

    public static void strangerAudio(com.google.gson.JsonArray packets) {
        STRANGERS.hear(packets);
    }

    /** Runs every game tick, whether or not the phone is out. */
    public static void tick(String server, String dimension, double x, double y, double z) {
        FIND_MY.tick(server, dimension, x, y, z);
        STRANGERS.tick();
        BROWSER.tick();
        YOUTUBE.tick();
        TIKTOK.tick();
    }

    static String clipboard() {
        return net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard();
    }

    static void text(Graphics2D g, String s, int size, int style, Color color, int x, int y) {
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.setColor(color);
        g.drawString(s, x, y);
    }

    static void centred(Graphics2D g, String s, int size, int style, Color color, int cx, int y) {
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.setColor(color);
        g.drawString(s, cx - g.getFontMetrics().stringWidth(s) / 2, y);
    }

    static void button(Graphics2D g, String label, int x, int y, int w, int h, Color fill, Color ink) {
        g.setColor(fill);
        g.fill(new RoundRectangle2D.Float(x, y, w, h, 24, 24));
        centred(g, label, 17, Font.BOLD, ink, x + w / 2, y + h / 2 + 6);
    }

    static boolean in(float mx, float my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static void homeBar(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 190));
        g.fillRoundRect((PhoneScreenCanvas.WIDTH - 178) / 2, PhoneScreenCanvas.HEIGHT - 26, 178, 9, 9, 9);
    }
}
