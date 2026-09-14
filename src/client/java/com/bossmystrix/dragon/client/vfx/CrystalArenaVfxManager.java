package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import com.bossmystrix.hydra.registry.ModParticles;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/**
 * Client-side Crystal arena renderer. Every server telegraph becomes a full-bright ground ring,
 * optional vertical energy sparks and a capped Veil point light. This is presentation only.
 */
public final class CrystalArenaVfxManager {
    private static final int MAX_ACTIVE = 72;
    private static final int MAX_LIGHTS = 24;
    private static final double MAX_DISTANCE_SQ = 176.0 * 176.0;
    private static final Deque<Zone> ACTIVE = new ArrayDeque<>();
    private static ClientLevel lastLevel;
    private static int activeLights;

    public static void trigger(Minecraft minecraft, CrystalArenaVfxPayload payload) {
        if (minecraft == null || minecraft.level == null || minecraft.player == null || payload == null) return;
        Vec3 center = new Vec3(payload.x(), payload.y(), payload.z());
        if (minecraft.player.distanceToSqr(center) > MAX_DISTANCE_SQ) return;

        while (ACTIVE.size() >= MAX_ACTIVE) {
            Zone old = ACTIVE.pollFirst();
            if (old != null) old.free();
        }
        Zone zone = new Zone(payload);
        ACTIVE.addLast(zone);
        zone.spawnTelegraph(minecraft);
        zone.ensureLight(minecraft);

        DragonPostFxManager.triggerArena(minecraft, payload);
        DragonCameraShakeManager.triggerArena(minecraft, payload);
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

        Iterator<Zone> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Zone zone = it.next();
            zone.age++;
            if (zone.age >= zone.duration) {
                zone.free();
                it.remove();
                continue;
            }
            zone.updateLight();
            zone.emitAmbient(minecraft);
        }
    }

    public static void clear() {
        for (Zone zone : ACTIVE) zone.free();
        ACTIVE.clear();
        activeLights = 0;
    }

    private static final class Zone {
        final Vec3 center;
        final double radius;
        final int effect;
        final int stage;
        final int style;
        final int duration;
        final float intensity;
        int age;
        LightRenderHandle<PointLightData> light;

        Zone(CrystalArenaVfxPayload p) {
            center = new Vec3(p.x(), p.y(), p.z());
            radius = p.radius();
            effect = p.effectId();
            stage = p.stage();
            style = p.style();
            duration = p.durationTicks();
            intensity = p.intensity();
        }

        void spawnTelegraph(Minecraft mc) {
            if (mc.level == null) return;
            int particleStyle = switch (style) {
                case CrystalArenaVfxPayload.STYLE_SAFE -> 1;
                case CrystalArenaVfxPayload.STYLE_LINE -> 2;
                case CrystalArenaVfxPayload.STYLE_MINE -> 3;
                case CrystalArenaVfxPayload.STYLE_OVERCHARGED -> 4;
                default -> 0;
            };
            // The custom particle is a world-space horizontal quad and therefore behaves as a real
            // arena render marker, not a HUD overlay.
            mc.level.addAlwaysVisibleParticle(ModParticles.CRYSTAL_TELEGRAPH, true,
                center.x, center.y + 0.035, center.z,
                radius, particleStyle, Math.max(5, duration));

            if (stage == CrystalArenaVfxPayload.IMPACT) {
                mc.level.addAlwaysVisibleParticle(ModParticles.HYDRA_BLASTWAVE, true,
                    center.x, center.y + 0.05, center.z,
                    radius * 1.15, 0.0, 0.0);
                mc.level.addAlwaysVisibleParticle(ModParticles.HYDRA_FIREBALL, true,
                    center.x, center.y + 0.65, center.z,
                    Math.max(1.2, radius * 0.34), 0.0, 0.0);
            }
        }

        void emitAmbient(Minecraft mc) {
            if (mc.level == null) return;
            float t = age / (float)Math.max(1, duration);
            boolean urgent = stage == CrystalArenaVfxPayload.WARNING && t > 0.58f;
            int cadence = stage == CrystalArenaVfxPayload.IMPACT ? 2 : urgent ? 3 : 6;
            if (age % cadence != 0) return;

            int samples = stage == CrystalArenaVfxPayload.IMPACT ? 8 : 4;
            for (int i = 0; i < samples; i++) {
                double angle = (age * 0.27) + Math.PI * 2.0 * i / samples;
                double r = radius * (0.58 + 0.38 * ((i + age) % 3) / 2.0);
                double px = center.x + Math.cos(angle) * r;
                double pz = center.z + Math.sin(angle) * r;
                double py = center.y + 0.18 + ((i + age) % 4) * 0.32;
                mc.level.addAlwaysVisibleParticle(ModParticles.HYDRA_SPARK, true,
                    px, py, pz, urgent ? 0.58 : 0.34, 0.0, 0.0);
            }
            if (style == CrystalArenaVfxPayload.STYLE_OVERCHARGED && age % 4 == 0) {
                mc.level.addAlwaysVisibleParticle(ModParticles.HYDRA_FIREBALL, true,
                    center.x, center.y + 0.45 + Math.sin(age * 0.35) * 0.25, center.z,
                    Math.max(0.75, radius * 0.12), 0.0, 0.0);
            }
        }

        void ensureLight(Minecraft mc) {
            if (mc.player == null || mc.player.distanceToSqr(center) > 104.0 * 104.0 || activeLights >= MAX_LIGHTS) return;
            try {
                float[] c = color(style);
                float base = stage == CrystalArenaVfxPayload.IMPACT ? 4.8f : style == CrystalArenaVfxPayload.STYLE_SAFE ? 1.8f : 2.55f;
                PointLightData data = new PointLightData()
                    .setColor(c[0], c[1], c[2])
                    .setBrightness(base * intensity)
                    .setRadius((float)Math.min(26.0, Math.max(5.0, radius * 1.65)))
                    .setOcclusionEnabled(false);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
                activeLights++;
            } catch (RuntimeException ignored) {
                light = null;
            }
        }

        void updateLight() {
            if (light == null || !light.isValid()) return;
            float t = age / (float)Math.max(1, duration);
            float pulse = 0.74f + 0.26f * Math.abs(Mth.sin(age * (stage == CrystalArenaVfxPayload.IMPACT ? 0.82f : 0.48f)));
            float urgency = stage == CrystalArenaVfxPayload.WARNING ? 0.65f + 0.55f * t : 1.25f - 0.55f * t;
            float[] c = color(style);
            light.getLightData()
                .setPosition(center.x, center.y + 0.35, center.z)
                .setColor(c[0], c[1], c[2])
                .setBrightness((style == CrystalArenaVfxPayload.STYLE_SAFE ? 1.5f : 2.7f) * intensity * pulse * urgency)
                .setRadius((float)Math.min(29.0, Math.max(5.0, radius * (1.35 + 0.22 * pulse))));
        }

        void free() {
            if (light == null) return;
            try { if (light.isValid()) light.free(); } catch (RuntimeException ignored) {}
            light = null;
            if (activeLights > 0) activeLights--;
        }

        private static float[] color(int style) {
            return switch (style) {
                case CrystalArenaVfxPayload.STYLE_SAFE -> new float[]{0.14f, 0.82f, 1.0f};
                case CrystalArenaVfxPayload.STYLE_LINE -> new float[]{1.0f, 0.18f, 0.74f};
                case CrystalArenaVfxPayload.STYLE_MINE -> new float[]{0.82f, 0.08f, 1.0f};
                case CrystalArenaVfxPayload.STYLE_OVERCHARGED -> new float[]{0.95f, 0.62f, 1.0f};
                default -> new float[]{0.64f, 0.08f, 1.0f};
            };
        }
    }

    private CrystalArenaVfxManager() {}
}
