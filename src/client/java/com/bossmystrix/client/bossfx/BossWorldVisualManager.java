package com.bossmystrix.client.bossfx;

import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.entity.DragonKind;
import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/**
 * Shared particle-free world geometry for the dragons.
 * R87 deliberately excludes Hydra so its original attack VFX stay untouched; Hydra still receives
 * the shared lighting, shadows/bloom and post-processing from the other R86 managers.
 */
public final class BossWorldVisualManager {
    private static final Deque<Fx> ACTIVE = new ArrayDeque<>();
    private static ClientLevel lastLevel;

    private static final int SHOCKWAVE = 1;
    private static final int TUBE = 2;
    private static final int VOLUME = 3;
    private static final int RIFT = 4;
    private static final int PRISM = 5;
    private static final int HALO = 6;
    private static final int SWEEP = 7;
    private static final int DEATH = 8;

    public static void init() {
        WorldRenderEvents.AFTER_ENTITIES.register(BossWorldVisualManager::render);
    }

    // R87: Hydra intentionally has no shared world-geometry hook. Its original Hydra VFX
    // pipeline remains authoritative; this manager is only used by Crystal world geometry.

    public static void triggerDragon(Minecraft mc, DragonAttackVfxPayload payload) {
        if (mc == null || mc.level == null || payload == null) return;
        Entity entity = mc.level.getEntity(payload.dragonId());
        if (!(entity instanceof AbstractDragonBossEntity dragon)) return;
        if (dragon.dragonKind() == DragonKind.THUNDER) return; // Thunder already owns a richer dedicated world renderer.

        Vec3 center = dragon.getBoundingBox().getCenter();
        Vec3 look = safeLook(dragon.getLookAngle());
        Vec3 mouth = center.add(look.scale(Math.max(2.0, dragon.getBbWidth() * 0.65))).add(0.0, dragon.getBbHeight() * 0.18, 0.0);
        int e = payload.effectId();
        int type;
        Vec3 start = center;
        Vec3 end = center;
        float power = payload.intensity();

        if (e == DragonAttackVfxPayload.BREATH) {
            type = TUBE; start = mouth; end = mouth.add(look.scale(38.0)); power *= 1.20f;
        } else if (e == DragonAttackVfxPayload.DIVE || e == DragonAttackVfxPayload.SKYFALL_BARRAGE) {
            type = VOLUME; start = center.add(0.0, 14.0, 0.0); end = dragon.position();
        } else if (e == DragonAttackVfxPayload.DIVE_IMPACT || e == DragonAttackVfxPayload.STOMP_BURST
            || e == DragonAttackVfxPayload.MEGA_STOMP || e == DragonAttackVfxPayload.CRYSTAL_NOVA
            || e == DragonAttackVfxPayload.CATACLYSM || e == DragonAttackVfxPayload.METEOR_AFTERSHOCK) {
            type = SHOCKWAVE; end = dragon.position(); power *= 1.18f;
        } else if (e == DragonAttackVfxPayload.FAULT_LINES || e == DragonAttackVfxPayload.CRYSTAL_MINES
            || e == DragonAttackVfxPayload.SECTOR_COLLAPSE || e == DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE) {
            type = RIFT; end = dragon.position();
        } else if (e == DragonAttackVfxPayload.ROTATING_CROSS || e == DragonAttackVfxPayload.CROSSFIRE
            || e == DragonAttackVfxPayload.GRID_EXECUTION || e == DragonAttackVfxPayload.CLOSING_RING) {
            type = PRISM;
        } else if (e == DragonAttackVfxPayload.PROJECTILE || e == DragonAttackVfxPayload.BARRAGE_VOLLEY
            || e == DragonAttackVfxPayload.HUNTER_BURST || e == DragonAttackVfxPayload.CARPET_BOMB) {
            type = TUBE; start = mouth; end = mouth.add(look.scale(22.0));
        } else if (e == DragonAttackVfxPayload.BITE || e == DragonAttackVfxPayload.CHARGE_CONTACT) {
            type = SWEEP; start = mouth; end = mouth.add(look.scale(7.0));
        } else {
            type = HALO;
        }
        add(mc, BossVisualProfile.CRYSTAL, type, start, end, payload.durationTicks(), power, payload.dragonId() * 7919 + e, e >= DragonAttackVfxPayload.CRYSTAL_NOVA);
    }

    public static void triggerCrystalArena(Minecraft mc, CrystalArenaVfxPayload payload) {
        if (mc == null || mc.level == null || payload == null) return;
        Vec3 p = new Vec3(payload.x(), payload.y(), payload.z());
        int type = payload.stage() == CrystalArenaVfxPayload.IMPACT ? SHOCKWAVE
            : payload.style() == CrystalArenaVfxPayload.STYLE_LINE ? RIFT : PRISM;
        add(mc, BossVisualProfile.CRYSTAL, type, p, p, payload.durationTicks(), payload.intensity(),
            payload.dragonId() * 3571 + payload.effectId() * 17 + payload.stage(), payload.stage() == CrystalArenaVfxPayload.IMPACT);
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
        Iterator<Fx> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Fx fx = it.next();
            fx.age++;
            if (fx.age >= fx.duration) {
                fx.free();
                it.remove();
                continue;
            }
            fx.updateLight();
        }
    }

    public static void clear() {
        for (Fx fx : ACTIVE) fx.free();
        ACTIVE.clear();
    }

    private static void add(Minecraft mc, BossVisualProfile profile, int type, Vec3 start, Vec3 end,
                            int duration, float intensity, int seed, boolean major) {
        Vec3 mid = start.add(end).scale(0.5);
        if (!BossFxBudgetManager.visible(mc, mid, major)) return;
        int cap = BossFxBudgetManager.quality().maxWorldEffects;
        while (ACTIVE.size() >= cap) {
            Fx old = ACTIVE.pollFirst();
            if (old != null) old.free();
        }
        Fx fx = new Fx(profile, type, start, end, Math.max(3, Math.min(180, duration)),
            Mth.clamp(intensity, 0.08f, 3.0f), seed, major);
        ACTIVE.addLast(fx);
        fx.ensureLight();
    }

    private static void render(WorldRenderContext context) {
        if (ACTIVE.isEmpty() || context.matrixStack() == null || context.consumers() == null) return;
        PoseStack stack = context.matrixStack();
        Matrix4f matrix = stack.last().pose();
        Vec3 camera = context.camera().getPosition();
        VertexConsumer out = context.consumers().getBuffer(RenderType.lightning());
        for (Fx fx : ACTIVE) {
            switch (fx.type) {
                case SHOCKWAVE -> shockwave(out, matrix, camera, fx);
                case TUBE -> tube(out, matrix, camera, fx);
                case VOLUME -> volume(out, matrix, camera, fx);
                case RIFT -> rift(out, matrix, camera, fx);
                case PRISM -> prism(out, matrix, camera, fx);
                case HALO -> halo(out, matrix, camera, fx);
                case SWEEP -> sweep(out, matrix, camera, fx);
                case DEATH -> death(out, matrix, camera, fx);
                default -> { }
            }
        }
    }

    private static void shockwave(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        Vec3 c = fx.end.subtract(camera);
        float t = fx.life();
        float fade = 1.0f - t;
        int rings = fx.major ? 8 : 5;
        float max = (fx.profile == BossVisualProfile.HYDRA ? 27.0f : 31.0f) * fx.intensity * BossFxBudgetManager.quality().geometryScale;
        for (int i = 0; i < rings; i++) {
            float phase = Mth.clamp(t * 1.28f - i * 0.055f, 0.0f, 1.0f);
            float radius = 1.2f + phase * max * (0.66f + i * 0.055f);
            ring(out, m, c.add(0.0, 0.08 + i * 0.035, 0.0), radius, 0.10f + fade * 0.25f, fx, fade * 0.88f, i / (float)Math.max(1, rings - 1));
        }
    }

    private static void tube(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        Vec3 a = fx.start.subtract(camera);
        Vec3 b = fx.end.subtract(camera);
        Vec3 axis = b.subtract(a);
        double len = axis.length();
        if (len < 0.01) return;
        Vec3 dir = axis.scale(1.0 / len);
        Vec3 basis = Math.abs(dir.y) > 0.90 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = dir.cross(basis).normalize();
        Vec3 normal = dir.cross(right).normalize();
        int seg = Mth.clamp((int)(len * 0.65), 10, 48);
        float fade = Math.min(1.0f, Math.min(fx.life() * 5.0f, (1.0f - fx.life()) * 3.5f));
        Vec3 prev = a;
        for (int i = 1; i <= seg; i++) {
            float t = i / (float)seg;
            Vec3 p = a.add(axis.scale(t));
            double wobble = Math.sin(t * Math.PI * 6.0 + fx.age * 0.35 + fx.seed * 0.01) * 0.13 * fx.intensity;
            p = p.add(right.scale(wobble)).add(normal.scale(Math.cos(t * 17.0 + fx.age * 0.22) * 0.09 * fx.intensity));
            float width = (0.18f + 0.17f * fx.intensity) * BossFxBudgetManager.quality().geometryScale;
            ribbon(out, m, prev, p, right, width, fx, fade, t);
            ribbon(out, m, prev, p, normal, width * 0.72f, fx, fade * 0.78f, 1.0f - t);
            prev = p;
        }
    }

    private static void volume(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        Vec3 a = fx.start.subtract(camera);
        Vec3 b = fx.end.subtract(camera);
        Vec3 axis = b.subtract(a);
        if (axis.lengthSqr() < 1.0e-5) return;
        Vec3 dir = axis.normalize();
        Vec3 basis = Math.abs(dir.y) > 0.90 ? new Vec3(1,0,0) : new Vec3(0,1,0);
        Vec3 right = dir.cross(basis).normalize();
        Vec3 up = dir.cross(right).normalize();
        float fade = Math.min(1.0f, Math.min(fx.life() * 4.0f, (1.0f - fx.life()) * 3.0f));
        int ribs = 14;
        for (int i = 0; i < ribs; i++) {
            double a0 = Math.PI * 2.0 * i / ribs + fx.age * 0.025;
            Vec3 radial = right.scale(Math.cos(a0)).add(up.scale(Math.sin(a0)));
            Vec3 s = a.add(radial.scale(0.24 * fx.intensity));
            Vec3 e = b.add(radial.scale((2.0 + fx.intensity * 2.8) * BossFxBudgetManager.quality().geometryScale));
            ribbon(out, m, s, e, radial, 0.07f + 0.06f * fx.intensity, fx, fade * 0.58f, i / (float)ribs);
        }
        tube(out, m, camera, fx);
    }

    private static void rift(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        Vec3 c = fx.end.subtract(camera);
        float fade = Math.min(1.0f, Math.min(fx.life() * 5.0f, (1.0f - fx.life()) * 4.0f));
        int branches = BossFxBudgetManager.quality().ordinal() >= 2 ? 14 : 9;
        for (int i = 0; i < branches; i++) {
            double angle = Math.PI * 2.0 * i / branches + fx.seed * 0.013;
            Vec3 dir = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
            double len = (5.0 + (i % 4) * 2.2) * fx.intensity * BossFxBudgetManager.quality().geometryScale;
            Vec3 p0 = c.add(dir.scale(0.8));
            Vec3 p1 = c.add(dir.scale(len * 0.48)).add(side.scale(Math.sin(i * 2.7 + fx.age * 0.08) * 0.7));
            Vec3 p2 = c.add(dir.scale(len));
            ribbon(out, m, p0, p1, side, 0.10f, fx, fade * 0.82f, 0.25f);
            ribbon(out, m, p1, p2, side, 0.055f, fx, fade * 0.58f, 0.82f);
        }
    }

    private static void prism(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        Vec3 c = fx.start.add(fx.end).scale(0.5).subtract(camera);
        float fade = Math.min(1.0f, Math.min(fx.life() * 5.0f, (1.0f - fx.life()) * 3.0f));
        for (int i = 0; i < 6; i++) {
            double angle = Math.PI * 2.0 * i / 6.0 + fx.age * 0.035;
            Vec3 dir = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
            Vec3 tip = c.add(dir.scale((5.5 + i * 0.55) * fx.intensity)).add(0.0, 3.0 + (i % 2) * 3.0, 0.0);
            ribbon(out, m, c, tip, side, 0.16f, fx, fade * 0.72f, i / 6.0f);
        }
        for (int i = 0; i < 4; i++) ring(out, m, c.add(0.0, i * 0.65, 0.0), (2.0f + i * 1.4f) * fx.intensity, 0.10f, fx, fade * 0.62f, i / 4.0f);
    }

    private static void halo(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        Vec3 c = fx.start.add(fx.end).scale(0.5).subtract(camera);
        float fade = Math.min(1.0f, Math.min(fx.life() * 5.0f, (1.0f - fx.life()) * 4.0f));
        for (int i = 0; i < 5; i++) {
            float r = (2.2f + i * 1.35f) * fx.intensity * BossFxBudgetManager.quality().geometryScale;
            ring(out, m, c.add(0.0, (i - 2) * 0.48, 0.0), r, 0.08f + i * 0.015f, fx, fade * (0.76f - i * 0.07f), i / 5.0f);
        }
    }

    private static void sweep(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        Vec3 c = fx.start.subtract(camera);
        Vec3 axis = fx.end.subtract(fx.start);
        if (axis.lengthSqr() < 1.0e-5) axis = new Vec3(0,0,1);
        Vec3 dir = axis.normalize();
        Vec3 right = new Vec3(-dir.z, 0.0, dir.x);
        float fade = 1.0f - fx.life();
        for (int i = -2; i <= 2; i++) {
            Vec3 a = c.add(right.scale(i * 0.48)).add(0.0, i * 0.14, 0.0);
            Vec3 b = a.add(dir.scale((7.0 + Math.abs(i)) * fx.intensity)).add(right.scale(Math.sin(fx.life() * Math.PI) * 3.0));
            ribbon(out, m, a, b, right, 0.12f + 0.05f * fx.intensity, fx, fade * 0.76f, (i + 2) / 4.0f);
        }
    }

    private static void death(VertexConsumer out, Matrix4f m, Vec3 camera, Fx fx) {
        halo(out, m, camera, fx);
        shockwave(out, m, camera, fx);
        rift(out, m, camera, fx);
    }

    private static void ring(VertexConsumer out, Matrix4f m, Vec3 c, float radius, float width, Fx fx, float alpha, float mix) {
        int seg = switch (BossFxBudgetManager.quality()) { case LOW -> 24; case MEDIUM -> 36; case HIGH -> 52; case ULTRA -> 72; };
        Vec3 prevOuter = null, prevInner = null;
        for (int i = 0; i <= seg; i++) {
            double a = Math.PI * 2.0 * i / seg;
            Vec3 dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            Vec3 outer = c.add(dir.scale(radius + width));
            Vec3 inner = c.add(dir.scale(Math.max(0.0, radius - width)));
            if (prevOuter != null) quad(out, m, prevOuter, outer, inner, prevInner, fx, alpha, mix);
            prevOuter = outer; prevInner = inner;
        }
    }

    private static void ribbon(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, Vec3 side, float width, Fx fx, float alpha, float mix) {
        Vec3 off = side.normalize().scale(width);
        quad(out, m, a.subtract(off), b.subtract(off), b.add(off), a.add(off), fx, alpha, mix);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, Fx fx, float alpha, float mix) {
        float r = lerp(fx.profile.primaryR, fx.profile.secondaryR, mix);
        float g = lerp(fx.profile.primaryG, fx.profile.secondaryG, mix);
        float b = lerp(fx.profile.primaryB, fx.profile.secondaryB, mix);
        vertex(out, m, p0, r, g, b, alpha); vertex(out, m, p1, r, g, b, alpha);
        vertex(out, m, p2, r, g, b, alpha); vertex(out, m, p3, r, g, b, alpha);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Vec3 p, float r, float g, float b, float a) {
        out.addVertex(m, (float)p.x, (float)p.y, (float)p.z).setColor(r, g, b, Mth.clamp(a, 0.0f, 1.0f));
    }

    private static Vec3 safeLook(Vec3 look) {
        return look.lengthSqr() < 1.0e-5 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static final class Fx {
        final BossVisualProfile profile;
        final int type;
        final Vec3 start, end;
        final int duration;
        final float intensity;
        final int seed;
        final boolean major;
        int age;
        LightRenderHandle<PointLightData> light;

        Fx(BossVisualProfile profile, int type, Vec3 start, Vec3 end, int duration, float intensity, int seed, boolean major) {
            this.profile = profile; this.type = type; this.start = start; this.end = end;
            this.duration = duration; this.intensity = intensity; this.seed = seed; this.major = major;
        }

        float life() { return Mth.clamp((age + 0.5f) / Math.max(1.0f, duration), 0.0f, 1.0f); }

        void ensureLight() {
            if (!BossFxBudgetManager.reserveLight()) return;
            try {
                PointLightData data = new PointLightData()
                    .setOcclusionEnabled(false);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
                updateLight();
            } catch (RuntimeException ex) {
                BossFxBudgetManager.releaseLight();
                light = null;
            }
        }

        void updateLight() {
            if (light == null) return;
            float t = life();
            float fade = (float)Math.sin(Math.PI * t);
            float pulse = 0.84f + 0.16f * (float)Math.sin((age + seed * 0.01) * 0.55);
            Vec3 p = start.add(end).scale(0.5);
            PointLightData data = light.getLightData();
            float coreMix = major ? 0.55f : 0.22f;
            float r = lerp(profile.primaryR, profile.coreR, coreMix);
            float g = lerp(profile.primaryG, profile.coreG, coreMix);
            float b = lerp(profile.primaryB, profile.coreB, coreMix);
            data.setPosition(p.x, p.y + (type == SHOCKWAVE || type == RIFT ? 0.45 : 0.0), p.z)
                .setColor(r, g, b)
                .setBrightness((major ? 4.0f : 2.5f) * intensity * fade * pulse * BossFxBudgetManager.quality().geometryScale)
                .setRadius((major ? 24.0f : 14.0f) * Math.max(0.4f, intensity) * (0.85f + 0.15f * pulse));
        }

        void free() {
            if (light != null) {
                try { light.free(); } catch (RuntimeException ignored) { }
                light = null;
                BossFxBudgetManager.releaseLight();
            }
        }
    }

    private BossWorldVisualManager() {}
}
