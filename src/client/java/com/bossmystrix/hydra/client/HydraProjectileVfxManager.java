package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.entity.HydraOrbProjectile;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import com.bossmystrix.hydra.registry.ModParticles;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Client-only Veil treatment for the Hydra's native corruption-orb projectiles.
 *
 * <p>The gameplay projectile is a BossMystrix HydraOrbProjectile, so no Ender Dragon renderer or
 * dragon-breath sprite can leak through. This manager adds the visible animated purple core,
 * Veil light, sparse emissive trail and close-pass corruption pulse.</p>
 *
 * <p>Performance rules:</p>
 * <ul>
 *   <li>No entity/world scans. Hydra orbs are registered by Fabric entity load/unload events.</li>
 *   <li>At most 24 candidate projectiles and 12 Veil lights per client.</li>
 *   <li>Light handles are allocated once, mutated in place, then freed once.</li>
 *   <li>Light positions update at 20 Hz for smooth fast motion; decorative particles are 3-7 tick throttled.</li>
 *   <li>VFX disappear past 96 blocks; Veil lights are not kept past 72 blocks.</li>
 *   <li>No packet-per-tick traffic and no hot-path logging.</li>
 *   <li>No camera/perspective checks, so F5 cannot disable the projectile VFX.</li>
 * </ul>
 */
public final class HydraProjectileVfxManager {
    private static final int MAX_TRACKED = 24;
    private static final int MAX_LIGHTS = 12;
    private static final int MAX_PENDING_MARKS = 48;
    private static final int OWNER_RESOLVE_GRACE_TICKS = 24;
    private static final double MAX_VFX_DISTANCE_SQ = 96.0 * 96.0;
    private static final double MAX_LIGHT_DISTANCE_SQ = 72.0 * 72.0;
    private static final double FULL_DETAIL_DISTANCE_SQ = 52.0 * 52.0;
    private static final double NEAR_SCREEN_FX_DISTANCE_SQ = 5.0 * 5.0;
    private static final double IMPACT_SCREEN_FX_DISTANCE_SQ = 13.0 * 13.0;

    private static final Map<Integer, TrackedProjectile> TRACKED = new HashMap<>();
    private static final Map<Integer, Integer> PENDING_MARKS = new HashMap<>();
    private static ClientLevel lastLevel;
    private static int activeLights;
    private static int nearFxCooldown;
    private static int impactFxCooldown;

    public static void markHydraProjectile(int projectileId) {
        TrackedProjectile tracked = TRACKED.get(projectileId);
        if (tracked != null) {
            tracked.ownerResolved = true;
            tracked.hydraOwned = true;
            PENDING_MARKS.remove(projectileId);
            return;
        }
        // Spawn/custom payload ordering can differ by one or two client ticks. Keep only a tiny
        // TTL marker rather than scanning the world or asking the server again.
        if (PENDING_MARKS.size() >= MAX_PENDING_MARKS) {
            Iterator<Integer> oldest = PENDING_MARKS.keySet().iterator();
            if (oldest.hasNext()) PENDING_MARKS.remove(oldest.next());
        }
        PENDING_MARKS.put(projectileId, 40);
    }

    public static void onEntityLoad(HydraOrbProjectile projectile) {
        if (projectile == null) return;
        if (TRACKED.size() >= MAX_TRACKED) return;
        TrackedProjectile tracked = new TrackedProjectile(projectile.getId());
        tracked.ownerResolved = true;
        tracked.hydraOwned = true;
        PENDING_MARKS.remove(projectile.getId());
        TRACKED.putIfAbsent(projectile.getId(), tracked);
    }

    public static void onEntityUnload(HydraOrbProjectile projectile, Minecraft minecraft) {
        if (projectile == null) return;
        TrackedProjectile tracked = TRACKED.remove(projectile.getId());
        if (tracked == null) return;

        // A Hydra orb normally unloads here because it impacted/discarded. Only show the
        // screen pulse when the local player is actually close, so chunk unload/untracking cannot
        // flash the whole screen from far away.
        if (tracked.hydraOwned && minecraft != null && minecraft.player != null
            && minecraft.level == projectile.level()
            && minecraft.player.distanceToSqr(projectile) <= IMPACT_SCREEN_FX_DISTANCE_SQ
            && tracked.ageTicks > 2) {
            if (impactFxCooldown <= 0) {
                HydraPostFxManager.trigger(HydraScreenFxPayload.impact(6, 0.26f));
                impactFxCooldown = 6;
            }
        }
        tracked.free();
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            if (lastLevel != null || !TRACKED.isEmpty() || !PENDING_MARKS.isEmpty()) {
                clear();
                lastLevel = null;
            }
            return;
        }
        if (lastLevel == null) {
            lastLevel = minecraft.level;
        } else if (lastLevel != minecraft.level) {
            clear();
            lastLevel = minecraft.level;
        }
        tickPendingMarks();
        if (nearFxCooldown > 0) nearFxCooldown--;
        if (impactFxCooldown > 0) impactFxCooldown--;
        if (TRACKED.isEmpty()) return;

        Iterator<TrackedProjectile> iterator = TRACKED.values().iterator();
        while (iterator.hasNext()) {
            TrackedProjectile tracked = iterator.next();
            tracked.ageTicks++;

            Entity entity = minecraft.level.getEntity(tracked.entityId);
            if (!(entity instanceof HydraOrbProjectile projectile) || projectile.isRemoved()) {
                tracked.free();
                iterator.remove();
                continue;
            }

            if (!tracked.ownerResolved) {
                Entity owner = projectile.getOwner();
                if (owner instanceof HydraEntity) {
                    tracked.ownerResolved = true;
                    tracked.hydraOwned = true;
                } else if (owner != null || tracked.ageTicks >= OWNER_RESOLVE_GRACE_TICKS) {
                    tracked.ownerResolved = true;
                    tracked.hydraOwned = false;
                }
            }
            if (!tracked.hydraOwned) {
                if (tracked.ownerResolved) {
                    tracked.free();
                    iterator.remove();
                }
                continue;
            }

            double distanceSq = minecraft.player.distanceToSqr(projectile);
            if (distanceSq > MAX_VFX_DISTANCE_SQ) {
                tracked.releaseLight();
                continue;
            }

            if (distanceSq <= MAX_LIGHT_DISTANCE_SQ) tracked.ensureLight();
            else tracked.releaseLight();

            if (tracked.light != null && tracked.light.isValid()) {
                updateLight(tracked, projectile, distanceSq);
            }

            if (!tracked.nearFxTriggered && distanceSq <= NEAR_SCREEN_FX_DISTANCE_SQ) {
                tracked.nearFxTriggered = true;
                if (nearFxCooldown <= 0) {
                    HydraPostFxManager.trigger(HydraScreenFxPayload.corruption(8, 0.34f));
                    nearFxCooldown = 10;
                }
            }

            if (distanceSq <= FULL_DETAIL_DISTANCE_SQ) {
                spawnSparseTrail(minecraft.level, tracked, projectile);
            } else if ((tracked.ageTicks % 4) == 0) {
                Vec3 pos = projectile.position();
                minecraft.level.addAlwaysVisibleParticle(
                    ModParticles.HYDRA_FIREBALL, true,
                    pos.x, pos.y, pos.z,
                    0.72, 0.0, 0.0
                );
            }
        }
    }

    public static void clear() {
        for (TrackedProjectile tracked : TRACKED.values()) tracked.free();
        TRACKED.clear();
        PENDING_MARKS.clear();
        activeLights = 0;
        nearFxCooldown = 0;
        impactFxCooldown = 0;
    }

    private static void tickPendingMarks() {
        Iterator<Map.Entry<Integer, Integer>> iterator = PENDING_MARKS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Integer> entry = iterator.next();
            int left = entry.getValue() - 1;
            if (left <= 0) iterator.remove();
            else entry.setValue(left);
        }
    }

    private static void updateLight(TrackedProjectile tracked, HydraOrbProjectile projectile, double distanceSq) {
        Vec3 pos = projectile.position();
        float time = projectile.tickCount * 0.52f + tracked.entityId * 0.17f;
        float pulse = 0.88f + 0.12f * Mth.sin(time);
        float distanceLod = distanceSq <= FULL_DETAIL_DISTANCE_SQ ? 1.0f : 0.72f;

        PointLightData data = tracked.light.getLightData();
        data.setPosition(pos.x, pos.y, pos.z)
            .setColor(0.72f, 0.10f, 1.00f)
            .setBrightness(1.72f * pulse * distanceLod)
            .setRadius(6.4f * (0.92f + 0.08f * pulse) * distanceLod);
    }

    private static void spawnSparseTrail(ClientLevel level, TrackedProjectile tracked, HydraOrbProjectile projectile) {
        Vec3 pos = projectile.position();
        Vec3 motion = projectile.getDeltaMovement();

        // No DRAGON_BREATH here. The entity renderer is intentionally NoopRenderer; this animated
        // full-bright particle is the actual visible orb core, so the vanilla dragon sprite cannot
        // appear underneath it. Two-tick cadence keeps motion dense without flooding the client.
        if ((tracked.ageTicks & 1) == 0) {
            level.addAlwaysVisibleParticle(
                ModParticles.HYDRA_FIREBALL, true,
                pos.x, pos.y, pos.z,
                0.92, 0.0, 0.0
            );
        }
        if ((tracked.ageTicks % 3) == 0) {
            Vec3 back = motion.lengthSqr() > 1.0e-6 ? motion.normalize().scale(-0.55) : Vec3.ZERO;
            level.addAlwaysVisibleParticle(
                ModParticles.HYDRA_SPARK, true,
                pos.x + back.x, pos.y + back.y, pos.z + back.z,
                0.38, 0.0, 0.0
            );
        }
        if ((tracked.ageTicks % 5) == 0) {
            Vec3 back = motion.lengthSqr() > 1.0e-6 ? motion.normalize().scale(-0.95) : Vec3.ZERO;
            level.addAlwaysVisibleParticle(
                ModParticles.HYDRA_FIREBALL, true,
                pos.x + back.x, pos.y + back.y, pos.z + back.z,
                0.48, 0.0, 0.0
            );
        }
    }

    private static final class TrackedProjectile {
        final int entityId;
        int ageTicks;
        boolean ownerResolved;
        boolean hydraOwned;
        boolean nearFxTriggered;
        LightRenderHandle<PointLightData> light;

        TrackedProjectile(int entityId) {
            this.entityId = entityId;
        }

        void ensureLight() {
            if (light != null) {
                if (light.isValid()) return;
                light = null;
                if (activeLights > 0) activeLights--;
            }
            if (activeLights >= MAX_LIGHTS) return;
            try {
                PointLightData data = new PointLightData()
                    .setColor(0.72f, 0.10f, 1.00f)
                    .setBrightness(1.45f)
                    .setRadius(6.0f)
                    .setOcclusionEnabled(false);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
                activeLights++;
            } catch (RuntimeException ignored) {
                light = null;
            }
        }

        void releaseLight() {
            if (light == null) return;
            try {
                if (light.isValid()) light.free();
            } catch (RuntimeException ignored) {
                // Renderer may be rebuilding or shutting down; fail-soft and never spam logs.
            }
            light = null;
            if (activeLights > 0) activeLights--;
        }

        void free() {
            releaseLight();
        }
    }

    private HydraProjectileVfxManager() {}
}
