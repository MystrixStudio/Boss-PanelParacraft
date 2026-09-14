package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.dragon.entity.CrystalBarrageOrbEntity;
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
 * Client supplemental VFX for the Crystal Barrage projectile swarm. R60 gives the projectile a
 * GeckoLib 3D crystal renderer; this manager remains responsible for trails and capped Veil lights.
 */
public final class CrystalBarrageVfxManager {
    private static final int MAX_TRACKED = 128;
    private static final int MAX_LIGHTS = 18;
    private static final double MAX_VFX_DISTANCE_SQ = 160.0 * 160.0;
    private static final double MAX_LIGHT_DISTANCE_SQ = 88.0 * 88.0;
    private static final double FULL_DETAIL_DISTANCE_SQ = 72.0 * 72.0;
    private static final Map<Integer, Tracked> TRACKED = new HashMap<>();
    private static ClientLevel lastLevel;
    private static int activeLights;

    public static void onEntityLoad(CrystalBarrageOrbEntity orb) {
        if (orb == null || TRACKED.size() >= MAX_TRACKED) return;
        TRACKED.putIfAbsent(orb.getId(), new Tracked(orb.getId()));
    }

    public static void onEntityUnload(CrystalBarrageOrbEntity orb, Minecraft minecraft) {
        if (orb == null) return;
        Tracked tracked = TRACKED.remove(orb.getId());
        if (tracked != null) tracked.free();
        if (minecraft == null || minecraft.player == null || minecraft.level != orb.level()) return;

        double distance = minecraft.player.distanceTo(orb);
        int variant = orb.variant();
        double max = variant == CrystalBarrageOrbEntity.OVERCHARGED ? 36.0
            : variant == CrystalBarrageOrbEntity.HEAVY ? 25.0 : 15.0;
        if (distance <= max && orb.tickCount > 2) {
            float falloff = Mth.clamp((float)(1.0 - distance / max), 0.12f, 1.0f);
            DragonCameraShakeManager.triggerLocalBarrageImpact(variant, falloff);
            DragonPostFxManager.triggerLocalBarrageImpact(variant, falloff);
        }
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            clear();
            lastLevel = null;
            return;
        }
        if (lastLevel == null) lastLevel = minecraft.level;
        else if (lastLevel != minecraft.level) {
            clear();
            lastLevel = minecraft.level;
        }

        Iterator<Tracked> iterator = TRACKED.values().iterator();
        while (iterator.hasNext()) {
            Tracked tracked = iterator.next();
            Entity entity = minecraft.level.getEntity(tracked.entityId);
            if (!(entity instanceof CrystalBarrageOrbEntity orb) || orb.isRemoved()) {
                tracked.free();
                iterator.remove();
                continue;
            }
            tracked.age++;
            double distanceSq = minecraft.player.distanceToSqr(orb);
            if (distanceSq > MAX_VFX_DISTANCE_SQ) {
                tracked.releaseLight();
                continue;
            }

            if (distanceSq <= MAX_LIGHT_DISTANCE_SQ) tracked.ensureLight(orb.variant());
            else tracked.releaseLight();
            if (tracked.light != null && tracked.light.isValid()) updateLight(tracked, orb);

            Vec3 pos = orb.position();
            Vec3 motion = orb.getDeltaMovement();
            int variant = orb.variant();
            float core = variant == CrystalBarrageOrbEntity.OVERCHARGED ? 2.35f
                : variant == CrystalBarrageOrbEntity.HEAVY ? 1.48f : 0.86f;

            // Overcharged shots are intentionally always visible. Normal shots are throttled to
            // every second tick so 80-player barrages stay dense without particle packet spam.
            int cadence = variant == CrystalBarrageOrbEntity.OVERCHARGED ? 1 : 2;
            if ((tracked.age % cadence) == 0) {
                minecraft.level.addAlwaysVisibleParticle(ModParticles.HYDRA_FIREBALL, true,
                    pos.x, pos.y, pos.z, core, 0.0, 0.0);
            }
            if (distanceSq <= FULL_DETAIL_DISTANCE_SQ && tracked.age % 3 == 0) {
                Vec3 back = motion.lengthSqr() > 1.0e-6 ? motion.normalize().scale(-0.70 - core * 0.18) : Vec3.ZERO;
                minecraft.level.addAlwaysVisibleParticle(ModParticles.HYDRA_SPARK, true,
                    pos.x + back.x, pos.y + back.y, pos.z + back.z,
                    variant == CrystalBarrageOrbEntity.OVERCHARGED ? 0.84 : 0.46, 0.0, 0.0);
            }
            if (variant >= CrystalBarrageOrbEntity.HEAVY && distanceSq <= FULL_DETAIL_DISTANCE_SQ && tracked.age % 5 == 0) {
                Vec3 back = motion.lengthSqr() > 1.0e-6 ? motion.normalize().scale(-1.25) : Vec3.ZERO;
                minecraft.level.addAlwaysVisibleParticle(ModParticles.HYDRA_SMOKE, true,
                    pos.x + back.x, pos.y + back.y, pos.z + back.z,
                    variant == CrystalBarrageOrbEntity.OVERCHARGED ? 1.45 : 0.92, 0.0, 0.0);
            }
        }
    }

    private static void updateLight(Tracked tracked, CrystalBarrageOrbEntity orb) {
        int variant = orb.variant();
        float base = variant == CrystalBarrageOrbEntity.OVERCHARGED ? 4.8f
            : variant == CrystalBarrageOrbEntity.HEAVY ? 2.8f : 1.55f;
        float radius = variant == CrystalBarrageOrbEntity.OVERCHARGED ? 14.0f
            : variant == CrystalBarrageOrbEntity.HEAVY ? 9.0f : 5.8f;
        float pulse = 0.86f + 0.14f * Mth.sin((orb.tickCount + tracked.entityId * 0.19f) * 0.65f);
        Vec3 pos = orb.position();
        tracked.light.getLightData()
            .setPosition(pos.x, pos.y, pos.z)
            .setColor(0.74f, 0.12f, 1.0f)
            .setBrightness(base * pulse)
            .setRadius(radius * (0.92f + 0.08f * pulse));
    }

    public static void clear() {
        for (Tracked tracked : TRACKED.values()) tracked.free();
        TRACKED.clear();
        activeLights = 0;
    }

    private static final class Tracked {
        final int entityId;
        int age;
        LightRenderHandle<PointLightData> light;

        Tracked(int entityId) { this.entityId = entityId; }

        void ensureLight(int variant) {
            if (light != null) {
                if (light.isValid()) return;
                light = null;
                if (activeLights > 0) activeLights--;
            }
            if (activeLights >= MAX_LIGHTS) return;
            try {
                PointLightData data = new PointLightData()
                    .setColor(0.74f, 0.12f, 1.0f)
                    .setBrightness(variant == CrystalBarrageOrbEntity.OVERCHARGED ? 4.6f : 1.8f)
                    .setRadius(variant == CrystalBarrageOrbEntity.OVERCHARGED ? 13.0f : 6.0f)
                    .setOcclusionEnabled(false);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
                activeLights++;
            } catch (RuntimeException ignored) {
                light = null;
            }
        }

        void releaseLight() {
            if (light == null) return;
            try { if (light.isValid()) light.free(); } catch (RuntimeException ignored) {}
            light = null;
            if (activeLights > 0) activeLights--;
        }

        void free() { releaseLight(); }
    }

    private CrystalBarrageVfxManager() {}
}
