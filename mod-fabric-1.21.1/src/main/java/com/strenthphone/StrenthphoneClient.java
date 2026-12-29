package com.strenthphone;

import com.strenthphone.audio.VideoAudioPlayer;
import com.strenthphone.audio.VoiceAudioEngine;
import com.strenthphone.config.PhoneConfig;
import com.strenthphone.net.IdentityKeyStore;
import com.strenthphone.net.RelayClient;
import com.strenthphone.phone.CameraAppState;
import com.strenthphone.phone.ClockAppState;
import com.strenthphone.phone.FaceTimeAppState;
import com.strenthphone.phone.MessagesDataStore;
import com.strenthphone.phone.MineTokAppState;
import com.strenthphone.phone.MineTokStore;
import com.strenthphone.phone.PhoneAppState;
import com.strenthphone.phone.PhoneDataStore;
import com.strenthphone.phone.PhotoLibraryStore;
import com.strenthphone.phone.PlayerAvatarCache;
import com.strenthphone.phone.FlappyBirdState;
import com.strenthphone.phone.SubwaySurfersState;
import com.strenthphone.phone.TicTacToeState;
import com.strenthphone.render.PhoneModelMesh;
import com.strenthphone.render.PhoneNotificationOverlay;
import com.strenthphone.render.PhoneScreenCanvas;
import com.strenthphone.render.TripodPreviewOverlay;
import com.strenthphone.ui.PhoneApp;
import com.strenthphone.ui.PhoneNotificationManager;
import com.strenthphone.ui.PhoneScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import com.strenthphone.compat.Mc;
import com.strenthphone.render.Pixels;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class StrenthphoneClient implements ClientModInitializer {
    public static final String MOD_ID = "strenthphone";

    /** "ResourceKey[minecraft:dimension / minecraft:the_nether]" to "minecraft:the_nether". */
    private static String dimensionId(String key) {
        return key.substring(key.lastIndexOf(' ') + 1).replace("]", "");
    }
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final Identifier WHITE_TEXTURE = Identifier.of(MOD_ID, "dynamic/white");


    private static KeyBinding openPhoneKey;
    private static KeyBinding toggleMouseLockKey;
    private static KeyBinding answerCallKey;
    private static KeyBinding declineCallKey;
    private static KeyBinding tripodShutterKey;
    private static KeyBinding tripodPreviewKey;
    private static PhoneScreen pinnedPhone;
    private static int pinToggleCooldown = 0;
    /** The phone was open when a menu took over, so it opens again when the menu closes. */
    private static boolean reopenAfterMenu;
    private static long pinnedOutOfWorldSinceMs = 0L;
    private static PhoneConfig config;
    private static PhoneDataStore phoneData;
    private static MessagesDataStore messages;
    private static PlayerAvatarCache avatars;
    private static ClockAppState clockState;
    private static PhotoLibraryStore photos;
    private static CameraAppState cameraState;
    private static PhoneModelMesh mesh;
    private static PhoneScreenCanvas canvas;
    private static VoiceAudioEngine voiceAudio;
    private static VideoAudioPlayer videoAudio;
    private static PhoneNotificationManager notifications;
    private static PhoneNotificationOverlay notificationOverlay;
    private static TripodPreviewOverlay tripodOverlay;
    private static PhoneAppState phoneAppState;
    private static FaceTimeAppState faceTimeAppState;
    private static MineTokStore mineTokStore;
    private static MineTokAppState mineTokAppState;
    private static SubwaySurfersState subwayState;
    private static FlappyBirdState flappyState;
    private static TicTacToeState ticTacToeState;
    private static IdentityKeyStore identityKeys;
    private static RelayClient relay;
    private static boolean whiteTextureRegistered = false;

    @Override
    public void onInitializeClient() {
        config = PhoneConfig.load();
        phoneData = PhoneDataStore.load();
        messages = MessagesDataStore.load();
        avatars = new PlayerAvatarCache();
        clockState = new ClockAppState();
        photos = new PhotoLibraryStore();
        cameraState = new CameraAppState();
        mesh = PhoneModelMesh.loadFromResource("/assets/strenthphone/models/strenthphone.obj");
        canvas = new PhoneScreenCanvas();
        voiceAudio = new VoiceAudioEngine();
        videoAudio = new VideoAudioPlayer();
        notifications = new PhoneNotificationManager();
        notificationOverlay = new PhoneNotificationOverlay();
        tripodOverlay = new TripodPreviewOverlay();
        phoneAppState = new PhoneAppState();
        faceTimeAppState = new FaceTimeAppState();
        mineTokStore = new MineTokStore();
        mineTokAppState = new MineTokAppState();
        subwayState = new SubwaySurfersState();
        flappyState = new FlappyBirdState();
        ticTacToeState = new TicTacToeState();
        identityKeys = IdentityKeyStore.load();
        relay = new RelayClient(identityKeys);
        relay.start();

        openPhoneKey = KeyBindingHelper.registerKeyBinding(Mc.key("key.strenthphone.open_phone", GLFW.GLFW_KEY_P));

        toggleMouseLockKey = KeyBindingHelper.registerKeyBinding(Mc.key("key.strenthphone.toggle_mouse_lock", GLFW.GLFW_KEY_L));

        answerCallKey = KeyBindingHelper.registerKeyBinding(Mc.key("key.strenthphone.answer_call", GLFW.GLFW_KEY_K));

        declineCallKey = KeyBindingHelper.registerKeyBinding(Mc.key("key.strenthphone.decline_call", GLFW.GLFW_KEY_N));

        tripodShutterKey = KeyBindingHelper.registerKeyBinding(Mc.key("key.strenthphone.tripod_shutter", GLFW.GLFW_KEY_H));

        tripodPreviewKey = KeyBindingHelper.registerKeyBinding(Mc.key("key.strenthphone.tripod_preview", GLFW.GLFW_KEY_V));

        Mc.registerWorldRender();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ensureWhiteTexture(client);
            canvas.ensureRegistered(client);
            notificationOverlay.ensureRegistered(client);
            tripodOverlay.ensureRegistered(client);
            clockState.tick(client);
            notifications.tick(client);
            cameraState.tickTripod(client);
            com.strenthphone.audio.Microphone.monitor(client.currentScreen instanceof PhoneScreen screen && screen.isViewingMic()
                    && !phoneAppState.isInVoiceCall() && !faceTimeAppState.isInCall() && !voiceAudio.isRecording() && !cameraState.isRecordingVideo());
            if (activePhoneScreen(client) == null) {
                videoAudio.stop();
            }
            phoneAppState.tick();
            faceTimeAppState.tick();
            if (ticTacToeState.pendingInviteId != null && !(client.currentScreen instanceof PhoneScreen)) {
                ticTacToeState.update(0.05f);
            }
            relay.tickCall(client.world != null);
            relay.tickPhonePresence(client);
            if (client.player != null) {
                var server = client.getCurrentServerEntry();
                com.strenthphone.render.ExtraApps.tick(server == null ? null : server.address, dimensionId(client.world.getRegistryKey().toString()),
                        client.player.getX(), client.player.getY(), client.player.getZ());
            }

            VoiceAudioEngine.CompletedVoice completedVoice = voiceAudio.pollCompleted();
            if (completedVoice != null && completedVoice.peerUsername() != null) {
                String targetPeer = completedVoice.peerUsername();
                if (targetPeer.startsWith("group:")) {
                    String gid = targetPeer.substring("group:".length());
                    String selfName = client.getSession() != null ? client.getSession().getUsername() : "You";
                    String msgId = messages.sendGroupVoiceMessage(
                            gid,
                            completedVoice.fileName(),
                            completedVoice.durationMs(),
                            completedVoice.waveform(),
                            selfName
                    );
                    if (msgId != null) {
                        relay.sendGroupVoiceMessageAsync(
                                gid,
                                msgId,
                                completedVoice.filePath(),
                                completedVoice.durationMs(),
                                completedVoice.waveform()
                        );
                    }
                } else {
                    String msgId = messages.sendVoiceMessage(
                            targetPeer,
                            completedVoice.fileName(),
                            completedVoice.durationMs(),
                            completedVoice.waveform()
                    );
                    if (msgId != null) {
                        relay.sendVoiceMessageAsync(
                                targetPeer,
                                msgId,
                                completedVoice.filePath(),
                                completedVoice.durationMs(),
                                completedVoice.waveform()
                        );
                    }
                }
            }

            if (pinToggleCooldown > 0) {
                pinToggleCooldown--;
            }
            if (reopenAfterMenu && pinnedPhone != null && client.world != null && client.currentScreen == null) {
                PhoneScreen back = pinnedPhone;
                pinnedPhone = null;
                reopenAfterMenu = false;
                back.onResumeFromPin();
                client.setScreen(back);
            }
            if (client.world == null && pinnedPhone != null) {
                long now = System.currentTimeMillis();
                if (pinnedOutOfWorldSinceMs == 0L) {
                    pinnedOutOfWorldSinceMs = now;
                }
                String screenName = client.currentScreen != null ? client.currentScreen.getClass().getSimpleName() : "";
                boolean onMenuScreen = screenName.contains("Title")
                        || screenName.contains("Multiplayer")
                        || screenName.contains("SelectWorld");
                if (onMenuScreen || now - pinnedOutOfWorldSinceMs >= 15_000L) {
                    clearPinnedPhone();
                    pinnedOutOfWorldSinceMs = 0L;
                }
            } else {
                pinnedOutOfWorldSinceMs = 0L;
            }
            while (answerCallKey.wasPressed()) {
                if (client.currentScreen == null) {
                    if (!notifications.acceptIncomingCall(client)) {
                        notifications.acceptGameInvite(client);
                    }
                }
            }
            while (declineCallKey.wasPressed()) {
                if (client.currentScreen == null) {
                    if (!notifications.declineIncomingCall()) {
                        notifications.declineGameInvite();
                    }
                }
            }
            while (tripodShutterKey.wasPressed()) {
                if (client.currentScreen == null && cameraState.isTripodPlaced() && !cameraState.isTripodForFaceTime()) {
                    cameraState.triggerShutter(client);
                }
            }
            while (tripodPreviewKey.wasPressed()) {
                if (client.currentScreen == null && cameraState.isTripodPlaced()) {
                    cameraState.toggleTripodPreview(client);
                }
            }
            while (openPhoneKey.wasPressed()) {
                if (cameraState.isTripodPlaced()) {
                    if (client.currentScreen == null) {
                        boolean wasFaceTime = cameraState.isTripodForFaceTime();
                        cameraState.pickUpTripod(client, true);
                        PhoneScreen picked = new PhoneScreen(wasFaceTime ? PhoneApp.VIDEO : PhoneApp.CAMERA);
                        picked.preparePinnedPickup();
                        pinPhone(picked);
                    }
                } else if (client.currentScreen instanceof PhoneScreen phoneScreen) {
                    phoneScreen.beginClose();
                } else if (client.currentScreen == null && pinnedPhone != null) {
                    clearPinnedPhone();
                } else if (client.currentScreen == null) {
                    client.setScreen(new PhoneScreen());
                }
            }
            while (toggleMouseLockKey.wasPressed()) {
                if (pinToggleCooldown == 0 && client.currentScreen == null && pinnedPhone != null) {
                    PhoneScreen resume = pinnedPhone;
                    pinnedPhone = null;
                    resume.onResumeFromPin();
                    client.setScreen(resume);
                }
            }
        });

        LOGGER.info("Zeb Phone initialized with {} mesh triangles", mesh.triangles().size());
    }

    private static void ensureWhiteTexture(MinecraftClient client) {
        if (whiteTextureRegistered || client.getTextureManager() == null) {
            return;
        }
        NativeImage image = new NativeImage(1, 1, false);
        Pixels.setArgb(image, 0, 0, 0xFFFFFFFF);
        NativeImageBackedTexture texture = Pixels.texture("strenthphone_white", image);
        client.getTextureManager().registerTexture(WHITE_TEXTURE, texture);
        whiteTextureRegistered = true;
    }

    public static PhoneConfig config() {
        return config;
    }

    public static PhoneDataStore phoneData() {
        return phoneData;
    }

    public static MessagesDataStore messages() {
        return messages;
    }

    public static PlayerAvatarCache avatars() {
        return avatars;
    }

    public static ClockAppState clockState() {
        return clockState;
    }

    public static PhotoLibraryStore photos() {
        return photos;
    }

    public static CameraAppState cameraState() {
        return cameraState;
    }

    public static PhoneModelMesh mesh() {
        return mesh;
    }

    public static PhoneScreenCanvas canvas() {
        return canvas;
    }

    public static VoiceAudioEngine voiceAudio() {
        return voiceAudio;
    }

    public static VideoAudioPlayer videoAudio() {
        return videoAudio;
    }

    public static PhoneNotificationManager notifications() {
        return notifications;
    }

    public static PhoneNotificationOverlay notificationOverlay() {
        return notificationOverlay;
    }

    public static TripodPreviewOverlay tripodOverlay() {
        return tripodOverlay;
    }

    public static PhoneAppState phoneAppState() {
        return phoneAppState;
    }

    public static FaceTimeAppState faceTimeAppState() {
        return faceTimeAppState;
    }

    public static MineTokStore mineTokStore() {
        return mineTokStore;
    }

    public static MineTokAppState mineTokAppState() {
        return mineTokAppState;
    }

    public static SubwaySurfersState subwayState() {
        return subwayState;
    }

    public static FlappyBirdState flappyState() {
        return flappyState;
    }

    public static TicTacToeState ticTacToeAppState() {
        return ticTacToeState;
    }

    public static IdentityKeyStore identityKeys() {
        return identityKeys;
    }

    public static RelayClient relay() {
        return relay;
    }

    public static KeyBinding openPhoneKey() {
        return openPhoneKey;
    }

    public static KeyBinding toggleMouseLockKey() {
        return toggleMouseLockKey;
    }

    public static KeyBinding answerCallKey() {
        return answerCallKey;
    }

    public static KeyBinding declineCallKey() {
        return declineCallKey;
    }

    public static KeyBinding tripodShutterKey() {
        return tripodShutterKey;
    }

    public static KeyBinding tripodPreviewKey() {
        return tripodPreviewKey;
    }

    public static PhoneScreen activePhoneScreen(MinecraftClient client) {
        if (client.currentScreen instanceof PhoneScreen phoneScreen) {
            return phoneScreen;
        }
        // The pinned phone stays in hand with a menu open, as long as you are in a world.
        if (client.currentScreen == null || client.world != null) {
            return pinnedPhone;
        }
        return null;
    }

    public static void pinPhone(PhoneScreen screen) {
        reopenAfterMenu = false;
        pinnedPhone = screen;
        pinToggleCooldown = 3;
        while (toggleMouseLockKey.wasPressed()) {
        }
    }

    /** Called as the open phone screen is replaced; returns true if the phone should stay out. */
    public static boolean keepThroughMenu(PhoneScreen screen) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || (cameraState != null && cameraState.isTripodPlaced())) {
            return false;
        }
        pinPhone(screen);
        reopenAfterMenu = true;
        return true;
    }

    public static void clearPinnedPhoneRefOnly() {
        pinnedPhone = null;
    }

    public static void enterTripodMode(MinecraftClient client) {
        pinnedPhone = null;
        if (client != null) {
            client.setScreen(null);
        }
        while (tripodShutterKey != null && tripodShutterKey.wasPressed()) {
        }
        while (tripodPreviewKey != null && tripodPreviewKey.wasPressed()) {
        }
        while (openPhoneKey != null && openPhoneKey.wasPressed()) {
        }
    }

    public static void clearPinnedPhone() {
        pinnedPhone = null;
        if (cameraState != null) {
            cameraState.onScreenClosed();
        }
        if (videoAudio != null) {
            videoAudio.stop();
        }
    }
}
