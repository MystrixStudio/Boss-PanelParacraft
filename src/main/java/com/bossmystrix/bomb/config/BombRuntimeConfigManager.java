package com.bossmystrix.bomb.config;

import com.bossmystrix.Bossmystrix;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Live, server-authoritative tuning for every BossMystrix bomb.
 *
 * Values are read on every relevant bomb tick/detonation, so changing them through commands
 * affects already-loaded bombs without a restart. Changes are persisted immediately.
 */
public final class BombRuntimeConfigManager {
    public static final double DEFAULT_RADIUS = 12.0;
    public static final int DEFAULT_FUSE_TICKS = 38; // 1.9 seconds; preserves the authored timing.

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("bossmystrix").resolve("bomb.json");

    private static volatile BombConfig current = BombConfig.defaults();
    private static volatile boolean initialized;

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        load(true);
    }

    public static BombConfig get() {
        return current;
    }

    public static Path path() {
        return FILE;
    }

    public static synchronized BombConfig setRadius(double radius) {
        BombConfig next = current.copy();
        next.radius = radius;
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    public static synchronized BombConfig setFuseSeconds(double seconds) {
        BombConfig next = current.copy();
        next.fuseTicks = (int)Math.round(seconds * 20.0);
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    /** 1.0 = default speed, 2.0 = twice as fast, 0.5 = half speed. */
    public static synchronized BombConfig setSpeedMultiplier(double multiplier) {
        double safe = clamp(multiplier, 0.05, 20.0, 1.0);
        return setFuseSeconds((DEFAULT_FUSE_TICKS / 20.0) / safe);
    }

    public static synchronized BombConfig reset() {
        current = BombConfig.defaults();
        safeWrite(current);
        return current;
    }

    public static synchronized ReloadResult reload() {
        return load(false);
    }

    private static ReloadResult load(boolean startup) {
        BombConfig defaults = BombConfig.defaults();
        try {
            Files.createDirectories(FILE.getParent());
            if (!Files.exists(FILE)) {
                current = defaults;
                safeWrite(current);
                if (startup) Bossmystrix.LOGGER.info("Bomb runtime config created: {}", FILE);
                return new ReloadResult(true, false, current, FILE);
            }

            try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                BombConfig loaded = defaults.copy();
                loaded.radius = number(root, "radius", loaded.radius);
                if (root.has("fuseTicks")) {
                    loaded.fuseTicks = integer(root, "fuseTicks", loaded.fuseTicks);
                } else {
                    double seconds = number(root, "fuseSeconds", loaded.fuseTicks / 20.0);
                    loaded.fuseTicks = (int)Math.round(seconds * 20.0);
                }
                current = loaded.sanitize();
                safeWrite(current);
                if (startup) Bossmystrix.LOGGER.info("Bomb runtime config loaded: {}", FILE);
                return new ReloadResult(true, false, current, FILE);
            }
        } catch (Exception ex) {
            Bossmystrix.LOGGER.error("Invalid bomb runtime config {}. Safe defaults are active.", FILE, ex);
            current = defaults;
            return new ReloadResult(false, true, current, FILE);
        }
    }

    private static double number(JsonObject obj, String key, double fallback) {
        try {
            return obj != null && obj.has(key) ? obj.get(key).getAsDouble() : fallback;
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static int integer(JsonObject obj, String key, int fallback) {
        try {
            return obj != null && obj.has(key) ? obj.get(key).getAsInt() : fallback;
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static void safeWrite(BombConfig config) {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                GSON.toJson(config.toJson(), writer);
            }
        } catch (IOException ex) {
            Bossmystrix.LOGGER.error("Could not write bomb runtime config {}", FILE, ex);
        }
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }

    public record ReloadResult(boolean loaded, boolean fallback, BombConfig config, Path path) {}

    public static final class BombConfig {
        private double radius;
        private int fuseTicks;

        public static BombConfig defaults() {
            BombConfig config = new BombConfig();
            config.radius = DEFAULT_RADIUS;
            config.fuseTicks = DEFAULT_FUSE_TICKS;
            return config;
        }

        private BombConfig copy() {
            BombConfig copy = new BombConfig();
            copy.radius = radius;
            copy.fuseTicks = fuseTicks;
            return copy;
        }

        private BombConfig sanitize() {
            radius = clamp(radius, 1.0, 64.0, DEFAULT_RADIUS);
            fuseTicks = Math.max(2, Math.min(1200, fuseTicks)); // 0.1s .. 60s
            return this;
        }

        public double radius() { return radius; }
        public int fuseTicks() { return fuseTicks; }
        public double fuseSeconds() { return fuseTicks / 20.0; }
        public double speedMultiplier() { return DEFAULT_FUSE_TICKS / (double)fuseTicks; }

        private JsonObject toJson() {
            JsonObject root = new JsonObject();
            root.addProperty("version", 1);
            root.addProperty("scope", "global_runtime");
            root.addProperty("radius", radius);
            root.addProperty("fuseTicks", fuseTicks);
            root.addProperty("fuseSeconds", fuseSeconds());
            root.addProperty("speedMultiplier", speedMultiplier());
            return root;
        }
    }

    private BombRuntimeConfigManager() {}
}
