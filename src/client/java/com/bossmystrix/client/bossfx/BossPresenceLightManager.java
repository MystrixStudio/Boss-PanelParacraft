package com.bossmystrix.client.bossfx;

import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.entity.DragonKind;
import com.bossmystrix.hydra.entity.HydraEntity;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Shared R86 presence-light rig. Every boss receives the same rendering budget/quality tier while
 * keeping its own palette. Lights are client-only and follow the boss; the server never tracks them.
 */
public final class BossPresenceLightManager {
    private static final Map<Integer, Rig> RIGS = new HashMap<>();
    private static ClientLevel lastLevel;
    private static BossVisualProfile ambientProfile;
    private static float ambientStrength;

    public static void onEntityLoad(Entity entity) {
        BossVisualProfile profile = profile(entity);
        if (profile == null) return;
        RIGS.computeIfAbsent(entity.getId(), id -> new Rig(id, profile));
    }

    public static void onEntityUnload(Entity entity) {
        Rig rig = RIGS.remove(entity.getId());
        if (rig != null) rig.free();
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            clear();
            lastLevel = null;
            return;
        }
        if (lastLevel == null) lastLevel = mc.level;
        else if (lastLevel != mc.level) {
            clear();
            lastLevel = mc.level;
        }

        ambientProfile = null;
        ambientStrength = 0.0f;
        double nearestAmbient = Double.MAX_VALUE;

        Iterator<Rig> it = RIGS.values().iterator();
        while (it.hasNext()) {
            Rig rig = it.next();
            Entity raw = mc.level.getEntity(rig.entityId);
            if (!(raw instanceof LivingEntity boss) || raw.isRemoved()) {
                rig.free();
                it.remove();
                continue;
            }

            double distance = mc.player.position().distanceTo(boss.position());
            if (distance < nearestAmbient && distance <= 116.0) {
                nearestAmbient = distance;
                ambientProfile = rig.profile;
                float proximity = 1.0f - Mth.clamp((float)(distance / 116.0), 0.0f, 1.0f);
                ambientStrength = 0.035f + proximity * proximity * 0.15f;
            }
            if (distance > BossFxBudgetManager.quality().maxDistance * 1.20) {
                rig.freeHandles();
                continue;
            }
            rig.ensureHandles(desiredLights());
            rig.update(boss, distance);
        }
    }

    public static BossVisualProfile ambientProfile() { return ambientProfile; }
    public static float ambientStrength() { return ambientStrength; }

    public static void clear() {
        for (Rig rig : RIGS.values()) rig.free();
        RIGS.clear();
        ambientProfile = null;
        ambientStrength = 0.0f;
    }

    private static int desiredLights() {
        return switch (BossFxBudgetManager.quality()) {
            case LOW -> 1;
            case MEDIUM -> 2;
            case HIGH -> 3;
            case ULTRA -> 4;
        };
    }

    private static BossVisualProfile profile(Entity entity) {
        if (entity instanceof HydraEntity) return BossVisualProfile.HYDRA;
        if (entity instanceof AbstractDragonBossEntity dragon) {
            return dragon.dragonKind() == DragonKind.THUNDER ? BossVisualProfile.THUNDER : BossVisualProfile.CRYSTAL;
        }
        return null;
    }

    private static final class Rig {
        final int entityId;
        final BossVisualProfile profile;
        final List<LightRenderHandle<PointLightData>> handles = new ArrayList<>(4);

        Rig(int entityId, BossVisualProfile profile) {
            this.entityId = entityId;
            this.profile = profile;
        }

        void ensureHandles(int count) {
            while (handles.size() > count) {
                LightRenderHandle<PointLightData> handle = handles.remove(handles.size() - 1);
                try { handle.free(); } catch (RuntimeException ignored) { }
                BossFxBudgetManager.releaseLight();
            }
            while (handles.size() < count && BossFxBudgetManager.reserveLight()) {
                try {
                    PointLightData data = new PointLightData()
                        .setOcclusionEnabled(false);
                    handles.add(VeilRenderSystem.renderer().getLightRenderer().addLight(data));
                } catch (RuntimeException ex) {
                    BossFxBudgetManager.releaseLight();
                    break;
                }
            }
        }

        void update(LivingEntity boss, double distance) {
            if (handles.isEmpty()) return;
            float health = boss.getMaxHealth() <= 0.0f ? 1.0f : Math.max(0.0f, Math.min(1.0f, boss.getHealth() / boss.getMaxHealth()));
            float rage = 1.0f + (1.0f - health) * 0.72f;
            float pulse = 0.88f + 0.12f * (float)Math.sin((boss.tickCount + entityId * 0.73) * 0.16);
            float lod = distance > 150.0 ? 0.58f : distance > 96.0 ? 0.76f : 1.0f;
            float quality = BossFxBudgetManager.quality().geometryScale;

            Vec3 center = boss.getBoundingBox().getCenter();
            Vec3 look = boss.getLookAngle();
            Vec3 horizontal = new Vec3(look.x, 0.0, look.z);
            if (horizontal.lengthSqr() < 1.0e-5) horizontal = new Vec3(0.0, 0.0, 1.0);
            horizontal = horizontal.normalize();
            Vec3 right = new Vec3(-horizontal.z, 0.0, horizontal.x);
            double width = Math.max(1.5, boss.getBbWidth());
            double height = Math.max(2.0, boss.getBbHeight());

            Vec3[] anchors = new Vec3[] {
                center.add(0.0, height * 0.02, 0.0),
                center.add(horizontal.scale(width * 0.62)).add(0.0, height * 0.24, 0.0),
                center.add(0.0, -height * 0.34, 0.0),
                center.add(right.scale(width * 0.55)).add(0.0, height * 0.08, 0.0)
            };

            for (int i = 0; i < handles.size(); i++) {
                PointLightData data = handles.get(i).getLightData();
                Vec3 p = anchors[Math.min(i, anchors.length - 1)];
                float mix = i == 1 ? 0.72f : i == 2 ? 0.30f : i == 3 ? 0.52f : 0.0f;
                float r = lerp(profile.primaryR, profile.secondaryR, mix);
                float g = lerp(profile.primaryG, profile.secondaryG, mix);
                float b = lerp(profile.primaryB, profile.secondaryB, mix);
                if (i == 1) {
                    r = lerp(r, profile.coreR, 0.54f);
                    g = lerp(g, profile.coreG, 0.54f);
                    b = lerp(b, profile.coreB, 0.54f);
                }
                float baseBrightness = switch (i) {
                    case 0 -> 2.20f;
                    case 1 -> 2.85f;
                    case 2 -> 1.45f;
                    default -> 1.25f;
                };
                float baseRadius = switch (i) {
                    case 0 -> 17.0f;
                    case 1 -> 14.0f;
                    case 2 -> 19.0f;
                    default -> 13.0f;
                };
                if (profile == BossVisualProfile.HYDRA) {
                    baseRadius *= 1.12f;
                    baseBrightness *= 1.08f;
                } else if (profile == BossVisualProfile.CRYSTAL) {
                    baseBrightness *= 0.95f;
                }
                data.setPosition(p.x, p.y, p.z)
                    .setColor(r, g, b)
                    .setBrightness(baseBrightness * rage * pulse * lod * quality)
                    .setRadius(baseRadius * (0.88f + 0.12f * pulse) * lod * quality);
            }
        }

        void freeHandles() {
            for (LightRenderHandle<PointLightData> handle : handles) {
                try { handle.free(); } catch (RuntimeException ignored) { }
                BossFxBudgetManager.releaseLight();
            }
            handles.clear();
        }

        void free() { freeHandles(); }
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private BossPresenceLightManager() {}
}
