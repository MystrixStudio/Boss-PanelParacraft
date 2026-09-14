package com.bossmystrix.submarine.config;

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
 * Global, server-authoritative submarine movement tuning.
 *
 * The configuration is process-wide and applies live to every loaded submarine. OP commands
 * persist changes immediately to config/bossmystrix/submarine.json, so server owners do not
 * need to rebuild the mod to tune dungeon navigation speed.
 */
public final class SubmarineSpeedConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("bossmystrix").resolve("submarine.json");

    private static volatile SpeedConfig current = SpeedConfig.defaults();
    private static volatile boolean initialized;

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        load(true);
    }

    public static SpeedConfig get() {
        return current;
    }

    public static Path path() {
        return FILE;
    }

    public static synchronized ReloadResult reload() {
        return load(false);
    }

    public static synchronized SpeedConfig reset() {
        boolean enabled = current.enabled();
        SpeedConfig defaults = SpeedConfig.defaults();
        defaults.enabled = enabled;
        current = defaults;
        safeWrite(current);
        return current;
    }

    public static synchronized SpeedConfig setHorizontal(double value) {
        SpeedConfig next = current.copy();
        next.horizontalSpeed = value;
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    public static synchronized SpeedConfig setVerticalMax(double value) {
        SpeedConfig next = current.copy();
        next.maxVerticalSpeed = value;
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    public static synchronized SpeedConfig setVerticalAcceleration(double value) {
        SpeedConfig next = current.copy();
        next.verticalAcceleration = value;
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    public static synchronized SpeedConfig setHorizontalSafetyLimit(double value) {
        SpeedConfig next = current.copy();
        next.maxHorizontalSpeed = value;
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    public static synchronized SpeedConfig setSpawnLift(double value) {
        SpeedConfig next = current.copy();
        next.spawnLiftStep = value;
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    public static boolean isUsageEnabled() {
        return current.enabled();
    }

    public static synchronized SpeedConfig setUsageEnabled(boolean enabled) {
        SpeedConfig next = current.copy();
        next.enabled = enabled;
        current = next.sanitize();
        safeWrite(current);
        return current;
    }

    private static ReloadResult load(boolean startup) {
        SpeedConfig defaults = SpeedConfig.defaults();
        try {
            Files.createDirectories(FILE.getParent());
            if (!Files.exists(FILE)) {
                current = defaults;
                safeWrite(current);
                if (startup) Bossmystrix.LOGGER.info("Submarine global speed config created: {}", FILE);
                return new ReloadResult(true, false, current, FILE);
            }

            try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                JsonObject speed = root.has("speed") && root.get("speed").isJsonObject()
                    ? root.getAsJsonObject("speed") : root;

                SpeedConfig loaded = defaults.copy();
                loaded.enabled = bool(root, "enabled", loaded.enabled);
                loaded.horizontalSpeed = number(speed, "horizontal", loaded.horizontalSpeed);
                loaded.verticalAcceleration = number(speed, "verticalAcceleration", loaded.verticalAcceleration);
                loaded.maxVerticalSpeed = number(speed, "maxVertical", loaded.maxVerticalSpeed);
                loaded.maxHorizontalSpeed = number(speed, "maxHorizontalSafety", loaded.maxHorizontalSpeed);
                loaded.spawnLiftStep = number(speed, "spawnLift", loaded.spawnLiftStep);

                current = loaded.sanitize();
                // Rewrite normalized schema so hand-edited legacy/root-level values migrate automatically.
                safeWrite(current);
                if (startup) Bossmystrix.LOGGER.info("Submarine global speed config loaded: {}", FILE);
                return new ReloadResult(true, false, current, FILE);
            }
        } catch (Exception ex) {
            Bossmystrix.LOGGER.error("Invalid submarine speed config {}. Safe defaults are active.", FILE, ex);
            current = defaults;
            if (!startup) {
                // Do not overwrite malformed JSON during an explicit reload: leave it available for repair.
                return new ReloadResult(false, true, current, FILE);
            }
            return new ReloadResult(false, true, current, FILE);
        }
    }

    private static boolean bool(JsonObject obj, String key, boolean fallback) {
        try {
            if (obj == null || !obj.has(key)) return fallback;
            return obj.get(key).getAsBoolean();
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static double number(JsonObject obj, String key, double fallback) {
        try {
            if (obj == null || !obj.has(key)) return fallback;
            return obj.get(key).getAsDouble();
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static void safeWrite(SpeedConfig config) {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                GSON.toJson(config.toJson(), writer);
            }
        } catch (IOException ex) {
            Bossmystrix.LOGGER.error("Could not write submarine speed config {}", FILE, ex);
        }
    }

    public record ReloadResult(boolean loaded, boolean fallback, SpeedConfig config, Path path) {}

    /** Immutable-by-convention snapshot. Setters are private to the manager and each publish uses a copy. */
    public static final class SpeedConfig {
        private boolean enabled;
        private double horizontalSpeed;
        private double verticalAcceleration;
        private double maxVerticalSpeed;
        private double maxHorizontalSpeed;
        private double spawnLiftStep;

        public static SpeedConfig defaults() {
            SpeedConfig c = new SpeedConfig();
            c.enabled = true;
            c.horizontalSpeed = 0.10;
            c.verticalAcceleration = 0.018;
            c.maxVerticalSpeed = 0.12;
            c.maxHorizontalSpeed = 0.55;
            c.spawnLiftStep = 0.025;
            return c;
        }

        private SpeedConfig copy() {
            SpeedConfig c = new SpeedConfig();
            c.enabled = enabled;
            c.horizontalSpeed = horizontalSpeed;
            c.verticalAcceleration = verticalAcceleration;
            c.maxVerticalSpeed = maxVerticalSpeed;
            c.maxHorizontalSpeed = maxHorizontalSpeed;
            c.spawnLiftStep = spawnLiftStep;
            return c;
        }

        private SpeedConfig sanitize() {
            SpeedConfig d = defaults();
            horizontalSpeed = clamp(horizontalSpeed, 0.005, 1.50, d.horizontalSpeed);
            verticalAcceleration = clamp(verticalAcceleration, 0.001, 0.20, d.verticalAcceleration);
            maxVerticalSpeed = clamp(maxVerticalSpeed, 0.01, 1.00, d.maxVerticalSpeed);
            maxHorizontalSpeed = clamp(maxHorizontalSpeed, 0.05, 3.00, d.maxHorizontalSpeed);
            spawnLiftStep = clamp(spawnLiftStep, 0.0, 0.25, d.spawnLiftStep);

            // A safety limit below the configured drive speed is contradictory and makes OP changes
            // look like they did not apply. Keep at least a small margin above the base movement value.
            maxHorizontalSpeed = Math.max(maxHorizontalSpeed, horizontalSpeed * 1.25);
            verticalAcceleration = Math.min(verticalAcceleration, maxVerticalSpeed);
            return this;
        }

        public boolean enabled() { return enabled; }
        public double horizontalSpeed() { return horizontalSpeed; }
        public double verticalAcceleration() { return verticalAcceleration; }
        public double maxVerticalSpeed() { return maxVerticalSpeed; }
        public double maxHorizontalSpeed() { return maxHorizontalSpeed; }
        public double spawnLiftStep() { return spawnLiftStep; }

        private JsonObject toJson() {
            JsonObject root = new JsonObject();
            root.addProperty("version", 2);
            root.addProperty("scope", "global");
            root.addProperty("enabled", enabled);
            root.addProperty("note", "OP commands /submarino uso activar|desactivar and /submarino velocidad ... save here immediately. Changes apply live and globally.");

            JsonObject speed = new JsonObject();
            speed.addProperty("horizontal", horizontalSpeed);
            speed.addProperty("verticalAcceleration", verticalAcceleration);
            speed.addProperty("maxVertical", maxVerticalSpeed);
            speed.addProperty("maxHorizontalSafety", maxHorizontalSpeed);
            speed.addProperty("spawnLift", spawnLiftStep);
            root.add("speed", speed);
            return root;
        }
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }

    private SubmarineSpeedConfigManager() {}
}
