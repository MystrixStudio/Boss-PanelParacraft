package com.bossmystrix.config;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.entity.DragonKind;
import com.bossmystrix.dragon.network.DragonControlStatPayload;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.network.HydraControlStatPayload;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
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

/** R98 server-safe JSON configuration for Hydra, Crystal and Thunder. */
public final class BossConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path ROOT = FabricLoader.getInstance().getConfigDir().resolve("bossmystrix").resolve("bosses");
    private static final Path HYDRA_FILE = ROOT.resolve("hydra.json");
    private static final Path CRYSTAL_FILE = ROOT.resolve("crystal.json");
    private static final Path THUNDER_FILE = ROOT.resolve("thunder.json");

    private static volatile HydraConfig hydra = HydraConfig.defaults();
    private static volatile DragonConfig crystal = DragonConfig.crystalDefaults();
    private static volatile DragonConfig thunder = DragonConfig.thunderDefaults();
    private static volatile boolean initialized;

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        reloadInternal(true);
    }

    public static synchronized ReloadResult reload() {
        return reloadInternal(false);
    }

    private static ReloadResult reloadInternal(boolean startup) {
        int loaded = 0;
        int fallback = 0;
        try { Files.createDirectories(ROOT); }
        catch (IOException ex) {
            Bossmystrix.LOGGER.error("Boss config directory could not be created: {}", ROOT, ex);
            return new ReloadResult(0, 3, ROOT);
        }

        LoadResult<HydraConfig> h = loadHydra();
        hydra = h.value(); loaded += h.loaded() ? 1 : 0; fallback += h.loaded() ? 0 : 1;
        LoadResult<DragonConfig> c = loadDragon(CRYSTAL_FILE, DragonConfig.crystalDefaults());
        crystal = c.value(); loaded += c.loaded() ? 1 : 0; fallback += c.loaded() ? 0 : 1;
        LoadResult<DragonConfig> t = loadDragon(THUNDER_FILE, DragonConfig.thunderDefaults());
        thunder = t.value(); loaded += t.loaded() ? 1 : 0; fallback += t.loaded() ? 0 : 1;

        if (startup) Bossmystrix.LOGGER.info("Boss configs ready: {} loaded, {} fallback(s), path={}", loaded, fallback, ROOT);
        return new ReloadResult(loaded, fallback, ROOT);
    }

    public static Path root() { return ROOT; }
    public static HydraConfig hydra() { return hydra; }
    public static DragonConfig dragon(DragonKind kind) { return kind == DragonKind.THUNDER ? thunder : crystal; }

    public static void applyToHydra(HydraEntity boss) {
        if (boss == null) return;
        HydraConfig cfg = hydra;
        boss.setMaxHealthHearts((float) (cfg.maxHealth * 0.5), true);
        boss.setBaseDamageHearts((float) cfg.baseDamageHearts);
        boss.setRoarImpulse((float) cfg.roarImpulse);
        boss.setSummonHealthScale((float) cfg.summonHealthScale);
        boss.setSummonDamageScale((float) cfg.summonDamageScale);
        boss.setSummonArmorScale((float) cfg.summonArmorScale);
    }

    public static void applyToDragon(AbstractDragonBossEntity boss) {
        if (boss == null) return;
        DragonConfig cfg = dragon(boss.dragonKind());
        boss.applyServerSpawnConfig(
            cfg.maxHealth,
            cfg.attackDamage,
            cfg.movementSpeed,
            cfg.followRange,
            cfg.targetRange,
            cfg.flightSpeed,
            cfg.flightHeight,
            cfg.orbitRadius,
            cfg.autoAi,
            cfg.multiTarget,
            cfg.maxConcurrentAttacks,
            cfg.panelFeedback
        );
    }

    public static boolean hydraPanelFeedback() { return hydra.panelFeedback; }
    public static boolean dragonPanelFeedback(DragonKind kind) { return dragon(kind).panelFeedback; }

    public static synchronized void captureHydraStat(int statId, HydraEntity boss) {
        if (boss == null || statId == HydraControlStatPayload.CURRENT_HEALTH_HEARTS) return;
        HydraConfig c = hydra.copy();
        switch (statId) {
            case HydraControlStatPayload.MAX_HEALTH_HEARTS -> c.maxHealth = boss.getMaxHealth();
            case HydraControlStatPayload.BASE_DAMAGE_HEARTS -> c.baseDamageHearts = boss.getBaseDamageHearts();
            case HydraControlStatPayload.ROAR_IMPULSE -> c.roarImpulse = boss.getRoarImpulse();
            case HydraControlStatPayload.SUMMON_HEALTH_SCALE -> c.summonHealthScale = boss.getSummonHealthScale();
            case HydraControlStatPayload.SUMMON_DAMAGE_SCALE -> c.summonDamageScale = boss.getSummonDamageScale();
            case HydraControlStatPayload.SUMMON_ARMOR_SCALE -> c.summonArmorScale = boss.getSummonArmorScale();
            default -> { return; }
        }
        hydra = c.sanitize();
        safeWrite(HYDRA_FILE, hydra.toJson());
    }

    public static synchronized void captureDragonStat(DragonKind kind, int statId, AbstractDragonBossEntity boss) {
        if (boss == null || statId == DragonControlStatPayload.CURRENT_HEALTH) return;
        DragonConfig c = dragon(kind).copy();
        switch (statId) {
            case DragonControlStatPayload.MAX_HEALTH -> c.maxHealth = boss.getMaxHealth();
            case DragonControlStatPayload.ATTACK_DAMAGE -> c.attackDamage = boss.liveAttackDamage();
            case DragonControlStatPayload.FLIGHT_HEIGHT -> c.flightHeight = boss.liveFlightHeight();
            case DragonControlStatPayload.FLIGHT_SPEED -> c.flightSpeed = boss.liveFlightSpeed();
            case DragonControlStatPayload.ORBIT_RADIUS -> c.orbitRadius = boss.liveOrbitRadius();
            default -> { return; }
        }
        c = c.sanitize(kind);
        if (kind == DragonKind.THUNDER) {
            thunder = c;
            safeWrite(THUNDER_FILE, c.toJson("Thunder Dragon"));
        } else {
            crystal = c;
            safeWrite(CRYSTAL_FILE, c.toJson("Crystal Dragon"));
        }
    }

    private static LoadResult<HydraConfig> loadHydra() {
        HydraConfig defaults = HydraConfig.defaults();
        if (!Files.exists(HYDRA_FILE)) {
            safeWrite(HYDRA_FILE, defaults.toJson());
            return new LoadResult<>(defaults, true);
        }
        try (Reader reader = Files.newBufferedReader(HYDRA_FILE, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            HydraConfig c = defaults.copy();
            JsonObject stats = object(root, "stats");
            JsonObject messages = object(root, "messages");
            int schemaVersion = integer(root, "version", 1);

            if (stats.has("maxHealth")) {
                c.maxHealth = number(stats, "maxHealth", c.maxHealth);
                // R100: migrate the untouched R98/R99 default (400k HP) to the new 4M HP encounter value.
                if (schemaVersion <= 2 && Math.abs(c.maxHealth - 400_000.0) < 0.0001) c.maxHealth = 4_000_000.0;
            } else if (stats.has("maxHealthHearts")) {
                // R91-R97 stored Hydra health in hearts. Convert to raw health points.
                double legacyHearts = number(stats, "maxHealthHearts", c.maxHealth * 0.5);
                c.maxHealth = legacyHearts * 2.0;
                // Migrate the untouched legacy default (500 hearts / 1000 HP) to R100's 4M HP.
                if (schemaVersion <= 2 && Math.abs(legacyHearts - 500.0) < 0.0001) c.maxHealth = 4_000_000.0;
            }

            c.baseDamageHearts = number(stats, "baseDamageHearts", c.baseDamageHearts);
            c.roarImpulse = number(stats, "roarImpulse", c.roarImpulse);
            c.summonHealthScale = number(stats, "summonHealthScale", c.summonHealthScale);
            c.summonDamageScale = number(stats, "summonDamageScale", c.summonDamageScale);
            c.summonArmorScale = number(stats, "summonArmorScale", c.summonArmorScale);
            c.panelFeedback = bool(messages, "panelFeedback", c.panelFeedback);
            HydraConfig sanitized = c.sanitize();
            if (schemaVersion <= 2) safeWrite(HYDRA_FILE, sanitized.toJson());
            return new LoadResult<>(sanitized, true);
        } catch (Exception ex) {
            Bossmystrix.LOGGER.error("Invalid boss config {}. Safe defaults are being used; fix the JSON and run /bossmystrix config reload.", HYDRA_FILE, ex);
            return new LoadResult<>(defaults, false);
        }
    }

    private static LoadResult<DragonConfig> loadDragon(Path file, DragonConfig defaults) {
        DragonKind kind = file.equals(THUNDER_FILE) ? DragonKind.THUNDER : DragonKind.CRYSTAL;
        if (!Files.exists(file)) {
            safeWrite(file, defaults.toJson(kind.displayName()));
            return new LoadResult<>(defaults, true);
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            DragonConfig c = defaults.copy();
            JsonObject stats = object(root, "stats");
            JsonObject targeting = object(root, "targeting");
            JsonObject flight = object(root, "flight");
            JsonObject behavior = object(root, "behavior");
            JsonObject messages = object(root, "messages");
            int schemaVersion = integer(root, "version", 1);

            c.maxHealth = number(stats, "maxHealth", c.maxHealth);
            // Upgrade only known untouched defaults; preserve operator-customized health values.
            if (schemaVersion <= 2) {
                double legacyDefault = kind == DragonKind.THUNDER ? 650.0 : 500.0;
                if (Math.abs(c.maxHealth - legacyDefault) < 0.0001 || Math.abs(c.maxHealth - 200_000.0) < 0.0001) {
                    c.maxHealth = 2_000_000.0;
                }
            }
            c.attackDamage = number(stats, "attackDamage", c.attackDamage);
            c.movementSpeed = number(stats, "movementSpeed", c.movementSpeed);
            c.followRange = number(targeting, "followRange", c.followRange);
            c.targetRange = number(targeting, "targetRange", c.targetRange);
            c.flightSpeed = number(flight, "speed", c.flightSpeed);
            c.flightHeight = number(flight, "height", c.flightHeight);
            c.orbitRadius = number(flight, "orbitRadius", c.orbitRadius);
            c.autoAi = bool(behavior, "autoAi", c.autoAi);
            c.multiTarget = bool(behavior, "multiTarget", c.multiTarget);
            c.maxConcurrentAttacks = integer(behavior, "maxConcurrentAttacks", c.maxConcurrentAttacks);
            c.panelFeedback = bool(messages, "panelFeedback", c.panelFeedback);
            DragonConfig sanitized = c.sanitize(kind);
            if (schemaVersion <= 2) safeWrite(file, sanitized.toJson(kind.displayName()));
            return new LoadResult<>(sanitized, true);
        } catch (Exception ex) {
            Bossmystrix.LOGGER.error("Invalid boss config {}. Safe defaults are being used; fix the JSON and run /bossmystrix config reload.", file, ex);
            return new LoadResult<>(defaults, false);
        }
    }

    private static JsonObject object(JsonObject root, String name) {
        JsonElement e = root.get(name);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    private static double number(JsonObject obj, String key, double fallback) {
        try {
            JsonElement e = obj.get(key);
            double v = e == null ? fallback : e.getAsDouble();
            return Double.isFinite(v) ? v : fallback;
        } catch (RuntimeException ex) { return fallback; }
    }

    private static int integer(JsonObject obj, String key, int fallback) {
        try {
            JsonElement e = obj.get(key);
            return e == null ? fallback : e.getAsInt();
        } catch (RuntimeException ex) { return fallback; }
    }

    private static boolean bool(JsonObject obj, String key, boolean fallback) {
        try {
            JsonElement e = obj.get(key);
            return e == null ? fallback : e.getAsBoolean();
        } catch (RuntimeException ex) { return fallback; }
    }

    private static void safeWrite(Path file, JsonObject root) {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                GSON.toJson(root, writer);
            }
        } catch (IOException ex) {
            Bossmystrix.LOGGER.error("Could not write boss config {}", file, ex);
        }
    }

    public record ReloadResult(int loaded, int fallback, Path path) {}
    private record LoadResult<T>(T value, boolean loaded) {}

    public static final class HydraConfig {
        double maxHealth;
        double baseDamageHearts;
        double roarImpulse;
        double summonHealthScale;
        double summonDamageScale;
        double summonArmorScale;
        boolean panelFeedback;

        static HydraConfig defaults() {
            HydraConfig c = new HydraConfig();
            c.maxHealth = 4_000_000.0;
            c.baseDamageHearts = 7.0;
            c.roarImpulse = 5.0;
            c.summonHealthScale = 1.0;
            c.summonDamageScale = 1.0;
            c.summonArmorScale = 1.0;
            c.panelFeedback = false;
            return c;
        }

        HydraConfig copy() {
            HydraConfig c = new HydraConfig();
            c.maxHealth = maxHealth; c.baseDamageHearts = baseDamageHearts; c.roarImpulse = roarImpulse;
            c.summonHealthScale = summonHealthScale; c.summonDamageScale = summonDamageScale;
            c.summonArmorScale = summonArmorScale; c.panelFeedback = panelFeedback;
            return c;
        }

        HydraConfig sanitize() {
            maxHealth = clamp(maxHealth, 2.0, 1_000_000_000.0, 4_000_000.0);
            baseDamageHearts = clamp(baseDamageHearts, 0.01, 1_000_000_000.0, 7.0);
            roarImpulse = clamp(roarImpulse, 0.0, 100.0, 5.0);
            summonHealthScale = clamp(summonHealthScale, 0.01, 1000.0, 1.0);
            summonDamageScale = clamp(summonDamageScale, 0.01, 1000.0, 1.0);
            summonArmorScale = clamp(summonArmorScale, 0.01, 1000.0, 1.0);
            return this;
        }

        JsonObject toJson() {
            JsonObject root = new JsonObject();
            root.addProperty("version", 3);
            root.addProperty("boss", "Hydra");
            root.addProperty("note", "Edit while the server is stopped, or run /bossmystrix config reload. Reload affects future spawns only.");
            JsonObject stats = new JsonObject();
            stats.addProperty("maxHealth", maxHealth);
            stats.addProperty("baseDamageHearts", baseDamageHearts);
            stats.addProperty("roarImpulse", roarImpulse);
            stats.addProperty("summonHealthScale", summonHealthScale);
            stats.addProperty("summonDamageScale", summonDamageScale);
            stats.addProperty("summonArmorScale", summonArmorScale);
            root.add("stats", stats);
            JsonObject messages = new JsonObject();
            messages.addProperty("panelFeedback", panelFeedback);
            root.add("messages", messages);
            return root;
        }
    }

    public static final class DragonConfig {
        double maxHealth;
        double attackDamage;
        double movementSpeed;
        double followRange;
        double targetRange;
        double flightSpeed;
        double flightHeight;
        double orbitRadius;
        boolean autoAi;
        boolean multiTarget;
        int maxConcurrentAttacks;
        boolean panelFeedback;

        static DragonConfig crystalDefaults() {
            DragonConfig c = new DragonConfig();
            c.maxHealth = 2_000_000.0; c.attackDamage = 38.0; c.movementSpeed = 0.30;
            c.followRange = 96.0; c.targetRange = 160.0;
            c.flightSpeed = 0.78; c.flightHeight = 40.0; c.orbitRadius = 31.0;
            c.autoAi = true; c.multiTarget = true; c.maxConcurrentAttacks = 2; c.panelFeedback = false;
            return c;
        }

        static DragonConfig thunderDefaults() {
            DragonConfig c = new DragonConfig();
            c.maxHealth = 2_000_000.0; c.attackDamage = 15.0; c.movementSpeed = 0.36;
            c.followRange = 96.0; c.targetRange = 160.0;
            c.flightSpeed = 1.05; c.flightHeight = 34.0; c.orbitRadius = 23.0;
            c.autoAi = true; c.multiTarget = true; c.maxConcurrentAttacks = 3; c.panelFeedback = false;
            return c;
        }

        DragonConfig copy() {
            DragonConfig c = new DragonConfig();
            c.maxHealth=maxHealth; c.attackDamage=attackDamage; c.movementSpeed=movementSpeed;
            c.followRange=followRange; c.targetRange=targetRange; c.flightSpeed=flightSpeed;
            c.flightHeight=flightHeight; c.orbitRadius=orbitRadius; c.autoAi=autoAi;
            c.multiTarget=multiTarget; c.maxConcurrentAttacks=maxConcurrentAttacks; c.panelFeedback=panelFeedback;
            return c;
        }

        DragonConfig sanitize(DragonKind kind) {
            DragonConfig d = kind == DragonKind.THUNDER ? thunderDefaults() : crystalDefaults();
            maxHealth = clamp(maxHealth, 1.0, 100_000_000.0, d.maxHealth);
            attackDamage = clamp(attackDamage, 0.0, 10_000_000.0, d.attackDamage);
            movementSpeed = clamp(movementSpeed, 0.01, 4.0, d.movementSpeed);
            followRange = clamp(followRange, 8.0, 512.0, d.followRange);
            targetRange = clamp(targetRange, 16.0, 512.0, d.targetRange);
            flightSpeed = clamp(flightSpeed, 0.05, 5.0, d.flightSpeed);
            flightHeight = clamp(flightHeight, 4.0, 512.0, d.flightHeight);
            orbitRadius = clamp(orbitRadius, 4.0, 256.0, d.orbitRadius);
            maxConcurrentAttacks = Math.max(0, Math.min(8, maxConcurrentAttacks));
            return this;
        }

        JsonObject toJson(String bossName) {
            JsonObject root = new JsonObject();
            root.addProperty("version", 3);
            root.addProperty("boss", bossName);
            root.addProperty("note", "Edit while the server is stopped, or run /bossmystrix config reload. Reload affects future spawns only.");
            JsonObject stats = new JsonObject();
            stats.addProperty("maxHealth", maxHealth);
            stats.addProperty("attackDamage", attackDamage);
            stats.addProperty("movementSpeed", movementSpeed);
            root.add("stats", stats);
            JsonObject targeting = new JsonObject();
            targeting.addProperty("followRange", followRange);
            targeting.addProperty("targetRange", targetRange);
            root.add("targeting", targeting);
            JsonObject flight = new JsonObject();
            flight.addProperty("speed", flightSpeed);
            flight.addProperty("height", flightHeight);
            flight.addProperty("orbitRadius", orbitRadius);
            root.add("flight", flight);
            JsonObject behavior = new JsonObject();
            behavior.addProperty("autoAi", autoAi);
            behavior.addProperty("multiTarget", multiTarget);
            behavior.addProperty("maxConcurrentAttacks", maxConcurrentAttacks);
            root.add("behavior", behavior);
            JsonObject messages = new JsonObject();
            messages.addProperty("panelFeedback", panelFeedback);
            root.add("messages", messages);
            return root;
        }
    }

    private static double clamp(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) return fallback;
        return Math.max(min, Math.min(max, value));
    }

    private BossConfigManager() {}
}
