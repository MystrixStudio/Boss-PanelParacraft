package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.dragon.entity.CrystalArenaConstructEntity;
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

/** Capped dynamic Veil lights attached to the 3D Crystal arena constructs. */
public final class CrystalConstructLightManager {
    private static final int MAX_TRACKED = 64;
    private static final int MAX_LIGHTS = 20;
    private static final double LIGHT_DISTANCE_SQ = 104.0 * 104.0;
    private static final Map<Integer, Tracked> TRACKED = new HashMap<>();
    private static ClientLevel lastLevel;
    private static int activeLights;

    public static void onEntityLoad(CrystalArenaConstructEntity entity) {
        if (entity == null || TRACKED.size() >= MAX_TRACKED) return;
        TRACKED.putIfAbsent(entity.getId(), new Tracked(entity.getId()));
    }

    public static void onEntityUnload(CrystalArenaConstructEntity entity) {
        if (entity == null) return;
        Tracked tracked = TRACKED.remove(entity.getId());
        if (tracked != null) tracked.free();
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

        Iterator<Tracked> it = TRACKED.values().iterator();
        while (it.hasNext()) {
            Tracked tracked = it.next();
            Entity raw = minecraft.level.getEntity(tracked.entityId);
            if (!(raw instanceof CrystalArenaConstructEntity entity) || entity.isRemoved()) {
                tracked.free();
                it.remove();
                continue;
            }
            tracked.age++;
            if (minecraft.player.distanceToSqr(entity) > LIGHT_DISTANCE_SQ) {
                tracked.release();
                continue;
            }
            tracked.ensure(entity.variant());
            if (tracked.light == null || !tracked.light.isValid()) continue;
            float[] c = color(entity.variant());
            float life = Mth.clamp((entity.lifetime() - entity.tickCount) / (float)Math.max(1, entity.lifetime()), 0.0f, 1.0f);
            float pulse = 0.78f + 0.22f * Math.abs(Mth.sin((tracked.age + tracked.entityId * 0.17f) * 0.42f));
            float base = entity.variant() == CrystalArenaConstructEntity.OVERCHARGED_CORE ? 5.1f
                : entity.variant() == CrystalArenaConstructEntity.SAFE_BEACON ? 2.6f
                : entity.variant() == CrystalArenaConstructEntity.PILLAR ? 2.9f : 2.2f;
            float radius = entity.variant() == CrystalArenaConstructEntity.OVERCHARGED_CORE ? 18.0f
                : entity.variant() == CrystalArenaConstructEntity.SAFE_BEACON ? 14.0f
                : entity.variant() == CrystalArenaConstructEntity.PILLAR ? 12.0f : 9.0f;
            Vec3 p = entity.position();
            tracked.light.getLightData()
                .setPosition(p.x, p.y + 1.1, p.z)
                .setColor(c[0], c[1], c[2])
                .setBrightness(base * pulse * (0.72f + 0.28f * life))
                .setRadius(radius * (0.92f + pulse * 0.10f));
        }
    }

    public static void clear() {
        for (Tracked tracked : TRACKED.values()) tracked.free();
        TRACKED.clear();
        activeLights = 0;
    }

    private static float[] color(int variant) {
        if (variant == CrystalArenaConstructEntity.SAFE_BEACON) return new float[]{0.12f, 0.84f, 1.0f};
        if (variant == CrystalArenaConstructEntity.OVERCHARGED_CORE) return new float[]{1.0f, 0.58f, 1.0f};
        if (variant == CrystalArenaConstructEntity.PILLAR) return new float[]{0.88f, 0.10f, 1.0f};
        return new float[]{0.67f, 0.07f, 1.0f};
    }

    private static final class Tracked {
        final int entityId;
        int age;
        LightRenderHandle<PointLightData> light;

        Tracked(int entityId) { this.entityId = entityId; }

        void ensure(int variant) {
            if (light != null) {
                if (light.isValid()) return;
                light = null;
                if (activeLights > 0) activeLights--;
            }
            if (activeLights >= MAX_LIGHTS) return;
            try {
                float[] c = color(variant);
                PointLightData data = new PointLightData()
                    .setColor(c[0], c[1], c[2])
                    .setBrightness(variant == CrystalArenaConstructEntity.OVERCHARGED_CORE ? 5.0f : 2.4f)
                    .setRadius(variant == CrystalArenaConstructEntity.OVERCHARGED_CORE ? 18.0f : 10.0f)
                    .setOcclusionEnabled(false);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
                activeLights++;
            } catch (RuntimeException ignored) {
                light = null;
            }
        }

        void release() {
            if (light == null) return;
            try { if (light.isValid()) light.free(); } catch (RuntimeException ignored) {}
            light = null;
            if (activeLights > 0) activeLights--;
        }

        void free() { release(); }
    }

    private CrystalConstructLightManager() {}
}
