package com.strenthphone.render;

import com.strenthphone.StrenthphoneClient;
import com.strenthphone.phone.MessagesDataStore;
import com.strenthphone.phone.PhoneDataStore;
import com.strenthphone.phone.PhotoLibraryStore;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/** iPhone-style share sheet: send photos and videos to several people and group chats at once. */
public final class ShareSheet {
    private static final int TOP = 250;
    private static final int LIST_TOP = TOP + 176;
    private static final int COLS = 4;
    private static final int CELL_H = 108;
    private static final int ROWS = 2;
    private static final int PER_PAGE = COLS * ROWS;
    private static final int SEND_Y = LIST_TOP + ROWS * CELL_H + 14;
    private static final int MAX_TARGETS = 8;

    /** A person (groupId null) or a group chat. */
    private record Target(String name, String groupId) {
        String key() {
            return groupId == null ? name.toLowerCase(Locale.ENGLISH) : "group:" + groupId;
        }
    }

    private static final List<String> files = new ArrayList<>();
    private static final LinkedHashMap<String, Target> selected = new LinkedHashMap<>();
    private static final List<Target> typedTargets = new ArrayList<>();
    private static String typed = "";
    private static int page = 0;
    private static String sentNotice = "";
    private static long noticeUntil = 0L;

    private ShareSheet() {
    }

    public static boolean isOpen() {
        return !files.isEmpty();
    }

    public static void open(Collection<String> fileNames) {
        close();
        files.addAll(fileNames);
    }

    public static void close() {
        files.clear();
        selected.clear();
        typedTargets.clear();
        typed = "";
        page = 0;
    }

    public static int stateHash() {
        boolean notice = System.currentTimeMillis() < noticeUntil;
        return Objects.hash(files, selected.keySet(), typed, page, notice, typedTargets.size());
    }

    private static List<Target> targets() {
        LinkedHashMap<String, Target> all = new LinkedHashMap<>();
        for (Target t : typedTargets) {
            all.put(t.key(), t);
        }
        for (MessagesDataStore.ConversationThread thread : StrenthphoneClient.messages().threads()) {
            Target t = thread.isGroupThread()
                    ? new Target(thread.displayName(), thread.groupId)
                    : new Target(thread.username, null);
            all.putIfAbsent(t.key(), t);
        }
        for (PhoneDataStore.MutualContact c : StrenthphoneClient.phoneData().contacts()) {
            Target t = new Target(c.username(), null);
            all.putIfAbsent(t.key(), t);
        }
        return new ArrayList<>(all.values());
    }

    private static int cellX(int i) {
        return 16 + (i % COLS) * ((PhoneScreenCanvas.WIDTH - 32) / COLS);
    }

    private static int cellY(int i) {
        return LIST_TOP + (i / COLS) * CELL_H;
    }

    public static void draw(Graphics2D g) {
        int w = PhoneScreenCanvas.WIDTH;
        int h = PhoneScreenCanvas.HEIGHT;
        if (!isOpen()) {
            if (System.currentTimeMillis() < noticeUntil) {
                g.setColor(new Color(20, 20, 24, 220));
                g.fillRoundRect(60, 130, w - 120, 44, 44, 44);
                text(g, sentNotice, 16, Font.BOLD, Color.WHITE, w / 2, 158);
            }
            return;
        }
        g.setColor(new Color(0, 0, 0, 110));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(0xF2, 0xF2, 0xF7));
        g.fillRoundRect(0, TOP, w, h - TOP + 40, 44, 44);

        PhotoLibraryStore store = StrenthphoneClient.photos();
        PhotoLibraryStore.PhotoEntry first = store.findByName(files.get(0));
        BufferedImage thumb = first == null ? null : store.getGridThumbnail(first);
        if (thumb != null) {
            Shape clip = g.getClip();
            g.clip(new RoundRectangle2D.Float(22, TOP + 20, 68, 68, 16, 16));
            g.drawImage(thumb, 22, TOP + 20, 68, 68, null);
            g.setClip(clip);
        }
        String what = files.size() > 1 ? files.size() + " Items" : first != null && first.video() ? "1 Video" : "1 Photo";
        left(g, what, 19, Font.BOLD, Color.BLACK, 104, TOP + 48);
        left(g, first != null && first.video() ? "Videos send up to 15 seconds" : "Encrypted", 14, Font.PLAIN, Color.GRAY, 104, TOP + 72);
        g.setColor(new Color(0xE3, 0xE3, 0xE9));
        g.fill(new Ellipse2D.Float(w - 58, TOP + 18, 36, 36));
        text(g, "\u00d7", 24, Font.PLAIN, Color.DARK_GRAY, w - 40, TOP + 44);

        g.setColor(Color.WHITE);
        g.fillRoundRect(20, TOP + 106, w - 40, 46, 16, 16);
        left(g, typed.isEmpty() ? "Add a username, then Enter" : typed + "|", 17, Font.PLAIN,
                typed.isEmpty() ? Color.GRAY : Color.BLACK, 36, TOP + 135);

        List<Target> list = targets();
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < list.size(); i++) {
            Target t = list.get(page * PER_PAGE + i);
            int cw = (w - 32) / COLS;
            int cx = cellX(i) + cw / 2;
            int cy = cellY(i);
            BufferedImage head = t.groupId() == null ? StrenthphoneClient.avatars().getSmallAvatar(t.name()) : null;
            g.setColor(new Color(0xC7, 0xC7, 0xCC));
            g.fill(new Ellipse2D.Float(cx - 30, cy, 60, 60));
            if (head != null) {
                Shape clip = g.getClip();
                g.clip(new Ellipse2D.Float(cx - 30, cy, 60, 60));
                g.drawImage(head, cx - 30, cy, 60, 60, null);
                g.setClip(clip);
            } else {
                text(g, t.name().isEmpty() ? "?" : t.name().substring(0, 1).toUpperCase(Locale.ENGLISH), 26, Font.BOLD, Color.WHITE, cx, cy + 39);
            }
            if (selected.containsKey(t.key())) {
                g.setColor(new Color(0x00, 0x7A, 0xFF));
                g.fill(new Ellipse2D.Float(cx + 10, cy + 38, 24, 24));
                Stroke old = g.getStroke();
                g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(Color.WHITE);
                g.drawLine(cx + 16, cy + 50, cx + 20, cy + 55);
                g.drawLine(cx + 20, cy + 55, cx + 28, cy + 45);
                g.setStroke(old);
            }
            String name = t.name().length() > 11 ? t.name().substring(0, 10) + "\u2026" : t.name();
            text(g, name, 13, Font.PLAIN, Color.BLACK, cx, cy + 80);
            if (t.groupId() != null) {
                text(g, "Group", 11, Font.PLAIN, Color.GRAY, cx, cy + 95);
            }
        }
        if (list.isEmpty()) {
            text(g, "Type a username to send", 16, Font.PLAIN, Color.GRAY, w / 2, LIST_TOP + 60);
        }
        if (pages > 1) {
            text(g, "\u2039   " + (page + 1) + " of " + pages + "   \u203a", 18, Font.BOLD, new Color(0x00, 0x7A, 0xFF), w / 2, SEND_Y - 2);
        }
        g.setColor(selected.isEmpty() ? new Color(0xB9, 0xB9, 0xC0) : new Color(0x00, 0x7A, 0xFF));
        g.fillRoundRect(24, SEND_Y + 14, w - 48, 52, 26, 26);
        String label = selected.isEmpty() ? "Choose who to send to" : selected.size() == 1 ? "Send" : "Send Separately (" + selected.size() + ")";
        text(g, label, 19, Font.BOLD, Color.WHITE, w / 2, SEND_Y + 47);
    }

    /** Takes every click while open. */
    public static void click(float mx, float my) {
        int w = PhoneScreenCanvas.WIDTH;
        if (my < TOP || (mx >= w - 62 && my <= TOP + 58)) {
            close();
            return;
        }
        List<Target> list = targets();
        if (my >= SEND_Y + 14 && my <= SEND_Y + 66) {
            send();
            return;
        }
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        if (pages > 1 && my >= SEND_Y - 22 && my < SEND_Y + 12) {
            page = Math.floorMod(page + (mx < w / 2f ? -1 : 1), pages);
            return;
        }
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < list.size(); i++) {
            int cw = (w - 32) / COLS;
            if (mx >= cellX(i) && mx < cellX(i) + cw && my >= cellY(i) && my < cellY(i) + CELL_H) {
                Target t = list.get(page * PER_PAGE + i);
                if (selected.remove(t.key()) == null && selected.size() < MAX_TARGETS) {
                    selected.put(t.key(), t);
                }
                return;
            }
        }
    }

    public static void type(String character) {
        if (typed.length() < 16 && character.matches("\\w")) {
            typed += character;
        }
    }

    public static void backspace() {
        if (!typed.isEmpty()) {
            typed = typed.substring(0, typed.length() - 1);
        }
    }

    public static void enter() {
        if (!typed.matches("\\w{1,16}") || selected.size() >= MAX_TARGETS) {
            return;
        }
        Target t = new Target(typed, null);
        typedTargets.removeIf(x -> x.key().equals(t.key()));
        typedTargets.add(0, t);
        selected.put(t.key(), t);
        typed = "";
        page = 0;
    }

    private static void send() {
        if (selected.isEmpty() || StrenthphoneClient.relay() == null) {
            return;
        }
        PhotoLibraryStore store = StrenthphoneClient.photos();
        MessagesDataStore messages = StrenthphoneClient.messages();
        String selfName = ContactsAppRenderer.localPlayerName();
        for (Target t : selected.values()) {
            for (String file : files) {
                PhotoLibraryStore.PhotoEntry entry = store.findByName(file);
                if (entry == null) {
                    continue;
                }
                if (t.groupId() != null) {
                    String id = messages.sendGroupPhotoMessage(t.groupId(), entry.fileName(), selfName);
                    StrenthphoneClient.relay().sendGroupPhotoMessageAsync(t.groupId(), id, entry.path(), "", null);
                } else {
                    String id = messages.sendPhotoMessage(t.name(), entry.fileName());
                    StrenthphoneClient.relay().sendPhotoMessageAsync(t.name(), id, entry.path(), "", null);
                }
            }
        }
        sentNotice = "Sending\u2026 check Messages";
        noticeUntil = System.currentTimeMillis() + 2500L;
        close();
    }

    private static void left(Graphics2D g, String s, int size, int style, Color color, int x, int y) {
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.setColor(color);
        g.drawString(s, x, y);
    }

    private static void text(Graphics2D g, String s, int size, int style, Color color, int cx, int y) {
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.setColor(color);
        g.drawString(s, cx - g.getFontMetrics().stringWidth(s) / 2, y);
    }
}
