package com.strenthphone.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.strenthphone.StrenthphoneClient;
import com.strenthphone.audio.CallAudio;

import java.awt.*;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;

/** Random one-to-one chat. Names stay hidden until their owner reveals them. */
final class StrangerApp implements ExtraApp {
    private static final Color BLUE = new Color(0x00, 0x7A, 0xFF);
    private static final Color RED = new Color(0xFF, 0x3B, 0x30);
    private static final Color GREY = new Color(0xE5, 0xE5, 0xEA);
    private static final int INPUT_Y = PhoneScreenCanvas.HEIGHT - 104;

    private record Line(boolean you, String text) {}

    private volatile String state = "idle";
    private volatile List<Line> lines = List.of();
    private volatile boolean youRevealed;
    private volatile String strangerName;
    private boolean joined;
    private String draft = "";
    private long lastPoll;
    private long lastOpen;
    /** Set by tapping the message box. */
    private boolean typing;
    /** Live only while a chat is on screen. */
    private volatile CallAudio audio;
    private boolean muted;

    private void send(String action, String text) {
        if (StrenthphoneClient.relay() == null) {
            return;
        }
        String query = "/v1/random?action=" + action;
        if (text != null) {
            query += "&text=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
        }
        lastPoll = System.currentTimeMillis();
        StrenthphoneClient.relay().apiGetAsync(query, this::read);
    }

    private void read(JsonObject reply) {
        if (!joined || !reply.has("state")) {
            return;
        }
        state = reply.get("state").getAsString();
        List<Line> next = new ArrayList<>();
        if (reply.has("messages")) {
            for (JsonElement element : reply.getAsJsonArray("messages")) {
                JsonObject m = element.getAsJsonObject();
                next.add(new Line(m.get("you").getAsBoolean(), m.get("text").getAsString()));
            }
        }
        lines = next;
        youRevealed = reply.has("youRevealed") && reply.get("youRevealed").getAsBoolean();
        strangerName = reply.has("strangerName") && !reply.get("strangerName").isJsonNull()
                ? reply.get("strangerName").getAsString() : null;
    }

    private void leave() {
        stopVoice();
        if (joined) {
            joined = false;
            send("leave", null);
        }
        state = "idle";
        lines = List.of();
        strangerName = null;
        youRevealed = false;
        draft = "";
    }

    private void startVoice() {
        // Server relays the sound, so neither side learns who or where the other is.
        List<String> batch = new ArrayList<>();
        CallAudio voice = new CallAudio(frame -> {
            batch.add(Base64.getEncoder().encodeToString(frame));
            if (batch.size() >= 3) {
                JsonObject out = new JsonObject();
                out.addProperty("type", "RANDOM_AUDIO");
                JsonArray packets = new JsonArray();
                batch.forEach(packets::add);
                out.add("a", packets);
                batch.clear();
                StrenthphoneClient.relay().sendRandomAudio(out);
            }
        });
        voice.muted = muted;
        audio = voice;
        voice.start();
    }

    private void stopVoice() {
        CallAudio voice = audio;
        audio = null;
        if (voice != null) {
            voice.close();
        }
    }

    void hear(JsonArray packets) {
        CallAudio voice = audio;
        if (voice == null) {
            return;
        }
        for (JsonElement packet : packets) {
            byte[] frame = Base64.getDecoder().decode(packet.getAsString());
            if (frame.length > 1 && frame[0] == 1) {
                voice.receive(ByteBuffer.wrap(frame, 1, frame.length - 1));
            }
        }
    }

    void tick() {
        long now = System.currentTimeMillis();
        boolean inCall = StrenthphoneClient.phoneAppState().isInVoiceCall() || StrenthphoneClient.faceTimeAppState().isInCall();
        // The mic is never live unless this app is showing a chat.
        boolean talk = joined && state.equals("chatting") && now - lastOpen < 1_000 && !inCall;
        if (talk && audio == null) {
            startVoice();
        } else if (!talk) {
            stopVoice();
        }
        if (!joined) {
            return;
        }
        if (now - lastOpen > 8_000) {
            leave();
        } else if (now - lastPoll > 1_000 && !state.equals("left") && !state.equals("banned")) {
            send(state.equals("idle") ? "join" : "poll", null);
        }
    }

    private void start(String action) {
        stopVoice();
        joined = true;
        state = "searching";
        lines = List.of();
        strangerName = null;
        youRevealed = false;
        draft = "";
        typing = false;
        send(action, null);
    }

    @Override
    public void draw(Graphics2D g, PhoneAppRenderer.StatusBarDrawer statusBar) {
        int w = PhoneScreenCanvas.WIDTH;
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, PhoneScreenCanvas.HEIGHT);
        statusBar.draw(g, true, true);
        ExtraApps.text(g, "Strangers", 30, Font.BOLD, Color.BLACK, 24, 98);

        if (!joined) {
            String idle = state.equals("banned") ? "You were reported and can't join for now." : "Chat with someone random.";
            ExtraApps.centred(g, idle, 18, Font.BOLD, Color.BLACK, w / 2, 300);
            ExtraApps.centred(g, "Your name is hidden until you reveal it.", 15, Font.PLAIN, Color.GRAY, w / 2, 336);
            ExtraApps.centred(g, "Don't share anything personal.", 15, Font.PLAIN, Color.GRAY, w / 2, 358);
            ExtraApps.button(g, "Start", 90, 400, w - 180, 56, BLUE, Color.WHITE);
            ExtraApps.button(g, muted ? "Mic: Muted" : "Mic: On", 90, 470, w - 180, 48, GREY, muted ? RED : Color.BLACK);
            ExtraApps.centred(g, "With the mic on, strangers hear you as soon as you match.", 14, Font.PLAIN, Color.GRAY, w / 2, 548);
            ExtraApps.homeBar(g);
            return;
        }
        boolean chatting = state.equals("chatting");
        boolean matched = chatting || state.equals("left");
        ExtraApps.button(g, matched ? "Next" : "Stop", 20, 118, 100, 40, GREY, Color.BLACK);
        if (matched) {
            ExtraApps.button(g, youRevealed ? "Name shown" : "Reveal me", 132, 118, 170, 40,
                    youRevealed ? GREY : BLUE, youRevealed ? Color.GRAY : Color.WHITE);
            ExtraApps.button(g, "Report", w - 120, 118, 100, 40, GREY, RED);
        }
        ExtraApps.button(g, muted ? "Unmute" : "Mute", w - 112, 72, 92, 36, muted ? RED : GREY, muted ? Color.WHITE : Color.BLACK);
        String status = switch (state) {
            case "searching" -> "Looking for someone\u2026";
            case "left" -> "Stranger has left.";
            case "chatting" -> strangerName == null ? "You're talking to a stranger. Say hi!" : "Stranger is " + strangerName;
            default -> "Connecting\u2026";
        };
        ExtraApps.centred(g, status, 15, Font.PLAIN, Color.GRAY, w / 2, 186);
        int top = 200;
        if (strangerName != null) {
            ExtraApps.button(g, "FaceTime " + strangerName, 60, top, w - 120, 44, new Color(0x34, 0xC7, 0x59), Color.WHITE);
            top += 54;
        }

        // Newest at the bottom.
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));
        FontMetrics metrics = g.getFontMetrics();
        List<String> rows = new ArrayList<>();
        List<Boolean> labelled = new ArrayList<>();
        List<Boolean> mine = new ArrayList<>();
        for (Line line : lines) {
            String rest = (line.you() ? "You: " : "Stranger: ") + line.text();
            boolean first = true;
            while (!rest.isEmpty()) {
                int end = rest.length();
                while (end > 1 && metrics.stringWidth(rest.substring(0, end)) > w - 48) {
                    end--;
                }
                rows.add(rest.substring(0, end));
                rest = rest.substring(end);
                labelled.add(first);
                mine.add(line.you());
                first = false;
            }
        }
        int fits = (INPUT_Y - 16 - top) / 24;
        int from = Math.max(0, rows.size() - fits);
        for (int i = from; i < rows.size(); i++) {
            int yy = top + 22 + (i - from) * 24;
            String row = rows.get(i);
            ExtraApps.text(g, row, 17, Font.PLAIN, Color.BLACK, 24, yy);
            if (labelled.get(i)) {
                String label = mine.get(i) ? "You:" : "Stranger:";
                ExtraApps.text(g, label, 17, Font.PLAIN, mine.get(i) ? BLUE : RED, 24, yy);
            }
        }

        g.setColor(new Color(0xF2, 0xF2, 0xF7));
        g.fillRoundRect(16, INPUT_Y, w - 116, 46, 46, 46);
        String shown = draft.length() > 30 ? draft.substring(draft.length() - 30) : draft;
        ExtraApps.text(g, draft.isEmpty() ? (typing() ? "|" : chatting ? "Tap to type" : "") : typing() ? shown + "|" : shown, 16, Font.PLAIN,
                draft.isEmpty() ? Color.GRAY : Color.BLACK, 34, INPUT_Y + 29);
        ExtraApps.button(g, "Send", w - 90, INPUT_Y, 74, 46, chatting ? BLUE : GREY, Color.WHITE);
        ExtraApps.homeBar(g);
    }

    @Override
    public void click(float mx, float my) {
        int w = PhoneScreenCanvas.WIDTH;
        // Tapping the box or Send keeps the keyboard; tapping anywhere else gives it back.
        typing = joined && ExtraApps.in(mx, my, 16, INPUT_Y, w - 32, 46);
        if (!joined) {
            if (ExtraApps.in(mx, my, 90, 400, w - 180, 56)) {
                start("join");
            } else if (ExtraApps.in(mx, my, 90, 470, w - 180, 48)) {
                muted = !muted;
            }
            return;
        }
        if (ExtraApps.in(mx, my, w - 112, 72, 92, 36)) {
            muted = !muted;
            CallAudio voice = audio;
            if (voice != null) {
                voice.muted = muted;
            }
            return;
        }
        boolean matched = state.equals("chatting") || state.equals("left");
        if (ExtraApps.in(mx, my, 20, 118, 100, 40)) {
            if (matched) {
                start("next");
            } else {
                leave();
            }
        } else if (matched && !youRevealed && ExtraApps.in(mx, my, 132, 118, 170, 40)) {
            send("reveal", null);
        } else if (matched && ExtraApps.in(mx, my, w - 120, 118, 100, 40)) {
            stopVoice();
            send("report", null);
            joined = false;
            state = "idle";
            lines = List.of();
            strangerName = null;
        } else if (strangerName != null && ExtraApps.in(mx, my, 60, 200, w - 120, 44)) {
            ExtraApps.request(ExtraApps.Kind.FACETIME, strangerName);
        } else if (ExtraApps.in(mx, my, w - 90, INPUT_Y, 74, 46)) {
            enter();
        }
    }

    @Override
    public boolean typing() {
        return typing && joined && state.equals("chatting");
    }

    @Override
    public void type(String character) {
        if (typing() && draft.length() < 200) {
            draft += character;
        }
    }

    @Override
    public void backspace() {
        if (!draft.isEmpty()) {
            draft = draft.substring(0, draft.length() - 1);
        }
    }

    @Override
    public void enter() {
        if (state.equals("chatting") && !draft.isBlank()) {
            send("say", draft);
            draft = "";
        }
    }

    @Override
    public int stateHash() {
        long now = System.currentTimeMillis();
        if (now - lastOpen > 500) {
            typing = false; // the app was closed, so start without the keyboard
        }
        lastOpen = now;
        return Objects.hash(joined, state, lines, youRevealed, strangerName, draft, muted, typing);
    }
}
