package com.strenthphone.anim;

import com.strenthphone.StrenthphoneClient;

import java.util.Map;
import java.util.WeakHashMap;

/** The take-out, holding and put-away animations of the phone in first person. */
public final class PhoneAnims {
    public enum Slot {
        TAKE_OUT("Taking it out"), HOLD("Holding it"), PUT_AWAY("Putting it away");

        public final String title;

        Slot(String title) {
            this.title = title;
        }
    }

    /** An empty id is the built-in animation of its slot. */
    public record Anim(Slot slot, String id, String name, String about, float seconds) {
    }

    private static final float CLASSIC_PUT_AWAY = 1f / 6f;

    public static final Anim[] ALL = {
            new Anim(Slot.TAKE_OUT, "", "Classic", "Slides up in your hand", 0.19f),
            new Anim(Slot.TAKE_OUT, "take.toss", "Toss & Flip", "Tossed up for a full flip", 0.95f),
            new Anim(Slot.TAKE_OUT, "take.catch", "Toss & Catch", "Spins high, caught from the side", 1.3f),
            new Anim(Slot.TAKE_OUT, "take.fly", "Fly In", "Loops in on its own", 1.0f),
            new Anim(Slot.TAKE_OUT, "take.spin", "Spin Up", "Rises with two spins", 0.7f),
            new Anim(Slot.HOLD, "", "Classic", "Held still", 0),
            new Anim(Slot.HOLD, "hold.float", "Float", "Hovers without your hand", 0),
            new Anim(Slot.HOLD, "hold.sway", "Relaxed Sway", "Moves gently with your hand", 0),
            new Anim(Slot.PUT_AWAY, "", "Classic", "Slides down", CLASSIC_PUT_AWAY),
            new Anim(Slot.PUT_AWAY, "away.toss", "Toss Away", "One last flip on the way out", 0.65f),
            new Anim(Slot.PUT_AWAY, "away.fly", "Fly Off", "Rolls away into the sky", 0.65f),
            new Anim(Slot.PUT_AWAY, "away.spin", "Spin Down", "Spins down out of sight", 0.5f),
    };

    /**
     * rise runs from 0 (below the view) to 1 (in place). x points away from the middle of the
     * view, so a left-hand phone mirrors x, yaw and roll. handHide runs from 0 (held) to 1 (gone).
     */
    public static final class Pose {
        public float rise = 1;
        public float x;
        public float y;
        public float pitch;
        public float yaw;
        public float roll;
        public float scale = 1;
        public float handY;
        /** Sideways hand offset in view space (negative is left), not mirrored. */
        public float handX;
        public float handHide;
        /** The hand is not needed for the phone, so whatever it holds can be shown. */
        public boolean freeHand;
    }

    private static final Map<Object, Long> OPENED = new WeakHashMap<>();
    private static boolean replay;

    private PhoneAnims() {
    }

    public static Anim chosen(Slot slot) {
        String id = StrenthphoneClient.config().animation(slot.name());
        Anim fallback = null;
        for (Anim a : ALL) {
            if (a.slot() == slot) {
                if (a.id().equals(id)) {
                    return a;
                }
                if (fallback == null) {
                    fallback = a;
                }
            }
        }
        return fallback;
    }

    /** Starts the take-out animation again, so a newly picked one can be seen at once. */
    public static void replay() {
        replay = true;
    }

    /** How fast the screen's open amount falls while closing, per second. */
    public static float closeSpeed() {
        Anim away = chosen(Slot.PUT_AWAY);
        return away.id().isEmpty() ? 6f : 1f / away.seconds();
    }

    public static Pose pose(Object phone, boolean closing, float openProgress, float easedOpen, float landscape) {
        Pose p = new Pose();
        p.rise = easedOpen;
        // Sideways games keep the plain grip.
        if (landscape > 0.01f) {
            return p;
        }
        long now = System.nanoTime();
        if (replay && !closing) {
            replay = false;
            OPENED.put(phone, now);
        }
        float t = (now - OPENED.computeIfAbsent(phone, k -> now)) / 1_000_000_000f;
        Anim take = chosen(Slot.TAKE_OUT);
        Anim away = chosen(Slot.PUT_AWAY);
        float held = closing ? 1 - smooth((1 - openProgress) * 3) : 1;
        hold(p, chosen(Slot.HOLD).id(), t - take.seconds(), held);
        if (!closing) {
            takeOut(p, take.id(), clamp(t / take.seconds()));
        } else if (!away.id().isEmpty()) {
            p.rise = 1;
            putAway(p, away.id(), clamp(1 - openProgress));
        }
        return p;
    }

    private static void takeOut(Pose p, String id, float u) {
        if (id.isEmpty() || u >= 1) {
            if (!id.isEmpty()) {
                p.rise = 1;
            }
            return;
        }
        switch (id) {
            case "take.toss" -> {
                p.rise = smooth(u / 0.35f);
                if (u > 0.3f && u < 0.45f) {
                    p.handY = -0.06f * sin((u - 0.3f) / 0.15f);
                    p.y += p.handY * 0.7f;
                } else if (u >= 0.45f) {
                    float v = (u - 0.45f) / 0.55f;
                    p.y += 0.17f * sin(v);
                    p.pitch -= 360 * smooth(v);
                    p.handY = 0.12f * sin(v / 0.5f);
                }
            }
            case "take.catch" -> {
                p.rise = smooth(u / 0.2f);
                if (u > 0.2f && u < 0.3f) {
                    p.handY = -0.06f * sin((u - 0.2f) / 0.1f);
                    p.y += p.handY * 0.7f;
                } else if (u >= 0.3f && u < 0.82f) {
                    // In the air: end over end three times.
                    float v = (u - 0.3f) / 0.52f;
                    p.y += 0.24f * 4 * v * (1 - v);
                    p.pitch -= 1080 * v;
                    p.handY = 0.12f * sin(v / 0.2f);
                }
                if (u >= 0.36f && u < 0.56f) {
                    p.handHide = smooth((u - 0.36f) / 0.1f);
                } else if (u >= 0.56f && u < 0.82f) {
                    // Waits out of frame on the left, then snaps across to the catch.
                    float left = 1 - clamp((u - 0.70f) / 0.12f);
                    p.handX = -0.95f * left * left * left;
                } else if (u >= 0.82f) {
                    float jolt = sin((u - 0.82f) / 0.18f);
                    p.y -= 0.045f * jolt;
                    p.handY -= 0.045f * jolt;
                }
            }
            case "take.fly" -> {
                float v = smooth(u);
                double turn = Math.PI * 2 * v;
                p.rise = 1;
                p.x += -0.70f * (1 - v) + 0.13f * (float) Math.sin(turn);
                p.y += -0.55f * (1 - v) + 0.13f * (1 - (float) Math.cos(turn));
                p.roll += 360 * v;
                p.scale *= 0.55f + 0.45f * v;
                p.handHide = Math.max(p.handHide, 1 - smooth((u - 0.7f) / 0.3f));
            }
            case "take.spin" -> {
                float v = 1 - (1 - u) * (1 - u) * (1 - u);
                p.rise = v;
                p.yaw -= 720 * (1 - v);
                p.scale *= 0.6f + 0.4f * v;
            }
            default -> {
            }
        }
    }

    /** since is the time after the take-out ended; strength fades the motion out while closing. */
    private static void hold(Pose p, String id, float since, float strength) {
        if (since <= 0 || id.isEmpty()) {
            return;
        }
        float in = smooth(since / 0.6f) * strength;
        if (id.equals("hold.float")) {
            p.handHide = Math.max(p.handHide, smooth(since / 0.4f) * strength);
            p.freeHand = since >= 0.4f && strength >= 1;
            p.y += in * (0.10f + 0.014f * (float) Math.sin(since * 2.2f));
            p.x += in * 0.005f * (float) Math.sin(since * 0.9f);
            p.roll += in * 2.5f * (float) Math.sin(since * 1.3f);
            p.yaw += in * 5f * (float) Math.sin(since * 0.8f);
        } else if (id.equals("hold.sway")) {
            float bob = in * 0.008f * (float) Math.sin(since * 1.9f);
            p.y += bob;
            p.handY += bob;
            p.roll += in * 3f * (float) Math.sin(since * 1.1f);
            p.pitch += in * 2f * (float) Math.sin(since * 0.7f);
        }
    }

    private static void putAway(Pose p, String id, float v) {
        switch (id) {
            case "away.toss" -> {
                float up = clamp(v / 0.7f);
                p.y += 0.15f * sin(up);
                p.pitch += 360 * smooth(up);
                p.handY += 0.10f * sin(clamp(v / 0.35f));
                p.rise = 1 - smooth((v - 0.65f) / 0.35f);
            }
            case "away.fly" -> {
                p.x += 0.55f * v * v;
                p.y += 0.85f * v * v + 0.08f * sin(v);
                p.roll += 360 * v;
                p.scale *= 1 - 0.55f * v;
                p.handHide = Math.max(p.handHide, smooth(v * 3));
            }
            case "away.spin" -> {
                p.yaw += 720 * v * v;
                p.rise = 1 - v * v;
                p.scale *= 1 - 0.3f * v;
            }
            default -> {
            }
        }
    }

    /** Half a sine wave: 0 at both ends of 0..1, 1 in the middle. */
    private static float sin(float v) {
        return (float) Math.sin(Math.PI * clamp(v));
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private static float smooth(float v) {
        v = clamp(v);
        return v * v * (3 - 2 * v);
    }
}
