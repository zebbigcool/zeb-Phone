package com.strenthphone;

import com.strenthphone.phone.CameraAppState;
import com.strenthphone.render.FirstPersonPhoneRenderer;
import com.strenthphone.render.PhoneScreenCanvas;
import com.strenthphone.ui.PhoneApp;
import com.strenthphone.ui.PhoneScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.MixinEnvironment;

/** CI only: starts a world, drives the phone and saves screenshots. Never part of a release jar. */
public final class E2EHarness implements ClientModInitializer {
    private int menuTicks;
    private int tick;
    private boolean creating;
    private double[] from;
    private double[] to;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                step(client);
            } catch (Throwable t) {
                log("FAIL at tick " + tick + ": " + t);
                t.printStackTrace();
                client.scheduleStop();
            }
        });
    }

    private void step(MinecraftClient client) {
        if (client.world == null || client.player == null) {
            if (!creating && client.getOverlay() == null && client.currentScreen != null && ++menuTicks > 60) {
                creating = true;
                MixinEnvironment.getCurrentEnvironment().audit();
                log("mixin audit passed");
                client.createIntegratedServerLoader().createAndStart("e2e",
                        new LevelInfo("e2e", GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), DataConfiguration.SAFE_MODE),
                        new GeneratorOptions(1234L, false, false), WorldPresets::createDemoOptions, client.currentScreen);
            }
            return;
        }
        if (tick == 0 && client.currentScreen != null) {
            return;
        }
        tick++;
        CameraAppState cam = StrenthphoneClient.cameraState();
        PhoneScreen screen = StrenthphoneClient.activePhoneScreen(client);
        if (tick < 200) {
            client.player.setPitch(20.0f);
        }
        switch (tick) {
            case 200 -> shot(client, "01-world");
            case 201 -> client.setScreen(new PhoneScreen());
            case 260 -> {
                shot(client, "02-lock");
                from = find(client, PhoneScreenCanvas.WIDTH / 2.0f, PhoneScreenCanvas.HEIGHT - 40.0f);
                to = find(client, PhoneScreenCanvas.WIDTH / 2.0f, PhoneScreenCanvas.HEIGHT * 0.15f);
                screen.mouseClicked(from[0], from[1], 0);
            }
            case 280 -> screen.mouseReleased(to[0], to[1], 0);
            case 340 -> {
                shot(client, "03-home-after-swipe");
                StrenthphoneClient.notifications().pushTestNotification(true);
                screen.openCallApp(PhoneApp.CAMERA);
            }
            case 400 -> {
                shot(client, "04-camera");
                cam.setSelfieMode(client, true);
            }
            case 470 -> {
                shot(client, "05-selfie");
                cam.triggerShutter(client);
            }
            case 500 -> {
                cam.setSelfieMode(client, false);
                screen.openCallApp(PhoneApp.LIBRARY);
            }
            case 540 -> {
                shot(client, "06-library");
                screen.openCallApp(PhoneApp.SETTINGS);
            }
            case 580 -> {
                shot(client, "07-settings");
                screen.beginClose();
            }
            case 610 -> {
                StrenthphoneClient.notifications().pushTestNotification(true);
            }
            case 630 -> {
                shot(client, "08-hud-notification");
                client.player.setPitch(35.0f);
            }
            case 640 -> {
                log("placeTripod=" + cam.placeTripod(client, false));
                StrenthphoneClient.enterTripodMode(client);
            }
            case 660 -> cam.toggleTripodPreview(client);
            case 720 -> {
                shot(client, "09-tripod");
                cam.pickUpTripod(client, false);
                PhoneScreen held = new PhoneScreen(PhoneApp.SETTINGS);
                held.preparePinnedPickup();
                StrenthphoneClient.pinPhone(held);
                client.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
            }
            case 790 -> shot(client, "10-third-person");
            case 800 -> {
                log("DONE");
                client.scheduleStop();
            }
            default -> {
                if (tick > 261 && tick < 280) {
                    double f = (tick - 261) / 18.0;
                    screen.mouseDragged(from[0] + (to[0] - from[0]) * f, from[1] + (to[1] - from[1]) * f, 0,
                            (to[0] - from[0]) / 18.0, (to[1] - from[1]) / 18.0);
                }
            }
        }
    }

    /** The window position whose ray hits the given phone-screen pixel. */
    private static double[] find(MinecraftClient client, float cx, float cy) {
        int w = client.getWindow().getScaledWidth();
        int h = client.getWindow().getScaledHeight();
        double[] best = {0, 0};
        float bestDistance = Float.MAX_VALUE;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                Vector2f hit = FirstPersonPhoneRenderer.raycastMouseToCanvas(x, y, w, h);
                float d = hit.distance(cx, cy);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = new double[] {x, y};
                }
            }
        }
        log("canvas " + cx + "," + cy + " -> window " + best[0] + "," + best[1] + " of " + w + "x" + h + " (off by " + bestDistance + " px)");
        return best;
    }

    private static void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(), text -> {
        });
        log("shot " + name);
    }

    private static void log(String message) {
        System.out.println("[E2E] " + message);
    }
}
