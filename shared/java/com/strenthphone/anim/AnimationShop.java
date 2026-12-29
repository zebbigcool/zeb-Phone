package com.strenthphone.anim;

import com.strenthphone.StrenthphoneClient;
import com.strenthphone.config.PhoneConfig;
import com.strenthphone.render.PhoneAppRenderer;
import com.strenthphone.render.PhoneScreenCanvas;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/** The page that downloads and picks animations; reached from the App Store and from Settings. */
public final class AnimationShop {
    private static final Color BLUE = new Color(0x00, 0x7A, 0xFF);
    private static final Color TEXT = new Color(0x11, 0x13, 0x18);
    private static final Color GREY = new Color(0x8E, 0x8E, 0x93);
    private static final int TOP = 124;
    private static final int LABEL_H = 30;
    private static final int ROW_H = 50;

    /** True while the App Store is showing this page. */
    public static boolean openInStore;
    private static int revision;

    private AnimationShop() {
    }

    public static int stateHash() {
        return revision * 2 + (openInStore ? 1 : 0);
    }

    public static void draw(Graphics2D g, PhoneAppRenderer.StatusBarDrawer statusBar) {
        PhoneConfig cfg = StrenthphoneClient.config();
        int w = PhoneScreenCanvas.WIDTH;
        g.setColor(new Color(0xF2, 0xF2, 0xF7));
        g.fillRect(0, 0, w, PhoneScreenCanvas.HEIGHT);
        statusBar.draw(g, true, true);
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(20, 66, 42, 42));
        g.setColor(TEXT);
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawPolyline(new int[]{44, 36, 44}, new int[]{78, 87, 96}, 3);
        text(g, "Animations", 30, Font.BOLD, TEXT, 76, 98);

        int y = TOP;
        for (PhoneAnims.Slot slot : PhoneAnims.Slot.values()) {
            text(g, slot.title.toUpperCase(), 13, Font.BOLD, GREY, 36, y + 21);
            y += LABEL_H;
            for (PhoneAnims.Anim a : PhoneAnims.ALL) {
                if (a.slot() != slot) {
                    continue;
                }
                g.setColor(Color.WHITE);
                g.fill(new RoundRectangle2D.Float(20, y + 2, w - 40, ROW_H - 4, 16, 16));
                text(g, a.name(), 17, Font.BOLD, TEXT, 36, y + 22);
                text(g, a.about(), 13, Font.PLAIN, GREY, 36, y + 40);
                boolean using = PhoneAnims.chosen(slot) == a;
                boolean owned = a.id().isEmpty() || cfg.ownsAnimation(a.id());
                String label = using ? "IN USE" : owned ? "USE" : "GET";
                g.setColor(using ? BLUE : new Color(0xE9, 0xE9, 0xEE));
                g.fill(new RoundRectangle2D.Float(w - 120, y + 10, 84, 30, 30, 30));
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
                g.setColor(using ? Color.WHITE : BLUE);
                g.drawString(label, w - 78 - g.getFontMetrics().stringWidth(label) / 2, y + 30);
                y += ROW_H;
            }
        }
        g.setColor(TEXT);
        g.fill(new RoundRectangle2D.Float(w / 2f - 70, PhoneScreenCanvas.HEIGHT - 16, 140, 5, 5, 5));
    }

    /** The App Store's Today card that leads here. */
    public static void drawCard(Graphics2D g, int x, int y, int width, int height) {
        g.setPaint(new GradientPaint(x, y, new Color(0x5B, 0x4B, 0xE0), x + width, y + height, new Color(0x16, 0xA6, 0xC9)));
        g.fill(new RoundRectangle2D.Float(x, y, width, height, 22, 22));
        text(g, "NEW FOR YOUR PHONE", 11, Font.BOLD, new Color(255, 255, 255, 210), x + 22, y + 34);
        text(g, "Animations", 24, Font.BOLD, Color.WHITE, x + 22, y + 72);
        text(g, "New ways to take it out, hold it and put it away", 15, Font.PLAIN, Color.WHITE, x + 22, y + 100);
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(x + 22, y + height - 52, 92, 32, 32, 32));
        text(g, "BROWSE", 13, Font.BOLD, new Color(0x3C, 0x3C, 0xB0), x + 41, y + height - 31);
    }

    /** Returns true when the back button was pressed. */
    public static boolean click(float mx, float my) {
        if (mx >= 12 && mx <= 72 && my >= 58 && my <= 116) {
            return true;
        }
        PhoneConfig cfg = StrenthphoneClient.config();
        int y = TOP;
        for (PhoneAnims.Slot slot : PhoneAnims.Slot.values()) {
            y += LABEL_H;
            for (PhoneAnims.Anim a : PhoneAnims.ALL) {
                if (a.slot() != slot) {
                    continue;
                }
                if (mx >= 20 && mx <= PhoneScreenCanvas.WIDTH - 20 && my >= y && my < y + ROW_H) {
                    cfg.chooseAnimation(slot.name(), a.id());
                    revision++;
                    PhoneAnims.replay();
                    return false;
                }
                y += ROW_H;
            }
        }
        return false;
    }

    private static void text(Graphics2D g, String s, int size, int style, Color color, int x, int y) {
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.setColor(color);
        g.drawString(s, x, y);
    }
}
