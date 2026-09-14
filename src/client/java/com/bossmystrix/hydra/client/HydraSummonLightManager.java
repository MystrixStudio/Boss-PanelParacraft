package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.entity.HydraCandleWarriorEntity;
import com.bossmystrix.hydra.entity.HydraSummonMinionEntity;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Small capped Veil presence rig for Hydra-owned summon types.
 * No world scans: entities are registered by client entity load/unload events.
 */
public final class HydraSummonLightManager {
    private static final int MAX_TRACKED = 32;
    private static final int MAX_LIGHTS = 8;
    private static final double MAX_DISTANCE_SQ = 52.0 * 52.0;
    private static final int UPDATE_INTERVAL_TICKS = 2; // 10 Hz data updates

    private static final Map<Integer, Entry> ENTRIES = new HashMap<>();
    private static ClientLevel lastLevel;
    private static int ticker;

    public static void onEntityLoad(Entity entity) {
        if (!(entity instanceof HydraSummonMinionEntity) && !(entity instanceof HydraCandleWarriorEntity)) return;
        if (ENTRIES.size() >= MAX_TRACKED) return;
        boolean candle = entity instanceof HydraCandleWarriorEntity;
        ENTRIES.putIfAbsent(entity.getId(), new Entry(entity.getId(), candle));
    }

    public static void onEntityUnload(Entity entity) {
        if (entity == null) return;
        Entry entry = ENTRIES.remove(entity.getId());
        if (entry != null) entry.release();
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            if (lastLevel != null || !ENTRIES.isEmpty()) clear();
            lastLevel = null;
            return;
        }
        if (lastLevel == null) lastLevel = minecraft.level;
        else if (lastLevel != minecraft.level) {
            clear();
            lastLevel = minecraft.level;
            return;
        }

        if (++ticker < UPDATE_INTERVAL_TICKS) return;
        ticker = 0;

        List<Entry> eligible = new ArrayList<>();
        ENTRIES.values().removeIf(entry -> {
            Entity entity = minecraft.level.getEntity(entry.entityId);
            if (entity == null || entity.isRemoved()) {
                entry.release();
                return true;
            }
            entry.entity = entity;
            entry.distanceSq = minecraft.player.distanceToSqr(entity);
            if (entry.distanceSq <= MAX_DISTANCE_SQ) eligible.add(entry);
            else entry.release();
            return false;
        });

        eligible.sort(Comparator.comparingDouble(entry -> entry.distanceSq));
        for (int i = 0; i < eligible.size(); i++) {
            Entry entry = eligible.get(i);
            if (i < MAX_LIGHTS) {
                entry.ensure();
                entry.update();
            } else {
                entry.release();
            }
        }
    }

    public static void clear() {
        for (Entry entry : ENTRIES.values()) entry.release();
        ENTRIES.clear();
        ticker = 0;
    }

    private static final class Entry {
        final int entityId;
        final boolean candle;
        Entity entity;
        double distanceSq;
        LightRenderHandle<PointLightData> light;

        Entry(int entityId, boolean candle) {
            this.entityId = entityId;
            this.candle = candle;
        }

        void ensure() {
            if (light != null && light.isValid()) return;
            release();
            try {
                PointLightData data = new PointLightData()
                    .setOcclusionEnabled(false);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
            } catch (RuntimeException ignored) {
                light = null;
            }
        }

        void update() {
            if (entity == null || light == null || !light.isValid()) return;
            Vec3 p = entity.position().add(0.0, entity.getBbHeight() * 0.58, 0.0);
            float pulse = 0.93f + 0.07f * (float)Math.sin((entity.tickCount + entityId) * 0.22f);
            float lod = distanceSq <= 28.0 * 28.0 ? 1.0f : 0.72f;
            PointLightData data = light.getLightData();
            if (candle) {
                data.setPosition(p.x, p.y, p.z)
                    .setColor(0.92f, 0.10f, 1.00f)
                    .setBrightness(0.82f * pulse * lod)
                    .setRadius(6.2f * lod);
            } else {
                data.setPosition(p.x, p.y, p.z)
                    .setColor(0.48f, 0.20f, 1.00f)
                    .setBrightness(0.72f * pulse * lod)
                    .setRadius(5.6f * lod);
            }
        }

        void release() {
            if (light == null) return;
            try {
                if (light.isValid()) light.free();
            } catch (RuntimeException ignored) {
            }
            light = null;
        }
    }

    private HydraSummonLightManager() {}
}
