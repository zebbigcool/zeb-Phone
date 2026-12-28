package com.strenthphone.render;

import com.strenthphone.StrenthphoneClient;
import com.strenthphone.net.GroupCallMedia;
import com.strenthphone.phone.FaceTimeAppState;
import com.strenthphone.phone.PhoneApp;
import com.strenthphone.phone.PhoneAppState;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** iPhone-style picture in picture: a floating FaceTime window, or a green pill for voice calls. */
public final class CallPip {
    public enum Tap { NONE, FACETIME, PHONE }

    private static final int W = 132;
    private static final int H = 190;
    private static final int MARGIN = 20;
    private static final int TOP = 60;
    private static final int BOTTOM = 64;
    private static final int TAB = 26;
    private static final int PILL_X = 24;
    private static final int PILL_Y = 14;
    private static final int PILL_W = 112;
    private static final int PILL_H = 34;

    /** 0 top left, 1 top right, 2 bottom left, 3 bottom right. */
    private static int corner = 1;
    /** -1 or 1 while tucked away past that edge. */
    private static int stashed = 0;
    private static float x = -1;
    private static float y = -1;
    private static boolean dragging;
    private static boolean moved;
    private static boolean pressedPill;
    private static float grabX;
    private static float grabY;
    private static float startX;
    private static float startY;

    private CallPip() {
    }

    private static boolean videoShowing(PhoneApp openApp) {
        return StrenthphoneClient.faceTimeAppState().isInCall() && openApp != PhoneApp.VIDEO;
    }

    private static boolean pillShowing(PhoneApp openApp) {
        return !StrenthphoneClient.faceTimeAppState().isInCall()
                && StrenthphoneClient.phoneAppState().activeCallUser != null && openApp != PhoneApp.PHONE;
    }

    private static float homeX() {
        if (stashed != 0) {
            return stashed < 0 ? TAB - W : PhoneScreenCanvas.WIDTH - TAB;
        }
        return corner % 2 == 0 ? MARGIN : PhoneScreenCanvas.WIDTH - W - MARGIN;
    }

    private static float homeY() {
        return corner < 2 ? TOP : PhoneScreenCanvas.HEIGHT - H - BOTTOM;
    }

    public static boolean dragging() {
        return dragging || pressedPill;
    }

    public static int left() {
        return Math.round(x);
    }

    public static int top() {
        return Math.round(y);
    }

    public static int width() {
        return W;
    }

    /** Changes whenever the screen needs repainting for this overlay. */
    public static int stateHash(PhoneApp openApp) {
        if (!StrenthphoneClient.faceTimeAppState().isInCall()) {
            stashed = 0;
            corner = 1;
            x = -1;
            dragging = false;
        }
        if (videoShowing(openApp)) {
            return 31 * (31 * Math.round(x) + Math.round(y)) + (int) (System.currentTimeMillis() / 50L);
        }
        return pillShowing(openApp) ? 1 + (int) (System.currentTimeMillis() / 500L) : 0;
    }

    public static boolean press(float mx, float my, PhoneApp openApp) {
        if (videoShowing(openApp)) {
            if (x < 0 || mx < x || mx > x + W || my < y || my > y + H) {
                return false;
            }
            dragging = true;
            moved = false;
            grabX = mx - x;
            grabY = my - y;
            startX = mx;
            startY = my;
            return true;
        }
        if (pillShowing(openApp) && mx >= PILL_X && mx <= PILL_X + PILL_W && my >= PILL_Y - 4 && my <= PILL_Y + PILL_H + 4) {
            pressedPill = true;
            return true;
        }
        return false;
    }

    public static void drag(float mx, float my) {
        if (!dragging) {
            return;
        }
        if (Math.abs(mx - startX) > 8 || Math.abs(my - startY) > 8) {
            moved = true;
        }
        if (moved) {
            x = mx - grabX;
            y = Math.max(TOP, Math.min(PhoneScreenCanvas.HEIGHT - H - BOTTOM, my - grabY));
        }
    }

    public static Tap release() {
        if (pressedPill) {
            pressedPill = false;
            return Tap.PHONE;
        }
        if (!dragging) {
            return Tap.NONE;
        }
        dragging = false;
        if (!moved) {
            if (stashed != 0) {
                stashed = 0;
                return Tap.NONE;
            }
            return Tap.FACETIME;
        }
        // Pushed mostly off an edge: tuck it away. Otherwise snap to the nearest corner.
        float centre = x + W * 0.5f;
        stashed = x < -W * 0.35f ? -1 : x + W > PhoneScreenCanvas.WIDTH + W * 0.35f ? 1 : 0;
        boolean right = centre > PhoneScreenCanvas.WIDTH * 0.5f;
        boolean low = y + H * 0.5f > PhoneScreenCanvas.HEIGHT * 0.5f;
        corner = (low ? 2 : 0) + (right ? 1 : 0);
        return Tap.NONE;
    }

    public static void draw(Graphics2D g, PhoneApp openApp) {
        if (videoShowing(openApp)) {
            drawWindow(g);
        } else if (pillShowing(openApp)) {
            drawPill(g);
        }
    }

    private static void drawWindow(Graphics2D g) {
        if (x < 0 && stashed == 0 && !dragging) {
            x = homeX();
            y = homeY();
        } else if (!dragging) {
            x += (homeX() - x) * 0.35f;
            y += (homeY() - y) * 0.35f;
        }
        int px = Math.round(x);
        int py = Math.round(y);
        g.setColor(new Color(0, 0, 0, 45));
        g.fill(new RoundRectangle2D.Float(px - 3, py + 1, W + 6, H + 8, 28, 28));
        g.setColor(new Color(0, 0, 0, 40));
        g.fill(new RoundRectangle2D.Float(px - 1, py + 2, W + 2, H + 3, 24, 24));

        Shape oldClip = g.getClip();
        g.clip(new RoundRectangle2D.Float(px, py, W, H, 22, 22));
        g.setColor(new Color(0x1A, 0x24, 0x38));
        g.fillRect(px, py, W, H);
        BufferedImage frame = remoteFrame();
        if (frame != null) {
            float scale = Math.max(W / (float) frame.getWidth(), H / (float) frame.getHeight());
            int fw = Math.round(frame.getWidth() * scale);
            int fh = Math.round(frame.getHeight() * scale);
            g.drawImage(frame, px + (W - fw) / 2, py + (H - fh) / 2, fw, fh, null);
        } else {
            String peer = StrenthphoneClient.faceTimeAppState().activeCallUser;
            BufferedImage head = StrenthphoneClient.avatars().getLargeAvatar(peer);
            if (head != null) {
                g.drawImage(head, px + (W - 72) / 2, py + (H - 72) / 2, 72, 72, null);
            }
        }
        g.setClip(oldClip);

        if (stashed != 0 && !dragging) {
            // The chevron tab that stays on screen.
            int cx = stashed < 0 ? px + W - TAB / 2 : px + TAB / 2;
            int cy = py + H / 2;
            g.setColor(new Color(40, 40, 44, 215));
            g.fillRoundRect(cx - TAB / 2, cy - 34, TAB, 68, 14, 14);
            Stroke old = g.getStroke();
            g.setStroke(new BasicStroke(3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Color.WHITE);
            int tip = cx - stashed * 4;
            g.drawLine(tip + stashed * 7, cy - 9, tip, cy);
            g.drawLine(tip, cy, tip + stashed * 7, cy + 9);
            g.setStroke(old);
        }
    }

    private static BufferedImage remoteFrame() {
        if (StrenthphoneClient.relay() == null) {
            return null;
        }
        FaceTimeAppState call = StrenthphoneClient.faceTimeAppState();
        if (call.isRinging()) {
            return null;
        }
        if (call.isGroupCall()) {
            for (GroupCallMedia.PeerView peer : StrenthphoneClient.relay().groupCallPeers()) {
                if (peer.videoFrame() != null) {
                    return peer.videoFrame();
                }
            }
            return null;
        }
        return StrenthphoneClient.relay().remoteVideo();
    }

    private static void drawPill(Graphics2D g) {
        PhoneAppState call = StrenthphoneClient.phoneAppState();
        String label = "Calling";
        if (call.connectedAtMillis > 0) {
            long seconds = Math.max(0, (System.currentTimeMillis() - call.connectedAtMillis) / 1000L);
            label = String.format("%d:%02d", seconds / 60, seconds % 60);
        }
        g.setColor(new Color(0x34, 0xC7, 0x59));
        g.fillRoundRect(PILL_X, PILL_Y, PILL_W, PILL_H, PILL_H, PILL_H);
        g.setColor(Color.WHITE);
        // Handset glyph.
        Stroke old = g.getStroke();
        g.setStroke(new BasicStroke(4.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawArc(PILL_X + 15, PILL_Y + 5, 22, 22, 180, 90);
        g.setStroke(old);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 17));
        g.drawString(label, PILL_X + 46, PILL_Y + 23);
    }
}
