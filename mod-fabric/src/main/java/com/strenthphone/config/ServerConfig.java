package com.strenthphone.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Which relay server the phone talks to, read once from config/strenthphone-server.json.
 * An empty serverUrl means the original Strength Phone servers.
 */
public final class ServerConfig {
    /** Used when serverUrl is left empty, so players need no setup. */
    private static final String DEFAULT_URL = "https://duke-zebphone.duckdns.org:8443";
    private static final String OFFICIAL_URL = "https://api.legacy-mc.xyz";
    /** Used when the file is broken, so a mistake never sends data to a server you did not pick. */
    private static final String UNUSABLE_URL = "https://invalid.invalid";

    private static final class Data {
        String serverUrl = "";
        String turnHost = "";
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Data DATA;
    private static final String CUSTOM_URL;

    static {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("strenthphone-server.json");
        Data data = new Data();
        String url;
        try {
            if (Files.exists(path)) {
                data = GSON.fromJson(Files.readString(path), Data.class);
                url = normalize(data.serverUrl);
            } else {
                Files.createDirectories(path.getParent());
                Files.writeString(path, GSON.toJson(data));
                url = "";
            }
        } catch (Exception e) {
            System.err.println("[strenthphone] Could not use " + path + ": " + e.getMessage());
            data = new Data();
            url = UNUSABLE_URL;
        }
        DATA = data;
        CUSTOM_URL = url.isEmpty() ? DEFAULT_URL : url;
    }

    private ServerConfig() {
    }

    private static String normalize(String raw) {
        String url = raw == null ? "" : raw.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.isEmpty()) {
            return "";
        }
        URI uri = URI.create(url);
        String host = uri.getHost();
        boolean local = "localhost".equals(host) || "127.0.0.1".equals(host);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ENGLISH);
        if (host == null || !(scheme.equals("https") || (scheme.equals("http") && local))) {
            throw new IllegalArgumentException("serverUrl must start with https://");
        }
        return url;
    }

    public static boolean isCustom() {
        return !CUSTOM_URL.isEmpty();
    }

    public static String baseUrl() {
        return isCustom() ? CUSTOM_URL : OFFICIAL_URL;
    }

    /** https becomes wss, http becomes ws. */
    public static String wsBaseUrl() {
        return "ws" + baseUrl().substring(4);
    }

    /** The only TURN host that calls may use. */
    public static boolean isTurnHostAllowed(String host) {
        if (!isCustom()) {
            return "turn.cloudflare.com".equalsIgnoreCase(host);
        }
        String configured = DATA.turnHost == null ? "" : DATA.turnHost.trim();
        String expected = configured.isEmpty() ? URI.create(CUSTOM_URL).getHost() : configured;
        return expected.equalsIgnoreCase(host);
    }

    /** Derived here, not taken from the server, so a server cannot borrow your Minecraft login. */
    public static String serverIdFor(String nonce) throws Exception {
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        return HexFormat.of().formatHex(sha1.digest(("strenthphone-selfhost-v1:" + nonce).getBytes(StandardCharsets.UTF_8)));
    }
}
