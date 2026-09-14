package com.bossmystrix.hydra.debug;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.combat.HydraFlameManager;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * High-detail diagnostic subsystem for the Hydra port.
 *
 * Files are intentionally plain text so a server owner can inspect them without special tools.
 * Runtime exceptions in custom Hydra logic are assigned an error id and written into /errors.
 */
public final class HydraDiagnostics {
    private static final Logger LOGGER = LoggerFactory.getLogger("bossmystrix-hydra-debug");
    private static final Object IO_LOCK = new Object();
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final DateTimeFormatter LINE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final AtomicInteger ERROR_SEQUENCE = new AtomicInteger();
    private static final Set<UUID> WATCHERS = Collections.synchronizedSet(new HashSet<>());
    private static final Set<HydraEntity> ACTIVE_HYDRAS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Deque<ErrorSummary> RECENT_ERRORS = new ArrayDeque<>();
    private static final Map<String, Long> LAST_PERF_WARNING = Collections.synchronizedMap(new HashMap<>());

    private static Path root;
    private static Path sessionsDir;
    private static Path errorsDir;
    private static Path reportsDir;
    private static Path snapshotsDir;
    private static Path latestLog;
    private static Path sessionLog;
    private static Path settingsFile;
    private static MinecraftServer server;
    private static boolean initialized;
    private static boolean enabled = true;
    private static boolean chatErrors = false;
    private static boolean chatWarnings = false;
    private static boolean verboseEvents = false;
    private static boolean quietMode = true;
    private static double performanceWarnMs = 5.0;
    private static volatile long lastWatcherChatMillis;
    private static volatile long lastVerboseConsoleMillis;

    public static void init() {
        if (initialized) return;
        initialized = true;

        root = FabricLoader.getInstance().getGameDir().resolve("bossmystrix-debug");
        sessionsDir = root.resolve("sessions");
        errorsDir = root.resolve("errors");
        reportsDir = root.resolve("reports");
        snapshotsDir = root.resolve("snapshots");
        latestLog = root.resolve("latest.log");
        settingsFile = root.resolve("settings.properties");
        sessionLog = sessionsDir.resolve("hydra-" + FILE_TIME.format(LocalDateTime.now()) + ".log");

        try {
            Files.createDirectories(sessionsDir);
            Files.createDirectories(errorsDir);
            Files.createDirectories(reportsDir);
            Files.createDirectories(snapshotsDir);
            writeReadme();
            loadOrCreateSettings();
            Files.writeString(latestLog, "", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            Files.writeString(sessionLog, "", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            LOGGER.error("Could not initialize bossmystrix-debug folder", ex);
        }

        info("DEBUG", "Diagnostics initialized. HydraPort=" + HydraBootstrap.HYDRA_PORT_REVISION + " Folder=" + displayPath(root)
            + " enabled=" + enabled + " verboseEvents=" + verboseEvents
            + " performanceWarnMs=" + performanceWarnMs);
        runStartupAssetPreflight();
    }

    public static void onServerStarted(MinecraftServer minecraftServer) {
        server = minecraftServer;
        info("SERVER", "Server started. Running Hydra asset/registry health check.");
        HealthReport report = runHealthCheck(minecraftServer, true);
        if (!report.ok()) {
            broadcast(Component.literal("[BossMystrix Debug] Health check: " + report.errors()
                    + " error(s), " + report.warnings() + " warning(s). Use /bossmystrix debug report")
                .withStyle(ChatFormatting.RED), true);
        }
    }

    public static void onServerStopping(MinecraftServer minecraftServer) {
        info("SERVER", "Server stopping. Active Hydra diagnostics session is closing.");
        server = null;
        WATCHERS.clear();
    }

    public static void info(String category, String message) {
        write("INFO", category, message);
        LOGGER.info("[{}] {}", category, message);
    }

    public static void event(String category, String message) {
        if (!enabled) return;
        // R91 quiet mode: normal combat/admin events are not converted into text unless an OP
        // explicitly enables verbose diagnostics or attaches a debug watcher.
        if (!verboseEvents && WATCHERS.isEmpty()) return;
        write("EVENT", category, message);
        long now = System.currentTimeMillis();
        // Hard sampling protects both server console and client chat even if debug is intentionally enabled.
        if (verboseEvents && now - lastVerboseConsoleMillis >= 100L) {
            lastVerboseConsoleMillis = now;
            LOGGER.info("[EVENT/{}] {}", category, message);
        }
        if (!WATCHERS.isEmpty() && now - lastWatcherChatMillis >= 250L) {
            lastWatcherChatMillis = now;
            broadcastWatchers(Component.literal("[Hydra " + category + "] " + message).withStyle(ChatFormatting.DARK_AQUA));
        }
    }

    public static void warn(String category, String message) {
        write("WARN", category, message);
        if (!quietMode) LOGGER.warn("[{}] {}", category, message);
        if (chatWarnings) {
            broadcast(Component.literal("[BossMystrix Debug/WARN] " + category + ": " + message)
                .withStyle(ChatFormatting.YELLOW), false);
        }
    }

    /** Returns the generated error id. */
    public static String error(String category, String message, Throwable throwable, HydraEntity hydra) {
        String id = "HYDRA-" + FILE_TIME.format(LocalDateTime.now()) + "-" + String.format("%03d", ERROR_SEQUENCE.incrementAndGet());
        write("ERROR", category, id + " " + message + (hydra == null ? "" : " entity=" + hydra.getId() + "/" + hydra.getUUID()));
        LOGGER.error("[{}] {} {}", category, id, message, throwable);

        Path report = errorsDir == null ? null : errorsDir.resolve(id + ".txt");
        if (report != null) {
            StringBuilder out = new StringBuilder(8192);
            out.append("BossMystrix Hydra Error Report\n")
                .append("========================================\n")
                .append("Error ID: ").append(id).append('\n')
                .append("Time: ").append(LINE_TIME.format(LocalDateTime.now())).append('\n')
                .append("Category: ").append(category).append('\n')
                .append("Message: ").append(message).append("\n\n")
                .append(environmentSummary()).append("\n");
            if (hydra != null) {
                out.append("Hydra snapshot\n----------------------------------------\n")
                    .append(safeHydraSnapshot(hydra)).append("\n\n");
            }
            if (throwable != null) {
                StringWriter sw = new StringWriter();
                throwable.printStackTrace(new PrintWriter(sw));
                out.append("Stack trace\n----------------------------------------\n").append(sw);
            }
            safeWrite(report, out.toString(), false);
        }

        synchronized (RECENT_ERRORS) {
            RECENT_ERRORS.addFirst(new ErrorSummary(id, category, message, report));
            while (RECENT_ERRORS.size() > 20) RECENT_ERRORS.removeLast();
        }

        if (chatErrors) {
            String file = report == null ? "(report unavailable)" : displayPath(report);
            broadcast(Component.literal("[BossMystrix Debug/ERROR] " + id + " - " + message + " | " + file)
                .withStyle(ChatFormatting.RED), true);
        }
        return id;
    }

    public static void performance(String key, long elapsedNanos, HydraEntity hydra) {
        if (!enabled || !verboseEvents) return;
        double millis = elapsedNanos / 1_000_000.0;
        if (millis < performanceWarnMs) return;
        long now = System.currentTimeMillis();
        Long last = LAST_PERF_WARNING.get(key);
        if (last != null && now - last < 10_000L) return;
        LAST_PERF_WARNING.put(key, now);
        warn("PERFORMANCE", key + " took " + String.format("%.3f", millis) + " ms"
            + (hydra == null ? "" : " on Hydra #" + hydra.getId()));
    }

    public static HealthReport runHealthCheck(MinecraftServer minecraftServer, boolean writeFile) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> passed = new ArrayList<>();

        String[] resources = requiredResources();
        for (String resource : resources) {
            if (resourceExists(resource)) passed.add("RESOURCE OK: " + resource);
            else errors.add("MISSING RESOURCE: " + resource);
        }

        validateGeometryUv(errors, warnings, passed);
        validateHeadVariantSkeletons(errors, passed);
        validateDetachedHeadRoot(errors, passed);
        validateAnimationNames(errors, passed);
        validateAnimationBoneReferences(errors, passed);
        validateAnimationPartitions(errors, passed);
        validateModelBones(errors, passed);
        validateSoundDefinitions(errors, warnings, passed);
        passed.add("Active flamethrower display projectiles: " + HydraFlameManager.activeCount());

        int hydras = 0;
        int faulted = 0;
        for (HydraEntity hydra : loadedHydras()) {
            if (hydra.isRemoved() || hydra.level().isClientSide) continue;
            hydras++;
            if (hydra.isDebugFaulted()) faulted++;
            validateHydraRuntime(hydra, errors, warnings, passed);
        }
        if (faulted > 0) errors.add("FAULTED HYDRAS: " + faulted + " instance(s) are quarantined due to runtime exceptions.");
        passed.add("Runtime Hydra count observed during health check: " + hydras);

        HealthReport result = new HealthReport(errors.isEmpty(), errors.size(), warnings.size(), passed.size(), null);
        if (writeFile && reportsDir != null) {
            Path file = reportsDir.resolve("health-" + FILE_TIME.format(LocalDateTime.now()) + ".txt");
            StringBuilder text = new StringBuilder();
            text.append("BossMystrix Hydra Health Report\n")
                .append("========================================\n")
                .append(environmentSummary()).append('\n')
                .append("Result: ").append(errors.isEmpty() ? "PASS" : "FAIL").append('\n')
                .append("Passed: ").append(passed.size()).append('\n')
                .append("Warnings: ").append(warnings.size()).append('\n')
                .append("Errors: ").append(errors.size()).append("\n\n");
            appendSection(text, "ERRORS", errors);
            appendSection(text, "WARNINGS", warnings);
            appendSection(text, "PASSED", passed);
            safeWrite(file, text.toString(), false);
            result = new HealthReport(errors.isEmpty(), errors.size(), warnings.size(), passed.size(), file);
            info("HEALTH", "Health report " + (result.ok() ? "PASS" : "FAIL") + " -> " + displayPath(file));
        }
        return result;
    }

    public static Path writeSnapshot(HydraEntity hydra, String reason) {
        if (snapshotsDir == null) return null;
        String safeReason = reason == null ? "manual" : reason.replaceAll("[^a-zA-Z0-9_-]", "_");
        Path file = snapshotsDir.resolve("hydra-" + hydra.getId() + "-" + safeReason + "-"
            + FILE_TIME.format(LocalDateTime.now()) + ".txt");
        String text = "BossMystrix Hydra Snapshot\n========================================\n"
            + environmentSummary() + "\nReason: " + reason + "\n\n" + safeHydraSnapshot(hydra) + "\n";
        safeWrite(file, text, false);
        event("SNAPSHOT", "Hydra #" + hydra.getId() + " snapshot -> " + displayPath(file));
        return file;
    }


    public static void registerHydra(HydraEntity hydra) {
        ACTIVE_HYDRAS.add(hydra);
    }

    public static List<HydraEntity> loadedHydras() {
        synchronized (ACTIVE_HYDRAS) {
            return ACTIVE_HYDRAS.stream().filter(h -> h != null && !h.isRemoved()).toList();
        }
    }

    public static List<ErrorSummary> recentErrors() {
        synchronized (RECENT_ERRORS) {
            return List.copyOf(RECENT_ERRORS);
        }
    }

    public static void setWatcher(ServerPlayer player, boolean watching) {
        if (watching) WATCHERS.add(player.getUUID());
        else WATCHERS.remove(player.getUUID());
        event("CHAT", player.getGameProfile().getName() + (watching ? " enabled" : " disabled") + " Hydra debug watch.");
    }

    public static boolean isWatcher(ServerPlayer player) {
        return WATCHERS.contains(player.getUUID());
    }

    public static boolean isEnabled() { return enabled; }
    public static boolean isVerboseEvents() { return verboseEvents; }
    public static double performanceWarnMs() { return performanceWarnMs; }
    public static Path root() { return root; }
    public static Path sessionLog() { return sessionLog; }

    public static void setVerboseEvents(boolean value) {
        verboseEvents = value;
        info("DEBUG", "verboseEvents=" + value);
    }

    private static void validateHydraRuntime(HydraEntity hydra, List<String> errors, List<String> warnings, List<String> passed) {
        if (!Double.isFinite(hydra.getX()) || !Double.isFinite(hydra.getY()) || !Double.isFinite(hydra.getZ()))
            errors.add("Hydra #" + hydra.getId() + " has non-finite position.");
        if (!Float.isFinite(hydra.getHealth()) || !Float.isFinite(hydra.getMaxHealth()))
            errors.add("Hydra #" + hydra.getId() + " has non-finite health.");
        if (hydra.getHealth() > hydra.getMaxHealth() + 0.01f)
            warnings.add("Hydra #" + hydra.getId() + " health exceeds max health.");
        int mask = hydra.getHeadMask();
        if (mask < 0 || mask > 7) errors.add("Hydra #" + hydra.getId() + " invalid head mask=" + mask);
        else passed.add("Hydra #" + hydra.getId() + " runtime state valid (headMask=" + mask + ").");
        if (hydra.tickCount > 5) {
            int activeParts = hydra.multipartActiveCount();
            int expectedParts = hydra.multipartExpectedCount();
            if (activeParts != expectedParts)
                errors.add("Hydra #" + hydra.getId() + " R13 multipart hurtbox count mismatch active=" + activeParts + " expected=" + expectedParts);
            else passed.add("Hydra #" + hydra.getId() + " R13 multipart hurtboxes OK (" + activeParts + "/" + expectedParts + ").");
        }
    }


    /**
     * Static preflight runs before GeckoLib's resource reload. It cannot stop GeckoLib from
     * loading malformed resources, but it produces a direct BossMystrix report explaining
     * the exact file/bone/cube before GeckoLib emits a lower-level baking exception.
     */
    private static void runStartupAssetPreflight() {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> passed = new ArrayList<>();

        for (String resource : requiredResources()) {
            if (!resourceExists(resource)) errors.add("MISSING RESOURCE: " + resource);
        }
        validateGeometryUv(errors, warnings, passed);
        validateHeadVariantSkeletons(errors, passed);
        validateDetachedHeadRoot(errors, passed);
        validateAnimationBoneReferences(errors, passed);
        validateAnimationPartitions(errors, passed);
        validateSoundDefinitions(errors, warnings, passed);

        Path file = reportsDir == null ? null : reportsDir.resolve("asset-preflight-" + FILE_TIME.format(LocalDateTime.now()) + ".txt");
        if (file != null) {
            StringBuilder out = new StringBuilder(8192)
                .append("BossMystrix Hydra Startup Asset Preflight\n")
                .append("========================================\n")
                .append("Time: ").append(LINE_TIME.format(LocalDateTime.now())).append('\n')
                .append("Errors: ").append(errors.size()).append('\n')
                .append("Warnings: ").append(warnings.size()).append("\n\n");
            appendSection(out, "ERRORS", errors);
            appendSection(out, "WARNINGS", warnings);
            appendSection(out, "PASSED", passed);
            safeWrite(file, out.toString(), false);
        }

        if (errors.isEmpty()) {
            info("ASSET_PREFLIGHT", "PASS: Hydra geometry UV, stable head-variant skeleton, R9 animation partitions, R13 multipart source helpers + animated torso segmentation, passive-rest bake and animation bone references validated."
                + (file == null ? "" : " Report=" + displayPath(file)));
        } else {
            for (String error : errors) write("ERROR", "ASSET_PREFLIGHT", error);
            LOGGER.error("[ASSET_PREFLIGHT] FAIL: {} model/resource error(s). Report={}", errors.size(), displayPath(file));
        }
    }

    /**
     * GeckoLib 4.8.x requires every cube that reaches BakedModelFactory to contain UV data.
     * A cube with no `uv` member deserializes with UVUnion == null and can fail the whole
     * resource reload. ModelEngine helper OBB/hitbox cubes must therefore stay as bones only,
     * not as render cubes.
     */
    private static void validateGeometryUv(List<String> errors, List<String> warnings, List<String> passed) {
        List<String> models = new ArrayList<>();
        models.add("assets/bossmystrix/geo/entity/hydra.geo.json");
        for (int i = 0; i < 8; i++) models.add("assets/bossmystrix/geo/entity/hydra_heads_" + i + ".geo.json");
        models.add("assets/bossmystrix/geo/entity/hydra_head.geo.json");
        models.add("assets/bossmystrix/geo/entity/hydra_ground_break.geo.json");
        models.add("assets/bossmystrix/geo/entity/hydra_parts.geo.json");

        for (String path : models) {
            int cubes = 0;
            int localErrors = 0;
            try (InputStream stream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(path)) {
                if (stream == null) continue; // requiredResources reports missing files separately

                JsonObject rootObject = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                JsonArray geometries = rootObject.getAsJsonArray("minecraft:geometry");
                if (geometries == null || geometries.isEmpty()) {
                    errors.add("MODEL STRUCTURE ERROR: " + path + " has no minecraft:geometry array.");
                    continue;
                }

                for (JsonElement geometryElement : geometries) {
                    JsonObject geometry = geometryElement.getAsJsonObject();
                    JsonArray bones = geometry.getAsJsonArray("bones");
                    if (bones == null) continue;

                    for (JsonElement boneElement : bones) {
                        JsonObject bone = boneElement.getAsJsonObject();
                        String boneName = bone.has("name") ? bone.get("name").getAsString() : "<unnamed>";
                        JsonArray boneCubes = bone.getAsJsonArray("cubes");
                        if (boneCubes == null) continue;

                        for (int cubeIndex = 0; cubeIndex < boneCubes.size(); cubeIndex++) {
                            cubes++;
                            JsonObject cube = boneCubes.get(cubeIndex).getAsJsonObject();
                            JsonElement uv = cube.get("uv");
                            if (uv == null || uv.isJsonNull()) {
                                errors.add("MODEL UV ERROR: " + path + " bone=" + boneName + " cube=" + cubeIndex + " has no uv; GeckoLib would bake UVUnion=null.");
                                localErrors++;
                                continue;
                            }

                            if (uv.isJsonObject() && uv.getAsJsonObject().entrySet().isEmpty()) {
                                errors.add("MODEL UV ERROR: " + path + " bone=" + boneName + " cube=" + cubeIndex + " has an empty face-UV object.");
                                localErrors++;
                            } else if (!uv.isJsonObject() && !uv.isJsonArray()) {
                                warnings.add("MODEL UV WARNING: " + path + " bone=" + boneName + " cube=" + cubeIndex + " uses unexpected uv type=" + uv.getClass().getSimpleName());
                            }
                        }
                    }
                }

                if (localErrors == 0) passed.add("MODEL UV OK: " + path + " cubes=" + cubes);
            } catch (Exception ex) {
                errors.add("MODEL PARSE ERROR: " + path + " -> " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
            }
        }
    }

    /**
     * Every severed-head model must keep the exact same armature. ModelEngine's
     * changepart/partvis does not delete bones; it only changes mesh/visibility. Keeping a
     * stable GeckoLib skeleton prevents animation snapshots from being applied to a different
     * hierarchy when the entity changes head mask in the middle of a render session.
     */
    private static void validateHeadVariantSkeletons(List<String> errors, List<String> passed) {
        List<String> expected = readSkeletonSignature("assets/bossmystrix/geo/entity/hydra_heads_0.geo.json", errors);
        if (expected == null) return;

        for (int mask = 1; mask < 8; mask++) {
            String path = "assets/bossmystrix/geo/entity/hydra_heads_" + mask + ".geo.json";
            List<String> actual = readSkeletonSignature(path, errors);
            if (actual == null) continue;
            if (!expected.equals(actual)) {
                int first = -1;
                int size = Math.min(expected.size(), actual.size());
                for (int i = 0; i < size; i++) {
                    if (!expected.get(i).equals(actual.get(i))) { first = i; break; }
                }
                errors.add("HEAD VARIANT SKELETON ERROR: " + path + " differs from mask 0"
                    + (first >= 0 ? " at bone index=" + first + " expected=" + expected.get(first) + " actual=" + actual.get(first)
                    : " boneCount expected=" + expected.size() + " actual=" + actual.size()));
            } else {
                passed.add("HEAD VARIANT SKELETON OK: mask=" + mask + " bones=" + actual.size());
            }
        }
    }

    private static List<String> readSkeletonSignature(String path, List<String> errors) {
        try (InputStream stream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) return null;
            JsonObject rootObject = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray geometries = rootObject.getAsJsonArray("minecraft:geometry");
            if (geometries == null || geometries.isEmpty()) return null;
            JsonArray bones = geometries.get(0).getAsJsonObject().getAsJsonArray("bones");
            if (bones == null) return null;

            List<String> signature = new ArrayList<>(bones.size());
            for (JsonElement boneElement : bones) {
                JsonObject bone = boneElement.getAsJsonObject();
                signature.add((bone.has("name") ? bone.get("name").getAsString() : "<unnamed>")
                    + "|parent=" + (bone.has("parent") ? bone.get("parent").getAsString() : "")
                    + "|pivot=" + (bone.has("pivot") ? bone.get("pivot").toString() : "[]")
                    + "|rotation=" + (bone.has("rotation") ? bone.get("rotation").toString() : "[]"));
            }
            return signature;
        } catch (Exception ex) {
            errors.add("HEAD VARIANT SKELETON PARSE ERROR: " + path + " -> " + ex.getMessage());
            return null;
        }
    }

    /**
     * R9 detached-head invariant: the exported head model is rebased to the summon/cut point.
     * The source ModelEngine root neck_3_head_4 lived at [0,26,58] inside the full Hydra rig;
     * leaving that absolute pivot in a standalone GeckoLib entity renders the mesh several
     * blocks away from its physical hitbox. The standalone model must therefore root at 0,0,0.
     */
    private static void validateDetachedHeadRoot(List<String> errors, List<String> passed) {
        String path = "assets/bossmystrix/geo/entity/hydra_head.geo.json";
        try (InputStream stream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) return;
            JsonObject rootObject = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray geometries = rootObject.getAsJsonArray("minecraft:geometry");
            if (geometries == null || geometries.isEmpty()) return;
            JsonArray bones = geometries.get(0).getAsJsonObject().getAsJsonArray("bones");
            if (bones == null) return;

            for (JsonElement element : bones) {
                JsonObject bone = element.getAsJsonObject();
                if (!bone.has("name") || !"neck_3_head_4".equals(bone.get("name").getAsString())) continue;
                JsonArray pivot = bone.getAsJsonArray("pivot");
                if (pivot == null || pivot.size() != 3) {
                    errors.add("R9 DETACHED HEAD ROOT ERROR: neck_3_head_4 has no readable pivot.");
                    return;
                }
                boolean zero = true;
                for (JsonElement value : pivot)
                    if (Math.abs(value.getAsDouble()) > 1.0e-6) zero = false;
                if (!zero)
                    errors.add("R9 DETACHED HEAD ROOT ERROR: neck_3_head_4 must be rebased to [0,0,0], got " + pivot
                        + "; rendered head would be offset from physics/hitbox.");
                else
                    passed.add("R9 DETACHED HEAD ROOT OK: neck_3_head_4 pivot=[0,0,0]; visual model is aligned to entity physics origin.");
                return;
            }
            errors.add("R9 DETACHED HEAD ROOT ERROR: missing root bone neck_3_head_4.");
        } catch (Exception ex) {
            errors.add("R9 DETACHED HEAD ROOT VALIDATION ERROR: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    /** Ensure animation JSON never references a bone absent from the stable Hydra armature. */
    private static void validateAnimationBoneReferences(List<String> errors, List<String> passed) {
        String modelPath = "assets/bossmystrix/geo/entity/hydra_heads_0.geo.json";
        String animationPath = "assets/bossmystrix/animations/entity/hydra.animation.json";
        try (InputStream modelStream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(modelPath);
             InputStream animationStream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(animationPath)) {
            if (modelStream == null || animationStream == null) return;

            JsonObject modelRoot = JsonParser.parseReader(new InputStreamReader(modelStream, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray bones = modelRoot.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            Set<String> modelBones = new HashSet<>();
            for (JsonElement boneElement : bones) {
                JsonObject bone = boneElement.getAsJsonObject();
                if (bone.has("name")) modelBones.add(bone.get("name").getAsString());
            }

            JsonObject animationRoot = JsonParser.parseReader(new InputStreamReader(animationStream, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject animations = animationRoot.getAsJsonObject("animations");
            int refs = 0;
            int localErrors = 0;
            for (Map.Entry<String, JsonElement> animationEntry : animations.entrySet()) {
                JsonObject animation = animationEntry.getValue().getAsJsonObject();
                JsonObject animatedBones = animation.getAsJsonObject("bones");
                if (animatedBones == null) continue;
                for (String boneName : animatedBones.keySet()) {
                    refs++;
                    if (!modelBones.contains(boneName)) {
                        localErrors++;
                        errors.add("ANIMATION BONE ERROR: " + animationEntry.getKey() + " references missing bone=" + boneName);
                    }
                }
            }
            if (localErrors == 0) passed.add("ANIMATION BONE REFERENCES OK: refs=" + refs + " armatureBones=" + modelBones.size());
        } catch (Exception ex) {
            errors.add("ANIMATION BONE VALIDATION ERROR: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    /**
     * R9 animation invariant: the authored 83-bone base rig is partitioned into seven disjoint
     * persistent controllers: idle body (25), five passive heads (10 each) and passive tail (8).
     * No two persistent controllers may write the same bone. This lets triggerable attacks blend
     * back to a live idle/passive animation instead of GeckoLib's raw bind pose. The merged R8
     * base clip remains generated as a reference/validator but is no longer the runtime controller.
     */
    private static void validateAnimationPartitions(List<String> errors, List<String> passed) {
        String path = "assets/bossmystrix/animations/entity/hydra.animation.json";
        try (InputStream stream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) return;
            JsonObject animations = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("animations");

            JsonObject idle = animations.getAsJsonObject("animation.hydra.idle");
            JsonObject passive = animations.getAsJsonObject("animation.hydra.passive");
            JsonObject base = animations.getAsJsonObject("animation.hydra.layer.base_idle_passive");
            if (idle == null || passive == null || base == null) {
                errors.add("ANIMATION BASE ERROR: idle/passive/base_idle_passive missing.");
                return;
            }

            JsonObject idleBones = idle.getAsJsonObject("bones");
            JsonObject passiveBones = passive.getAsJsonObject("bones");
            JsonObject baseBones = base.getAsJsonObject("bones");
            int localErrors = 0;

            if (idleBones == null || idleBones.size() != 25) {
                errors.add("ANIMATION BASE ERROR: idle expected 25 bones, got " + (idleBones == null ? 0 : idleBones.size()));
                localErrors++;
            }
            if (passiveBones == null || passiveBones.size() != 58) {
                errors.add("ANIMATION BASE ERROR: passive expected 58 bones, got " + (passiveBones == null ? 0 : passiveBones.size()));
                localErrors++;
            }
            if (baseBones == null || baseBones.size() != 83) {
                errors.add("ANIMATION BASE ERROR: base_idle_passive expected 83 bones, got " + (baseBones == null ? 0 : baseBones.size()));
                localErrors++;
            }

            // R8 free-format conversion bakes passive t=0 into the model's initial rotations.
            // The residual passive animation must therefore start at [0,0,0] on all 58 bones.
            // If this check fails, GeckoLib can double-apply the neck pose or reset to the wrong rest pose.
            if (passiveBones != null) {
                int zeroRestRotations = 0;
                for (Map.Entry<String, JsonElement> entry : passiveBones.entrySet()) {
                    JsonObject bone = entry.getValue().getAsJsonObject();
                    JsonElement rotationElement = bone.get("rotation");
                    if (rotationElement == null || !rotationElement.isJsonObject()) {
                        errors.add("R9 REST POSE ERROR: passive bone missing rotation timeline=" + entry.getKey());
                        localErrors++;
                        continue;
                    }
                    JsonObject rotation = rotationElement.getAsJsonObject();
                    JsonElement frame = rotation.has("0") ? rotation.get("0") : rotation.get("0.0");
                    if (frame == null) {
                        errors.add("R9 REST POSE ERROR: passive bone missing t=0 frame=" + entry.getKey());
                        localErrors++;
                        continue;
                    }
                    JsonArray vector = null;
                    if (frame.isJsonArray()) vector = frame.getAsJsonArray();
                    else if (frame.isJsonObject()) {
                        JsonObject frameObject = frame.getAsJsonObject();
                        if (frameObject.has("post")) vector = frameObject.getAsJsonArray("post");
                        else if (frameObject.has("pre")) vector = frameObject.getAsJsonArray("pre");
                    }
                    if (vector == null || vector.size() != 3) {
                        errors.add("R9 REST POSE ERROR: unreadable passive t=0 vector bone=" + entry.getKey());
                        localErrors++;
                        continue;
                    }
                    boolean zero = true;
                    for (JsonElement value : vector) {
                        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || Math.abs(value.getAsDouble()) > 1.0e-5) {
                            zero = false;
                            break;
                        }
                    }
                    if (zero) zeroRestRotations++;
                    else {
                        errors.add("R9 REST POSE ERROR: passive t=0 must be residual zero bone=" + entry.getKey() + " value=" + vector);
                        localErrors++;
                    }
                }
                if (zeroRestRotations == 58)
                    passed.add("R9 REST POSE OK: passive t=0 is baked into geometry; 58/58 residual rotations start at zero.");
            }

            if (idleBones != null && passiveBones != null) {
                for (String bone : idleBones.keySet()) if (passiveBones.has(bone)) {
                    errors.add("ANIMATION BASE ERROR: idle/passive overlap on bone=" + bone);
                    localErrors++;
                }
            }

            if (baseBones != null) {
                if (idleBones != null) for (Map.Entry<String, JsonElement> entry : idleBones.entrySet()) {
                    if (!baseBones.has(entry.getKey()) || !baseBones.get(entry.getKey()).equals(entry.getValue())) {
                        errors.add("ANIMATION BASE ERROR: base does not preserve idle bone=" + entry.getKey());
                        localErrors++;
                    }
                }
                if (passiveBones != null) for (Map.Entry<String, JsonElement> entry : passiveBones.entrySet()) {
                    if (!baseBones.has(entry.getKey()) || !baseBones.get(entry.getKey()).equals(entry.getValue())) {
                        errors.add("ANIMATION BASE ERROR: base does not preserve passive bone=" + entry.getKey());
                        localErrors++;
                    }
                }
            }

            if (!base.has("loop") || !base.get("loop").getAsBoolean()) {
                errors.add("ANIMATION BASE ERROR: base_idle_passive must loop.");
                localErrors++;
            }
            if (!base.has("animation_length") || Math.abs(base.get("animation_length").getAsDouble() - 4.0) > 1e-6) {
                errors.add("ANIMATION BASE ERROR: base_idle_passive must remain 4 seconds.");
                localErrors++;
            }

            // R9 persistent-partition contract. These seven fallback animations are the actual
            // runtime ownership boundaries and must be disjoint.
            Set<String> partitionUnion = new HashSet<>();
            Set<String> duplicates = new HashSet<>();
            if (idleBones != null) {
                for (String bone : idleBones.keySet()) if (!partitionUnion.add(bone)) duplicates.add(bone);
            }
            for (int head = 1; head <= 5; head++) {
                JsonObject layer = animations.getAsJsonObject("animation.hydra.layer.passive_head_" + head);
                JsonObject bones = layer == null ? null : layer.getAsJsonObject("bones");
                if (bones == null || bones.size() != 10) {
                    errors.add("R9 PARTITION ERROR: passive_head_" + head + " expected 10 bones, got " + (bones == null ? 0 : bones.size()));
                    localErrors++;
                    continue;
                }
                for (String bone : bones.keySet()) if (!partitionUnion.add(bone)) duplicates.add(bone);
            }
            JsonObject tailLayer = animations.getAsJsonObject("animation.hydra.layer.passive_tail");
            JsonObject tailBones = tailLayer == null ? null : tailLayer.getAsJsonObject("bones");
            if (tailBones == null || tailBones.size() != 8) {
                errors.add("R9 PARTITION ERROR: passive_tail expected 8 bones, got " + (tailBones == null ? 0 : tailBones.size()));
                localErrors++;
            } else {
                for (String bone : tailBones.keySet()) if (!partitionUnion.add(bone)) duplicates.add(bone);
            }
            if (!duplicates.isEmpty()) {
                errors.add("R9 PARTITION ERROR: persistent controllers overlap bones=" + duplicates);
                localErrors++;
            }
            if (partitionUnion.size() != 83) {
                errors.add("R9 PARTITION ERROR: body+head1..5+tail expected 83 unique bones, got " + partitionUnion.size());
                localErrors++;
            }

            if (localErrors == 0)
                passed.add("R9 PARTITIONS OK: body25 + head1..5(10 each) + tail8 = 83 unique persistent bones; fallback never stops.");
        } catch (Exception ex) {
            errors.add("ANIMATION BASE VALIDATION ERROR: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private static void validateSoundDefinitions(List<String> errors, List<String> warnings, List<String> passed) {
        String path = "assets/bossmystrix/sounds.json";
        String[] requiredEvents = {
            "hydra.bite", "hydra.death", "hydra.death_poof", "hydra.dismember_head",
            "hydra.flamethrower_40tick", "hydra.flamethrower_loop", "hydra.growl",
            "hydra.grunt", "hydra.hit", "hydra.land", "hydra.leap", "hydra.spotted_roar",
            "hydra.ground_crack", "hydra.player_slash_warning", "hydra.summon_chant"
        };
        try (InputStream stream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) return;
            JsonObject rootObject = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String key : requiredEvents) {
                if (!rootObject.has(key)) {
                    errors.add("MISSING SOUND EVENT DEFINITION: bossmystrix:" + key);
                    continue;
                }
                JsonObject def = rootObject.getAsJsonObject(key);
                JsonArray sounds = def.getAsJsonArray("sounds");
                if (sounds == null || sounds.isEmpty()) {
                    errors.add("EMPTY SOUND EVENT: bossmystrix:" + key);
                    continue;
                }
                int valid = 0;
                for (JsonElement element : sounds) {
                    String id;
                    if (element.isJsonPrimitive()) id = element.getAsString();
                    else if (element.isJsonObject() && element.getAsJsonObject().has("name")) id = element.getAsJsonObject().get("name").getAsString();
                    else {
                        warnings.add("SOUND DEFINITION WARNING: bossmystrix:" + key + " contains unsupported entry=" + element);
                        continue;
                    }
                    String namespace = "minecraft";
                    String soundPath = id;
                    int colon = id.indexOf(':');
                    if (colon >= 0) {
                        namespace = id.substring(0, colon);
                        soundPath = id.substring(colon + 1);
                    }
                    String resource = "assets/" + namespace + "/sounds/" + soundPath + ".ogg";
                    if (resourceExists(resource)) valid++;
                    else errors.add("MISSING SOUND FILE for bossmystrix:" + key + ": " + resource);
                }
                if (valid > 0) passed.add("SOUND EVENT OK: bossmystrix:" + key + " variants=" + valid);
            }
        } catch (Exception ex) {
            errors.add("SOUND DEFINITION VALIDATION ERROR: " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private static void validateModelBones(List<String> errors, List<String> passed) {
        String path = "assets/bossmystrix/geo/entity/hydra_heads_0.geo.json";
        try (InputStream stream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) return;
            String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            String[] bones = {
                "jaw_head_1", "jaw_head_2", "jaw_head_3", "jaw_head_4", "jaw_head_5",
                "head_1_target", "head_4_target", "right_front_finger_2", "left_front_finger_2",
                "tail_1", "tail_2", "tail_3", "tail_4", "tail_5", "tail_6", "tail_7", "tail_8"
            };
            for (String bone : bones) {
                if (json.contains("\"name\":\"" + bone + "\"") || json.contains("\"name\": \"" + bone + "\""))
                    passed.add("BONE OK: " + bone);
                else errors.add("MISSING MODEL BONE: " + bone);
            }
        } catch (IOException ex) {
            errors.add("Could not inspect Hydra geometry bones: " + ex.getMessage());
        }
    }

    private static void validateAnimationNames(List<String> errors, List<String> passed) {
        String path = "assets/bossmystrix/animations/entity/hydra.animation.json";
        try (InputStream stream = HydraDiagnostics.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) return;
            String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            for (String animation : requiredAnimations()) {
                if (json.contains('"' + animation + '"')) passed.add("ANIMATION OK: " + animation);
                else errors.add("MISSING ANIMATION: " + animation);
            }
        } catch (IOException ex) {
            errors.add("Could not read hydra.animation.json: " + ex.getMessage());
        }
    }

    private static String[] requiredAnimations() {
        return new String[] {
            "animation.hydra.passive", "animation.hydra.spot_player", "animation.hydra.idle",
            "animation.hydra.layer.base_idle_passive",
            "animation.hydra.turn_right", "animation.hydra.turn_left", "animation.hydra.stomp_right",
            "animation.hydra.stomp_left", "animation.hydra.tail_swipe_left", "animation.hydra.tail_swipe_right",
            "animation.hydra.leap_turn_right", "animation.hydra.leap_turn_left", "animation.hydra.head_1_bite",
            "animation.hydra.head_1_flamethrower", "animation.hydra.head_2_bite", "animation.hydra.head_3_bite",
            "animation.hydra.head_4_bite", "animation.hydra.head_4_flamethrower", "animation.hydra.head_5_bite",
            "animation.hydra.head_break", "animation.hydra.death", "animation.hydra.death_idle",
            "animation.hydra.layer.passive_head_1", "animation.hydra.layer.passive_head_2",
            "animation.hydra.layer.passive_head_3", "animation.hydra.layer.passive_head_4",
            "animation.hydra.layer.passive_head_5", "animation.hydra.layer.passive_tail",
            "animation.hydra.layer.spot_head_1", "animation.hydra.layer.spot_head_2",
            "animation.hydra.layer.spot_head_3", "animation.hydra.layer.spot_head_4",
            "animation.hydra.layer.spot_head_5", "animation.hydra.layer.spot_tail",
            "animation.hydra.layer.tail_swipe_left_body", "animation.hydra.layer.tail_swipe_left_tail",
            "animation.hydra.layer.tail_swipe_right_tail",
            "animation.hydra.layer.leap_turn_left_body", "animation.hydra.layer.leap_turn_right_body",
            "animation.hydra.layer.leap_turn_left_tail", "animation.hydra.layer.leap_turn_right_tail",
            "animation.hydra.layer.death_body", "animation.hydra.layer.death_tail"
        };
    }

    private static String[] requiredResources() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < 8; i++) out.add("assets/bossmystrix/geo/entity/hydra_heads_" + i + ".geo.json");
        Collections.addAll(out,
            "assets/bossmystrix/geo/entity/hydra.geo.json",
            "assets/bossmystrix/geo/entity/hydra_parts.geo.json",
            "assets/bossmystrix/geo/entity/hydra_head.geo.json",
            "assets/bossmystrix/geo/entity/hydra_ground_break.geo.json",
            "assets/bossmystrix/animations/entity/hydra.animation.json",
            "assets/bossmystrix/animations/entity/hydra_head.animation.json",
            "assets/bossmystrix/animations/entity/hydra_ground_break.animation.json",
            "assets/bossmystrix/geo/entity/hydra_player_slash_fx.geo.json",
            "assets/bossmystrix/animations/entity/hydra_player_slash_fx.animation.json",
            "assets/bossmystrix/textures/entity/hydra_player_slash_fx.png",
            "assets/bossmystrix/geo/entity/hydra_summon_minion.geo.json",
            "assets/bossmystrix/animations/entity/hydra_summon_minion.animation.json",
            "assets/bossmystrix/textures/entity/hydra_summon_minion.png",
            "assets/bossmystrix/textures/entity/hydra_summon_minion_glowmask.png",
            "assets/bossmystrix/geo/entity/hydra_summon_hole.geo.json",
            "assets/bossmystrix/animations/entity/hydra_summon_hole.animation.json",
            "assets/bossmystrix/textures/entity/hydra_summon_hole.png",
            "assets/bossmystrix/textures/entity/hydra_summon_hole_glowmask.png",
            "assets/bossmystrix/textures/entity/hydra.png",
            "assets/bossmystrix/textures/entity/hydra_glowmask.png",
            "assets/bossmystrix/textures/entity/hydra_head.png",
            "assets/bossmystrix/textures/entity/hydra_ground_break.png",
            "assets/bossmystrix/font/flamethrower.json",
            "assets/bossmystrix/shaders/post/hydra_roar.json",
            "assets/bossmystrix/shaders/post/hydra_impact.json",
            "assets/bossmystrix/shaders/post/hydra_corruption.json",
            "assets/minecraft/shaders/program/bossmystrix_hydra_screen_fx.json",
            "assets/minecraft/shaders/program/bossmystrix_hydra_screen_fx.vsh",
            "assets/minecraft/shaders/program/bossmystrix_hydra_screen_fx.fsh",
            "assets/bossmystrix/sounds.json");
        String[] sounds = {"bite_1","bite_2","death","death_poof","dismember_head","flamethrower_40tick",
            "flamethrower_loop","flamethrower_loop_2","ground_crack_1","ground_crack_2","ground_crack_3",
            "growl_1","growl_2","growl_3","grunt_1","grunt_2","grunt_3","grunt_4","grunt_5","grunt_6",
            "hit_1","hit_2","hit_3","hit_4","land","leap","spotted_roar","magic_ground2","tower_skeleton_summoning_chant"};
        for (String sound : sounds) out.add("assets/bossmystrix/sounds/" + sound + ".ogg");
        for (int i = 1; i <= 10; i++) out.add("assets/bossmystrix/textures/flamethrower/flamet_" + String.format("%02d", i) + ".png");
        return out.toArray(String[]::new);
    }

    private static boolean resourceExists(String resource) {
        return HydraDiagnostics.class.getClassLoader().getResource(resource) != null;
    }

    private static String environmentSummary() {
        Map<String, String> mods = new LinkedHashMap<>();
        for (String id : new String[] {"bossmystrix", "fabricloader", "fabric-api", "fabric-language-kotlin", "geckolib"}) {
            mods.put(id, modVersion(id));
        }
        return "Environment\n----------------------------------------\n"
            + "Java: " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")\n"
            + "OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch") + "\n"
            + "Game dir: " + FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize() + "\n"
            + "Mods: " + mods + "\n";
    }

    private static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
            .map(ModContainer::getMetadata)
            .map(meta -> meta.getVersion().getFriendlyString())
            .orElse("not-loaded");
    }


    /** Diagnostics must never throw while handling an existing gameplay failure. */
    private static String safeHydraSnapshot(HydraEntity hydra) {
        try {
            return hydra.debugSnapshot();
        } catch (Throwable snapshotFailure) {
            LOGGER.error("Failed to create Hydra snapshot while handling another diagnostic event", snapshotFailure);
            return "<snapshot failed: " + snapshotFailure.getClass().getName() + ": "
                + String.valueOf(snapshotFailure.getMessage()) + ">\n"
                + "Fallback entity id=" + safeEntityId(hydra) + " uuid=" + safeEntityUuid(hydra);
        }
    }

    private static String safeEntityId(HydraEntity hydra) {
        try { return Integer.toString(hydra.getId()); }
        catch (Throwable ignored) { return "unknown"; }
    }

    private static String safeEntityUuid(HydraEntity hydra) {
        try { return String.valueOf(hydra.getUUID()); }
        catch (Throwable ignored) { return "unknown"; }
    }

    private static void appendSection(StringBuilder out, String title, List<String> lines) {
        out.append(title).append("\n----------------------------------------\n");
        if (lines.isEmpty()) out.append("(none)\n");
        else for (String line : lines) out.append("- ").append(line).append('\n');
        out.append('\n');
    }

    private static void broadcast(Component message, boolean forceOps) {
        MinecraftServer active = server;
        if (active == null) return;
        for (ServerPlayer player : active.getPlayerList().getPlayers()) {
            if (forceOps || player.hasPermissions(2) || WATCHERS.contains(player.getUUID())) {
                if (forceOps && !player.hasPermissions(2) && !WATCHERS.contains(player.getUUID())) continue;
                player.sendSystemMessage(message);
            }
        }
    }

    private static void broadcastWatchers(Component message) {
        MinecraftServer active = server;
        if (active == null || WATCHERS.isEmpty()) return;
        for (ServerPlayer player : active.getPlayerList().getPlayers()) {
            if (WATCHERS.contains(player.getUUID())) player.sendSystemMessage(message);
        }
    }

    private static void write(String level, String category, String message) {
        if (!initialized || (!enabled && !"ERROR".equals(level))) return;
        String line = LINE_TIME.format(LocalDateTime.now()) + " [" + level + "] [" + category + "] " + message + System.lineSeparator();
        if (latestLog != null) safeWrite(latestLog, line, true);
        if (sessionLog != null) safeWrite(sessionLog, line, true);
    }

    private static void safeWrite(Path file, String content, boolean append) {
        try {
            synchronized (IO_LOCK) {
                if (file.getParent() != null) Files.createDirectories(file.getParent());
                if (append) Files.writeString(file, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                else Files.writeString(file, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
        } catch (IOException ex) {
            LOGGER.error("Failed writing Hydra diagnostics file {}", file, ex);
        }
    }

    private static void writeReadme() throws IOException {
        Path readme = root.resolve("README.txt");
        String text = """
            BossMystrix Hydra diagnostics
            =============================

            latest.log
              Current server/client session diagnostic stream.

            sessions/
              One complete log per Minecraft launch.

            errors/
              Full exception reports. Each file name is the error id shown in chat.
              Reports include Java/mod versions, stack trace and Hydra runtime state.

            reports/
              Manual/automatic health checks. Use /bossmystrix debug report.

            snapshots/
              Detailed state dumps generated with /bossmystrix debug dump.

            settings.properties
              Persistent debug settings. Restart Minecraft/server after editing.

            Useful commands (permission level 2):
              /bossmystrix debug help
              /bossmystrix debug folder
              /bossmystrix debug status
              /bossmystrix debug report
              /bossmystrix debug dump
              /bossmystrix debug hitboxes
              /bossmystrix debug errors
              /bossmystrix debug watch on
              /bossmystrix debug watch off
              /bossmystrix debug verbose on
              /bossmystrix debug verbose off
              /bossmystrix debug recover
              /bossmystrix hydra spawn
            """;
        Files.writeString(readme, text, StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    private static void loadOrCreateSettings() throws IOException {
        Properties props = new Properties();
        if (Files.exists(settingsFile)) {
            try (var reader = Files.newBufferedReader(settingsFile, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
        } else {
            props.setProperty("enabled", "true");
            props.setProperty("quiet.mode", "true");
            props.setProperty("chat.errors", "false");
            props.setProperty("chat.warnings", "false");
            props.setProperty("verbose.events", "false");
            props.setProperty("performance.warn_ms", "8.0");
            try (var writer = Files.newBufferedWriter(settingsFile, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                props.store(writer, "BossMystrix Hydra diagnostics");
            }
        }
        enabled = Boolean.parseBoolean(props.getProperty("enabled", "true"));
        // Existing installations created before R91 do not have quiet.mode; defaulting it to true
        // migrates them to safe logging automatically without deleting the old settings file.
        quietMode = Boolean.parseBoolean(props.getProperty("quiet.mode", "true"));
        chatErrors = Boolean.parseBoolean(props.getProperty("chat.errors", "false"));
        chatWarnings = Boolean.parseBoolean(props.getProperty("chat.warnings", "false"));
        verboseEvents = Boolean.parseBoolean(props.getProperty("verbose.events", "false"));
        if (quietMode) {
            chatErrors = false;
            chatWarnings = false;
            verboseEvents = false;
        }
        try {
            performanceWarnMs = Math.max(0.1, Double.parseDouble(props.getProperty("performance.warn_ms", "8.0")));
        } catch (NumberFormatException ignored) {
            performanceWarnMs = 8.0;
        }
    }

    public static String displayPath(Path path) {
        if (path == null) return "(none)";
        try {
            Path game = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
            Path absolute = path.toAbsolutePath().normalize();
            if (absolute.startsWith(game)) return game.relativize(absolute).toString();
        } catch (RuntimeException ignored) {}
        return path.toString();
    }

    public record HealthReport(boolean ok, int errors, int warnings, int passed, Path file) {}
    public record ErrorSummary(String id, String category, String message, Path file) {}

    private HydraDiagnostics() {}
}
