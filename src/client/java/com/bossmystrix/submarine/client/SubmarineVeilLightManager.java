package com.bossmystrix.submarine.client;

import com.bossmystrix.submarine.SubmarineColor;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Low-cost Veil lighting rig for every tracked submarine.
 *
 * <p>The previous wide AreaLight rig has intentionally been removed. The submarine now uses a
 * compact orbital PointLight plus localized physical sources so the water is not globally washed
 * out. Every tracking client derives the same lights from the synchronized entity; no per-tick
 * S2C lighting packets are required.</p>
 *
 * <p>Rig:</p>
 * <ul>
 *   <li>One cool-white/cyan orbital navigation light moving around the hull.</li>
 *   <li>Two localized forward lamps mounted on the bow.</li>
 *   <li>Two engine accents plus a soft under-hull glow for richer water presence.</li>
 *   <li>One very soft cabin fill and one small red console light at close range.</li>
 * </ul>
 *
 * <p>Performance / stability:</p>
 * <ul>
 *   <li>10 Hz local light updates; no per-frame allocations.</li>
 *   <li>Nearest-first hard budgets and distance LOD.</li>
 *   <li>No global entity scans: entity load/unload events own the rig map.</li>
 *   <li>No raymarched in-scattering and occlusion only for the nearest rigs.</li>
 *   <li>No logs from tick/render hot paths.</li>
 *   <li>No camera/perspective checks, so F5 never disables or recreates lights.</li>
 * </ul>
 */
public final class SubmarineVeilLightManager {
    private static final double FULL_DETAIL_DISTANCE_SQ = 24.0 * 24.0;
    private static final double FRONT_LIGHT_DISTANCE_SQ = 48.0 * 48.0;
    private static final double ORBIT_DISTANCE_SQ = 64.0 * 64.0;
    private static final double OCCLUSION_DISTANCE_SQ = 34.0 * 34.0;

    private static final int UPDATE_INTERVAL_TICKS = 2; // 10 Hz.
    private static final int MAX_ORBIT_RIGS = 10;
    private static final int MAX_FRONT_RIGS = 6;
    private static final int MAX_FULL_DETAIL_RIGS = 4;
    private static final int MAX_OCCLUDED_RIGS = 3;

    // Local model-space offsets: (right, up, forward).
    private static final Vec3 FRONT_LEFT_OFFSET = new Vec3(-0.42, 1.02, 2.34);
    private static final Vec3 FRONT_RIGHT_OFFSET = new Vec3(0.42, 1.02, 2.34);
    private static final Vec3 ENGINE_LEFT_OFFSET = new Vec3(-0.42, 0.88, -2.16);
    private static final Vec3 ENGINE_RIGHT_OFFSET = new Vec3(0.42, 0.88, -2.16);
    private static final Vec3 BELLY_OFFSET = new Vec3(0.0, 0.56, 0.05);
    private static final Vec3 CABIN_FILL_OFFSET = new Vec3(0.0, 1.04, -0.06);
    private static final Vec3 CONSOLE_OFFSET = new Vec3(-0.22, 1.00, -0.40);

    // Orbital navigation light. The ellipse stays close to the hull and does not flood the ocean.
    private static final double ORBIT_RIGHT_RADIUS = 1.62;
    private static final double ORBIT_FORWARD_RADIUS = 0.88;
    private static final double ORBIT_BASE_HEIGHT = 1.18;
    private static final double ORBIT_VERTICAL_BOB = 0.08;
    private static final double ORBIT_ANGULAR_SPEED = 0.040; // radians per game tick.

    private static final Map<Integer, Rig> RIGS = new HashMap<>();
    private static final List<Rig> CANDIDATES = new ArrayList<>();
    private static ClientLevel lastLevel;
    private static int updateTicker;

    public static void onEntityLoad(SubmarineEntity submarine) {
        if (submarine == null) return;
        Rig previous = RIGS.put(submarine.getId(), new Rig(submarine));
        if (previous != null) previous.free();
    }

    public static void onEntityUnload(SubmarineEntity submarine) {
        if (submarine == null) return;
        Rig rig = RIGS.remove(submarine.getId());
        if (rig != null) rig.free();
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            if (lastLevel != null || !RIGS.isEmpty()) clear();
            lastLevel = null;
            return;
        }

        if (lastLevel == null) {
            lastLevel = minecraft.level;
        } else if (lastLevel != minecraft.level) {
            clear();
            lastLevel = minecraft.level;
            return;
        }

        if (++updateTicker < UPDATE_INTERVAL_TICKS) return;
        updateTicker = 0;

        CANDIDATES.clear();
        RIGS.values().removeIf(rig -> {
            SubmarineEntity submarine = rig.submarine;
            if (submarine.isRemoved() || submarine.level() != minecraft.level) {
                rig.free();
                return true;
            }

            rig.distanceSq = minecraft.player.distanceToSqr(submarine);
            if (rig.distanceSq > ORBIT_DISTANCE_SQ) {
                rig.freeLightsOnly();
                return false;
            }

            CANDIDATES.add(rig);
            return false;
        });

        CANDIDATES.sort(Comparator.comparingDouble(rig -> rig.distanceSq));

        int orbitCount = 0;
        int frontCount = 0;
        int fullDetailCount = 0;
        int occludedCount = 0;

        for (Rig rig : CANDIDATES) {
            if (orbitCount >= MAX_ORBIT_RIGS) {
                rig.freeLightsOnly();
                continue;
            }

            boolean shouldOcclude = occludedCount < MAX_OCCLUDED_RIGS
                && rig.distanceSq <= OCCLUSION_DISTANCE_SQ;

            rig.ensureOrbit();
            rig.updateOrbit(shouldOcclude);
            orbitCount++;

            if (rig.distanceSq <= FRONT_LIGHT_DISTANCE_SQ && frontCount < MAX_FRONT_RIGS) {
                rig.ensureFrontLights();
                rig.updateFrontLights(shouldOcclude);
                frontCount++;
            } else {
                rig.freeFrontLights();
            }

            if (rig.distanceSq <= FULL_DETAIL_DISTANCE_SQ
                && fullDetailCount < MAX_FULL_DETAIL_RIGS) {
                rig.ensureInteriorAccents();
                rig.updateInteriorAccents();
                fullDetailCount++;
            } else {
                rig.freeInteriorAccents();
            }

            if (shouldOcclude) occludedCount++;
        }
    }

    public static void clear() {
        for (Rig rig : RIGS.values()) rig.free();
        RIGS.clear();
        CANDIDATES.clear();
        updateTicker = 0;
    }

    private static final class Rig {
        final SubmarineEntity submarine;

        LightRenderHandle<PointLightData> orbit;
        LightRenderHandle<PointLightData> frontLeft;
        LightRenderHandle<PointLightData> frontRight;
        LightRenderHandle<PointLightData> engineLeft;
        LightRenderHandle<PointLightData> engineRight;
        LightRenderHandle<PointLightData> belly;
        LightRenderHandle<PointLightData> fill;
        LightRenderHandle<PointLightData> console;

        boolean orbitOcclusion;
        boolean frontOcclusion;
        double distanceSq;

        Rig(SubmarineEntity submarine) {
            this.submarine = submarine;
        }

        void ensureOrbit() {
            if (orbit != null && orbit.isValid()) return;
            orbit = createPoint(false);
            orbitOcclusion = false;
        }

        void ensureFrontLights() {
            boolean recreated = false;
            if (frontLeft == null || !frontLeft.isValid()) {
                frontLeft = createPoint(false);
                recreated = true;
            }
            if (frontRight == null || !frontRight.isValid()) {
                frontRight = createPoint(false);
                recreated = true;
            }
            if (recreated) frontOcclusion = false;
        }

        void ensureInteriorAccents() {
            if (engineLeft == null || !engineLeft.isValid()) engineLeft = createPoint(false);
            if (engineRight == null || !engineRight.isValid()) engineRight = createPoint(false);
            if (belly == null || !belly.isValid()) belly = createPoint(false);
            if (fill == null || !fill.isValid()) fill = createPoint(false);
            if (console == null || !console.isValid()) console = createPoint(false);
        }

        private LightRenderHandle<PointLightData> createPoint(boolean occluded) {
            try {
                PointLightData data = new PointLightData()
                    .setOcclusionEnabled(occluded);
                return VeilRenderSystem.renderer().getLightRenderer().addLight(data);
            } catch (RuntimeException ignored) {
                return null;
            }
        }

        void updateOrbit(boolean shouldOcclude) {
            if (orbit == null || !orbit.isValid()) return;

            // Stable per-entity phase offset prevents several submarines from orbiting in lockstep.
            double phaseOffset = submarine.getId() * 0.731;
            double t = submarine.level().getGameTime() * ORBIT_ANGULAR_SPEED + phaseOffset;
            double right = Math.cos(t) * ORBIT_RIGHT_RADIUS;
            double forward = Math.sin(t) * ORBIT_FORWARD_RADIUS;
            double up = ORBIT_BASE_HEIGHT + Math.sin(t * 2.0) * ORBIT_VERTICAL_BOB;
            Vec3 p = localOffset(submarine, right, up, forward);

            Rgb tint = orbitalTint(submarine.getSubmarineColor());
            boolean energized = submarine.isVehicle() || submarine.isMovingFromControls();
            float pulse = energized ? pulse(submarine, 0.22f, 0.10f) : pulse(submarine, 0.16f, 0.04f);
            boolean farLod = distanceSq > FRONT_LIGHT_DISTANCE_SQ;
            PointLightData data = orbit.getLightData();
            data.setPosition(p.x, p.y, p.z)
                .setColor(tint.r(), tint.g(), tint.b())
                .setBrightness(farLod ? (0.48f + pulse * 0.6f) : (0.66f + pulse))
                .setRadius(farLod ? (4.1f + pulse * 0.7f) : (5.4f + pulse * 1.15f));

            if (shouldOcclude != orbitOcclusion) {
                orbitOcclusion = shouldOcclude;
                data.setOcclusionEnabled(shouldOcclude);
            }
        }

        void updateFrontLights(boolean shouldOcclude) {
            Vec3 left = localOffset(submarine, FRONT_LEFT_OFFSET.x, FRONT_LEFT_OFFSET.y, FRONT_LEFT_OFFSET.z);
            Vec3 right = localOffset(submarine, FRONT_RIGHT_OFFSET.x, FRONT_RIGHT_OFFSET.y, FRONT_RIGHT_OFFSET.z);

            updateFrontLight(frontLeft, left, shouldOcclude);
            updateFrontLight(frontRight, right, shouldOcclude);
            frontOcclusion = shouldOcclude;
        }

        private void updateFrontLight(
            LightRenderHandle<PointLightData> handle,
            Vec3 position,
            boolean shouldOcclude
        ) {
            if (handle == null || !handle.isValid()) return;
            boolean energized = submarine.isVehicle() || submarine.isMovingFromControls();
            float pulse = pulse(submarine, energized ? 0.24f : 0.18f, energized ? 0.12f : 0.05f);
            PointLightData data = handle.getLightData();
            data.setPosition(position.x, position.y, position.z)
                .setColor(0.84f, 0.93f, 1.00f)
                .setBrightness(energized ? 0.90f + pulse : 0.72f + pulse * 0.45f)
                .setRadius(energized ? 7.2f + pulse * 1.6f : 6.4f + pulse * 0.9f);
            if (frontOcclusion != shouldOcclude) data.setOcclusionEnabled(shouldOcclude);
        }

        void updateInteriorAccents() {
            boolean energized = submarine.isVehicle() || submarine.isMovingFromControls();
            float enginePulse = pulse(submarine, energized ? 0.32f : 0.18f, energized ? 0.18f : 0.06f);

            Rgb engineTint = engineTint(submarine.getSubmarineColor());
            if (engineLeft != null && engineLeft.isValid()) {
                Vec3 p = localOffset(submarine, ENGINE_LEFT_OFFSET.x, ENGINE_LEFT_OFFSET.y, ENGINE_LEFT_OFFSET.z);
                engineLeft.getLightData()
                    .setPosition(p.x, p.y, p.z)
                    .setColor(engineTint.r(), engineTint.g(), engineTint.b())
                    .setBrightness(energized ? 0.56f + enginePulse : 0.36f + enginePulse * 0.55f)
                    .setRadius(energized ? 3.8f + enginePulse * 1.4f : 2.8f + enginePulse * 0.85f);
            }

            if (engineRight != null && engineRight.isValid()) {
                Vec3 p = localOffset(submarine, ENGINE_RIGHT_OFFSET.x, ENGINE_RIGHT_OFFSET.y, ENGINE_RIGHT_OFFSET.z);
                engineRight.getLightData()
                    .setPosition(p.x, p.y, p.z)
                    .setColor(engineTint.r(), engineTint.g(), engineTint.b())
                    .setBrightness(energized ? 0.56f + enginePulse : 0.36f + enginePulse * 0.55f)
                    .setRadius(energized ? 3.8f + enginePulse * 1.4f : 2.8f + enginePulse * 0.85f);
            }

            if (belly != null && belly.isValid()) {
                Vec3 p = localOffset(submarine, BELLY_OFFSET.x, BELLY_OFFSET.y, BELLY_OFFSET.z);
                Rgb bellyTint = bellyTint(submarine.getSubmarineColor());
                belly.getLightData()
                    .setPosition(p.x, p.y, p.z)
                    .setColor(bellyTint.r(), bellyTint.g(), bellyTint.b())
                    .setBrightness(energized ? 0.18f + enginePulse * 0.45f : 0.12f + enginePulse * 0.22f)
                    .setRadius(energized ? 3.8f + enginePulse * 0.85f : 3.1f + enginePulse * 0.55f);
            }

            if (fill != null && fill.isValid()) {
                Vec3 p = localOffset(submarine, CABIN_FILL_OFFSET.x, CABIN_FILL_OFFSET.y, CABIN_FILL_OFFSET.z);
                Rgb tint = cabinFillTint(submarine.getSubmarineColor());
                fill.getLightData()
                    .setPosition(p.x, p.y, p.z)
                    .setColor(tint.r(), tint.g(), tint.b())
                    .setBrightness(energized ? 0.16f : 0.12f)
                    .setRadius(energized ? 2.40f : 2.10f);
            }

            if (console != null && console.isValid()) {
                Vec3 p = localOffset(submarine, CONSOLE_OFFSET.x, CONSOLE_OFFSET.y, CONSOLE_OFFSET.z);
                console.getLightData()
                    .setPosition(p.x, p.y, p.z)
                    .setColor(0.82f, 0.07f, 0.055f)
                    .setBrightness(energized ? 0.22f : 0.17f)
                    .setRadius(energized ? 1.30f : 1.10f);
            }
        }

        void freeOrbit() {
            if (orbit != null) {
                releaseHandle(orbit);
                orbit = null;
            }
            orbitOcclusion = false;
        }

        void freeFrontLights() {
            if (frontLeft != null) {
                releaseHandle(frontLeft);
                frontLeft = null;
            }
            if (frontRight != null) {
                releaseHandle(frontRight);
                frontRight = null;
            }
            frontOcclusion = false;
        }

        void freeInteriorAccents() {
            if (engineLeft != null) {
                releaseHandle(engineLeft);
                engineLeft = null;
            }
            if (engineRight != null) {
                releaseHandle(engineRight);
                engineRight = null;
            }
            if (belly != null) {
                releaseHandle(belly);
                belly = null;
            }
            if (fill != null) {
                releaseHandle(fill);
                fill = null;
            }
            if (console != null) {
                releaseHandle(console);
                console = null;
            }
        }

        void freeLightsOnly() {
            freeOrbit();
            freeFrontLights();
            freeInteriorAccents();
        }

        void free() {
            freeLightsOnly();
        }
    }

    private static Vec3 localOffset(SubmarineEntity submarine, double right, double up, double forward) {
        double yaw = Math.toRadians(submarine.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        double x = submarine.getX() + right * cos - forward * sin;
        double z = submarine.getZ() + right * sin + forward * cos;
        return new Vec3(x, submarine.getY() + up, z);
    }

    /**
     * Recolors only nudge the navigation-light white balance. The ocean never becomes a saturated
     * red/green/purple flood just because the submarine paint variant changes.
     */
    private static Rgb orbitalTint(SubmarineColor color) {
        return switch (color) {
            case ROJO -> rgb(0.79f, 0.89f, 1.00f);
            case AZUL -> rgb(0.66f, 0.88f, 1.00f);
            case VERDE -> rgb(0.72f, 0.94f, 0.94f);
            case MORADO -> rgb(0.76f, 0.84f, 1.00f);
            case CYAN_TURQUESA -> rgb(0.62f, 0.96f, 1.00f);
            case NARANJA -> rgb(0.82f, 0.91f, 1.00f);
            case ROSA_MAGENTA -> rgb(0.78f, 0.86f, 1.00f);
            case BLANCO_PLATA -> rgb(0.83f, 0.94f, 1.00f);
            case CARMESI_OSCURO -> rgb(0.76f, 0.86f, 1.00f);
            case MULTICOLOR -> rgb(0.68f, 0.92f, 1.00f);
            case ORIGINAL -> rgb(0.70f, 0.91f, 1.00f);
        };
    }

    private static Rgb cabinFillTint(SubmarineColor color) {
        Rgb base = orbitalTint(color);
        return rgb(base.r() * 0.74f, base.g() * 0.80f, Math.min(1.0f, base.b() * 0.90f));
    }

    private static Rgb engineTint(SubmarineColor color) {
        return switch (color) {
            case ROJO -> rgb(1.00f, 0.24f, 0.24f);
            case AZUL -> rgb(0.34f, 0.68f, 1.00f);
            case VERDE -> rgb(0.38f, 0.96f, 0.58f);
            case MORADO -> rgb(0.76f, 0.38f, 1.00f);
            case CYAN_TURQUESA -> rgb(0.22f, 1.00f, 0.96f);
            case NARANJA -> rgb(1.00f, 0.62f, 0.22f);
            case ROSA_MAGENTA -> rgb(1.00f, 0.36f, 0.90f);
            case BLANCO_PLATA -> rgb(0.92f, 0.95f, 1.00f);
            case CARMESI_OSCURO -> rgb(0.92f, 0.14f, 0.38f);
            case MULTICOLOR -> rgb(0.74f, 0.82f, 1.00f);
            case ORIGINAL -> rgb(0.44f, 0.96f, 1.00f);
        };
    }

    private static Rgb bellyTint(SubmarineColor color) {
        Rgb base = engineTint(color);
        return rgb(base.r() * 0.52f, base.g() * 0.58f, Math.min(1.0f, base.b() * 0.68f));
    }

    private static float pulse(SubmarineEntity submarine, float speed, float strength) {
        return (float) ((Math.sin(submarine.level().getGameTime() * speed + submarine.getId() * 0.73) * 0.5 + 0.5) * strength);
    }

    private static Rgb rgb(float r, float g, float b) {
        return new Rgb(
            Mth.clamp(r, 0.0f, 1.0f),
            Mth.clamp(g, 0.0f, 1.0f),
            Mth.clamp(b, 0.0f, 1.0f));
    }

    private static void releaseHandle(LightRenderHandle<?> handle) {
        try {
            if (handle != null && handle.isValid()) handle.free();
        } catch (RuntimeException ignored) {
            // Renderer may be rebuilding during resource reload/world close. VFX is fail-soft.
        }
    }

    private record Rgb(float r, float g, float b) {}

    private SubmarineVeilLightManager() {}
}
