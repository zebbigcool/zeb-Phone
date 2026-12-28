package com.strenthphone.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.strenthphone.StrenthphoneClient;
import net.fabricmc.loader.api.FabricLoader;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.List;

/** Where everyone who shares their location on this Minecraft server is. */
final class FindMyApp implements ExtraApp {
    private static final int MAP_X = 20;
    private static final int MAP_Y = 168;
    private static final int MAP_W = PhoneScreenCanvas.WIDTH - 40;
    private static final int MAP_H = 330;
    private static final int LIST_Y = MAP_Y + MAP_H + 14;
    private static final int ROW = 56;
    private static final int SHEET_Y = 430;

    private record Person(String uuid, String name, String dimension, int x, int y, int z) {}

    private final Path consentFile = FabricLoader.getInstance().getConfigDir().resolve("strenthphone-findmy.txt");
    /** null until the player has answered. */
    private Boolean sharing = load();
    private volatile List<Person> people = List.of();
    private volatile String world = "";
    private String dimension = "";
    private int x;
    private int y;
    private int z;
    private long lastPoll;
    private long lastOpen;
    private int page;
    private Person selected;
    private String notice = "";

    private Boolean load() {
        try {
            return Files.exists(consentFile) ? Files.readString(consentFile).trim().equals("share") : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void setSharing(boolean share) {
        sharing = share;
        lastPoll = 0;
        try {
            Files.createDirectories(consentFile.getParent());
            Files.writeString(consentFile, share ? "share" : "off");
        } catch (Exception ignored) {
        }
    }

    void tick(String server, String dimensionText, double px, double py, double pz) {
        String key = "";
        if (server != null && !server.isBlank()) {
            try {
                String address = server.trim().toLowerCase(Locale.ENGLISH).replaceAll(":25565$", "").replaceAll("\\.$", "");
                key = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(address.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
            } catch (Exception ignored) {
            }
        }
        if (!key.equals(world)) {
            world = key;
            people = List.of();
            selected = null;
        }
        dimension = dimensionText == null ? "" : dimensionText;
        x = (int) Math.floor(px);
        y = (int) Math.floor(py);
        z = (int) Math.floor(pz);

        long now = System.currentTimeMillis();
        boolean share = Boolean.TRUE.equals(sharing);
        boolean looking = now - lastOpen < 3_000;
        // Keep the location fresh while sharing; otherwise only ask while the app is open.
        if (world.isEmpty() || (!share && !looking) || now - lastPoll < (looking ? 1_500 : 5_000)
                || StrenthphoneClient.relay() == null) {
            return;
        }
        lastPoll = now;
        String query = "/v1/findmy?world=" + world + "&share=" + (share ? "1" : "0");
        if (share) {
            query += "&x=" + x + "&y=" + y + "&z=" + z + "&dimension=" + URLEncoder.encode(dimension, StandardCharsets.UTF_8);
        }
        String asked = world;
        StrenthphoneClient.relay().apiGetAsync(query, reply -> {
            if (!asked.equals(world) || !reply.has("players")) {
                return;
            }
            List<Person> next = new ArrayList<>();
            for (JsonElement element : reply.getAsJsonArray("players")) {
                JsonObject p = element.getAsJsonObject();
                next.add(new Person(p.get("uuid").getAsString(), p.get("username").getAsString(),
                        p.get("dimension").getAsString(), p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt()));
            }
            next.sort(Comparator.comparingLong(this::distance));
            people = next;
        });
    }

    private long distance(Person p) {
        if (!p.dimension().equals(dimension)) {
            return Long.MAX_VALUE;
        }
        return Math.round(Math.hypot(p.x() - x, p.z() - z));
    }

    private static String dimensionName(String id) {
        String name = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return name.startsWith("the ") ? name.substring(4) : name;
    }

    /** Screen position of each head in the current dimension. North is up. */
    private Map<Person, Point> layout(List<Person> list) {
        double reach = 32;
        for (Person p : list) {
            if (p.dimension().equals(dimension)) {
                reach = Math.max(reach, Math.max(Math.abs(p.x() - x), Math.abs(p.z() - z)));
            }
        }
        double scale = (Math.min(MAP_W, MAP_H) / 2.0 - 34) / reach;
        Map<Person, Point> points = new LinkedHashMap<>();
        for (Person p : list) {
            if (p.dimension().equals(dimension)) {
                points.put(p, new Point((int) (MAP_X + MAP_W / 2 + (p.x() - x) * scale),
                        (int) (MAP_Y + MAP_H / 2 + (p.z() - z) * scale)));
            }
        }
        return points;
    }

    private void head(Graphics2D g, String name, int cx, int cy, int size) {
        BufferedImage head = StrenthphoneClient.avatars().getSmallAvatar(name);
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(cx - size / 2f - 3, cy - size / 2f - 3, size + 6, size + 6));
        Shape clip = g.getClip();
        g.clip(new Ellipse2D.Float(cx - size / 2f, cy - size / 2f, size, size));
        g.setColor(new Color(0x8E, 0x8E, 0x93));
        g.fillRect(cx - size / 2, cy - size / 2, size, size);
        if (head != null) {
            g.drawImage(head, cx - size / 2, cy - size / 2, size, size, null);
        }
        g.setClip(clip);
    }

    @Override
    public void draw(Graphics2D g, PhoneAppRenderer.StatusBarDrawer statusBar) {
        int w = PhoneScreenCanvas.WIDTH;
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, PhoneScreenCanvas.HEIGHT);
        statusBar.draw(g, true, true);
        ExtraApps.text(g, "Find My", 32, Font.BOLD, Color.BLACK, 24, 100);
        boolean share = Boolean.TRUE.equals(sharing);
        ExtraApps.button(g, share ? "Sharing: On" : "Sharing: Off", w - 170, 72, 150, 40,
                share ? new Color(0x34, 0xC7, 0x59) : new Color(0xE5, 0xE5, 0xEA), share ? Color.WHITE : Color.BLACK);

        if (sharing == null) {
            ExtraApps.centred(g, "Share your location?", 24, Font.BOLD, Color.BLACK, w / 2, 300);
            ExtraApps.centred(g, "People on this Minecraft server using", 16, Font.PLAIN, Color.GRAY, w / 2, 340);
            ExtraApps.centred(g, "Zeb Phone will see your coordinates.", 16, Font.PLAIN, Color.GRAY, w / 2, 362);
            ExtraApps.centred(g, "You can turn this off at any time.", 16, Font.PLAIN, Color.GRAY, w / 2, 384);
            ExtraApps.button(g, "Share My Location", 60, 430, w - 120, 54, new Color(0x00, 0x7A, 0xFF), Color.WHITE);
            ExtraApps.button(g, "Not Now", 60, 496, w - 120, 54, new Color(0xE5, 0xE5, 0xEA), Color.BLACK);
            ExtraApps.homeBar(g);
            return;
        }
        ExtraApps.text(g, world.isEmpty() ? "Join a multiplayer server to use Find My"
                : "You: " + x + ", " + y + ", " + z + " \u00b7 " + dimensionName(dimension), 15, Font.PLAIN, Color.GRAY, 24, 142);

        g.setColor(new Color(0xE8, 0xF0, 0xE0));
        g.fillRoundRect(MAP_X, MAP_Y, MAP_W, MAP_H, 28, 28);
        g.setColor(new Color(0xD3, 0xDE, 0xC9));
        for (int gx = MAP_X + 40; gx < MAP_X + MAP_W; gx += 40) {
            g.drawLine(gx, MAP_Y + 4, gx, MAP_Y + MAP_H - 4);
        }
        for (int gy = MAP_Y + 40; gy < MAP_Y + MAP_H; gy += 40) {
            g.drawLine(MAP_X + 4, gy, MAP_X + MAP_W - 4, gy);
        }
        ExtraApps.centred(g, "N", 16, Font.BOLD, new Color(0xC0, 0x30, 0x30), MAP_X + MAP_W / 2, MAP_Y + 22);
        g.setColor(Color.WHITE);
        g.fillOval(MAP_X + MAP_W / 2 - 11, MAP_Y + MAP_H / 2 - 11, 22, 22);
        g.setColor(new Color(0x00, 0x7A, 0xFF));
        g.fillOval(MAP_X + MAP_W / 2 - 8, MAP_Y + MAP_H / 2 - 8, 16, 16);

        List<Person> list = people;
        layout(list).forEach((p, at) -> {
            head(g, p.name(), at.x, at.y, 36);
            ExtraApps.centred(g, p.name(), 12, Font.BOLD, Color.BLACK, at.x, at.y + 33);
        });

        int perPage = (PhoneScreenCanvas.HEIGHT - 60 - LIST_Y) / ROW;
        int pages = Math.max(1, (list.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        if (list.isEmpty() && !world.isEmpty()) {
            ExtraApps.centred(g, "No one else is sharing here yet", 16, Font.PLAIN, Color.GRAY, w / 2, LIST_Y + 40);
        }
        for (int i = 0; i < perPage && page * perPage + i < list.size(); i++) {
            Person p = list.get(page * perPage + i);
            int top = LIST_Y + i * ROW;
            head(g, p.name(), 46, top + ROW / 2, 36);
            ExtraApps.text(g, p.name(), 17, Font.BOLD, Color.BLACK, 78, top + 24);
            String where = p.x() + ", " + p.y() + ", " + p.z() + (p.dimension().equals(dimension)
                    ? " \u00b7 " + distance(p) + " blocks" : " \u00b7 " + dimensionName(p.dimension()));
            ExtraApps.text(g, where, 13, Font.PLAIN, Color.GRAY, 78, top + 44);
        }
        if (pages > 1) {
            ExtraApps.centred(g, "\u2039  " + (page + 1) + " of " + pages + "  \u203a", 16, Font.BOLD,
                    new Color(0x00, 0x7A, 0xFF), w / 2, PhoneScreenCanvas.HEIGHT - 40);
        }

        if (selected != null) {
            g.setColor(new Color(0, 0, 0, 100));
            g.fillRect(0, 0, w, PhoneScreenCanvas.HEIGHT);
            g.setColor(new Color(0xF2, 0xF2, 0xF7));
            g.fillRoundRect(0, SHEET_Y, w, PhoneScreenCanvas.HEIGHT - SHEET_Y + 40, 44, 44);
            head(g, selected.name(), 58, SHEET_Y + 56, 60);
            ExtraApps.text(g, selected.name(), 22, Font.BOLD, Color.BLACK, 102, SHEET_Y + 50);
            ExtraApps.text(g, selected.x() + ", " + selected.y() + ", " + selected.z(), 15, Font.PLAIN, Color.GRAY, 102, SHEET_Y + 74);
            Color blue = new Color(0x00, 0x7A, 0xFF);
            int bw = (w - 64) / 3;
            ExtraApps.button(g, "Message", 20, SHEET_Y + 104, bw, 54, Color.WHITE, blue);
            ExtraApps.button(g, "Call", 32 + bw, SHEET_Y + 104, bw, 54, Color.WHITE, blue);
            ExtraApps.button(g, "FaceTime", 44 + bw * 2, SHEET_Y + 104, bw, 54, Color.WHITE, blue);
            ExtraApps.button(g, "Add Friend", 20, SHEET_Y + 172, w - 40, 50, Color.WHITE, blue);
            ExtraApps.button(g, "Report", 20, SHEET_Y + 232, w - 40, 50, Color.WHITE, new Color(0xFF, 0x3B, 0x30));
            ExtraApps.button(g, "Block", 20, SHEET_Y + 292, w - 40, 50, Color.WHITE, new Color(0xFF, 0x3B, 0x30));
            ExtraApps.centred(g, notice, 14, Font.PLAIN, Color.GRAY, w / 2, SHEET_Y + 362);
        }
        ExtraApps.homeBar(g);
    }

    @Override
    public void click(float mx, float my) {
        int w = PhoneScreenCanvas.WIDTH;
        if (selected != null) {
            clickSheet(mx, my);
            return;
        }
        if (ExtraApps.in(mx, my, w - 170, 72, 150, 40)) {
            setSharing(!Boolean.TRUE.equals(sharing));
            return;
        }
        if (sharing == null) {
            if (ExtraApps.in(mx, my, 60, 430, w - 120, 54)) {
                setSharing(true);
            } else if (ExtraApps.in(mx, my, 60, 496, w - 120, 54)) {
                setSharing(false);
            }
            return;
        }
        List<Person> list = people;
        for (Map.Entry<Person, Point> entry : layout(list).entrySet()) {
            if (entry.getValue().distance(mx, my) <= 24) {
                select(entry.getKey());
                return;
            }
        }
        int perPage = (PhoneScreenCanvas.HEIGHT - 60 - LIST_Y) / ROW;
        if (list.size() > perPage && my >= PhoneScreenCanvas.HEIGHT - 58) {
            int pages = (list.size() + perPage - 1) / perPage;
            page = Math.floorMod(page + (mx < w / 2f ? -1 : 1), pages);
            return;
        }
        int row = (int) ((my - LIST_Y) / ROW);
        if (my >= LIST_Y && row < perPage && page * perPage + row < list.size()) {
            select(list.get(page * perPage + row));
        }
    }

    private void select(Person p) {
        selected = p;
        notice = "";
    }

    private void clickSheet(float mx, float my) {
        int w = PhoneScreenCanvas.WIDTH;
        String name = selected.name();
        int bw = (w - 64) / 3;
        if (my < SHEET_Y) {
            selected = null;
        } else if (ExtraApps.in(mx, my, 20, SHEET_Y + 104, bw, 54)) {
            ExtraApps.request(ExtraApps.Kind.MESSAGE, name);
            selected = null;
        } else if (ExtraApps.in(mx, my, 32 + bw, SHEET_Y + 104, bw, 54)) {
            ExtraApps.request(ExtraApps.Kind.CALL, name);
            selected = null;
        } else if (ExtraApps.in(mx, my, 44 + bw * 2, SHEET_Y + 104, bw, 54)) {
            ExtraApps.request(ExtraApps.Kind.FACETIME, name);
            selected = null;
        } else if (ExtraApps.in(mx, my, 20, SHEET_Y + 172, w - 40, 50)) {
            notice = "Sending request\u2026";
            StrenthphoneClient.relay().sendFriendRequestAsync(name, (ok, message) -> notice = message);
        } else if (ExtraApps.in(mx, my, 20, SHEET_Y + 232, w - 40, 50)) {
            StrenthphoneClient.relay().apiPostAsync("/v1/users/" + selected.uuid() + "/report");
            notice = "Report sent to the server owner";
        } else if (ExtraApps.in(mx, my, 20, SHEET_Y + 292, w - 40, 50)) {
            StrenthphoneClient.relay().blockPlayerAsync(name);
            List<Person> rest = new ArrayList<>(people);
            rest.remove(selected);
            people = rest;
            selected = null;
        }
    }

    @Override
    public int stateHash() {
        lastOpen = System.currentTimeMillis();
        return Objects.hash(sharing, people, selected, page, notice, world, x, y, z, dimension,
                StrenthphoneClient.avatars().version());
    }
}
