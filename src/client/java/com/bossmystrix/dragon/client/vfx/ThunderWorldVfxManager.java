package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.dragon.network.ThunderRenderVfxPayload;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Random;

/**
 * Particle-free Thunder Dragon world VFX.
 *
 * Uses GPU world geometry (lightning render layer) plus Veil dynamic lights. Beams are multi-ribbon
 * gradients and impacts are expanding concentric shock rings. Nothing here spawns particle sprites.
 */
public final class ThunderWorldVfxManager {
    private static final int MAX_ACTIVE = 256;
    private static final int MAX_LIGHTS = 28;
    private static final double MAX_DISTANCE_SQ = 280.0 * 280.0;
    private static final Deque<Effect> ACTIVE = new ArrayDeque<>();
    private static ClientLevel lastLevel;
    private static int activeLights;

    public static void init() {
        WorldRenderEvents.AFTER_ENTITIES.register(ThunderWorldVfxManager::render);
    }

    public static void trigger(Minecraft minecraft, ThunderRenderVfxPayload payload) {
        if (minecraft == null || minecraft.level == null || minecraft.player == null || payload == null) return;
        Vec3 start = new Vec3(payload.startX(), payload.startY(), payload.startZ());
        Vec3 end = new Vec3(payload.endX(), payload.endY(), payload.endZ());
        Vec3 center = start.add(end).scale(0.5);
        if (minecraft.player.position().distanceToSqr(center) > MAX_DISTANCE_SQ
            && minecraft.player.position().distanceToSqr(start) > MAX_DISTANCE_SQ
            && minecraft.player.position().distanceToSqr(end) > MAX_DISTANCE_SQ) return;

        while (ACTIVE.size() >= MAX_ACTIVE) {
            Effect old = ACTIVE.pollFirst();
            if (old != null) old.free();
        }
        Effect effect = new Effect(payload);
        ACTIVE.addLast(effect);
        effect.ensureLight(minecraft);
        ThunderPostFxManager.trigger(payload.effectId(), payload.durationTicks(), payload.intensity());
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

        Iterator<Effect> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Effect effect = it.next();
            effect.age++;
            if (effect.age >= effect.duration) {
                effect.free();
                it.remove();
                continue;
            }
            effect.updateLight();
        }
    }

    public static void clear() {
        for (Effect effect : ACTIVE) effect.free();
        ACTIVE.clear();
        activeLights = 0;
    }

    private static void render(WorldRenderContext context) {
        if (ACTIVE.isEmpty() || context.matrixStack() == null || context.consumers() == null) return;
        PoseStack poseStack = context.matrixStack();
        Vec3 camera = context.camera().getPosition();
        VertexConsumer consumer = context.consumers().getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();

        for (Effect effect : ACTIVE) {
            switch (effect.effectId) {
                case ThunderRenderVfxPayload.BEAM -> renderBeam(consumer, matrix, camera, effect, 0.42f, true);
                case ThunderRenderVfxPayload.PROJECTILE -> renderProjectile(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.METEOR_WARNING -> renderMeteorWarning(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.METEOR_IMPACT -> renderImpact(consumer, matrix, camera, effect, 8.5f, false);
                case ThunderRenderVfxPayload.LANDING_IMPACT -> renderImpact(consumer, matrix, camera, effect, 30.0f, true);
                case ThunderRenderVfxPayload.PROJECTILE_IMPACT -> renderImpact(consumer, matrix, camera, effect, 4.2f, false);
                case ThunderRenderVfxPayload.REALITY_LIFT -> renderRealityLift(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.REALITY_DROP -> renderRealityDrop(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.RAGE_CORE -> renderRageCore(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.RAGE_PROJECTILE -> renderRageProjectile(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.REALITY_PILLAR -> renderRealityPillar(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.REALITY_COLLAPSE -> renderRealityCollapse(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.ARC_LANCE -> renderArcLance(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.GROUND_GLYPH -> renderGroundGlyph(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.GRAVITY_FIELD -> renderGravityField(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.REALITY_RIFT -> renderRealityRift(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.THUNDER_WEB -> renderThunderWeb(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.ORBITAL_HALO -> renderOrbitalHalo(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.PRISM_CROSS -> renderPrismCross(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.VOID_WALL -> renderVoidWall(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.NOVA_SPHERE -> renderNovaSphere(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.REALITY_WAVE -> renderRealityWave(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.SKY_PRISON -> renderSkyPrison(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.DIMENSION_SHARD -> renderDimensionShard(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.ENERGY_TORNADO -> renderEnergyTornado(consumer, matrix, camera, effect);
                case ThunderRenderVfxPayload.CATACLYSM_CORE -> renderCataclysmCore(consumer, matrix, camera, effect);
                default -> { }
            }
        }
    }

    private static void renderBeam(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx, float baseWidth, boolean wild) {
        Vec3 start = fx.start.subtract(camera);
        Vec3 end = fx.end.subtract(camera);
        Vec3 axis = end.subtract(start);
        double length = axis.length();
        if (length < 0.01) return;
        Vec3 dir = axis.scale(1.0 / length);
        Vec3 up = Math.abs(dir.y) > 0.92 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = dir.cross(up).normalize();
        Vec3 normal = dir.cross(right).normalize();
        int segments = Mth.clamp((int)(length * 1.35), 12, 96);
        float life = fx.life();
        float envelope = Math.min(1.0f, (1.0f - life) * 2.6f);
        float width = baseWidth * fx.intensity * (0.82f + 0.18f * Mth.sin((fx.age + fx.seed * 0.01f) * 0.9f)) * envelope;
        Random random = new Random(fx.seed * 31L + fx.age / 2L);

        Vec3 previous = start;
        for (int i = 1; i <= segments; i++) {
            float t = i / (float)segments;
            Vec3 base = start.add(axis.scale(t));
            double edgeFade = Math.sin(Math.PI * t);
            double jitterScale = (wild ? 0.42 : 0.20) * edgeFade * fx.intensity;
            Vec3 jitter = right.scale((random.nextDouble() - 0.5) * jitterScale)
                .add(normal.scale((random.nextDouble() - 0.5) * jitterScale));
            Vec3 current = i == segments ? end : base.add(jitter);

            float r0 = lerp(0.72f, 0.12f, (i - 1) / (float)segments);
            float g0 = lerp(0.10f, 0.55f, (i - 1) / (float)segments);
            float b0 = 1.0f;
            float r1 = lerp(0.72f, 0.12f, t);
            float g1 = lerp(0.10f, 0.55f, t);
            float b1 = 1.0f;
            float alpha = Math.min(1.0f, 0.80f * fx.intensity * envelope);

            // R87: three-layer lightning cross-section. Outer purple aura + electric body +
            // white/cyan plasma core gives the beam depth instead of reading as a flat line.
            ribbon(out, matrix, previous, current, right.add(normal).normalize(), width * 1.55f,
                0.42f, 0.02f, 0.92f, 0.04f, 0.34f, 1.0f, alpha * 0.16f);
            ribbon(out, matrix, previous, current, right, width, r0, g0, b0, r1, g1, b1, alpha);
            ribbon(out, matrix, previous, current, normal, width * 0.72f, r0, g0, b0, r1, g1, b1, alpha * 0.88f);
            ribbon(out, matrix, previous, current, right, Math.max(0.025f, width * 0.19f),
                0.96f, 0.96f, 1.0f, 0.58f, 0.92f, 1.0f, alpha * 0.96f);
            ribbon(out, matrix, previous, current, normal, Math.max(0.018f, width * 0.13f),
                0.82f, 0.96f, 1.0f, 0.36f, 0.84f, 1.0f, alpha * 0.84f);
            if (wild && (i & 3) == 0) {
                ribbon(out, matrix, previous, current, right.add(normal).normalize(), width * 0.34f,
                    0.95f, 0.78f, 1.0f, 0.25f, 0.72f, 1.0f, alpha * 0.60f);
            }
            previous = current;
        }

        // Source/impact corona. These are world-space geometry, not particles, and make long beams
        // feel anchored to both the dragon and the target instead of simply terminating.
        float corona = Math.max(0.18f, envelope);
        float sourceRadius = 0.85f + width * 2.25f;
        float impactRadius = 1.15f + width * 3.0f;
        orientedRing(out, matrix, start, sourceRadius, Math.max(0.035f, width * 0.10f), right, normal,
            0.92f, 0.10f, 1.0f, 0.04f, 0.72f, 1.0f, corona * 0.68f);
        orientedRing(out, matrix, end, impactRadius, Math.max(0.045f, width * 0.12f), right, normal,
            0.98f, 0.32f, 1.0f, 0.10f, 0.82f, 1.0f, corona * 0.82f);
        orientedRing(out, matrix, end, impactRadius * 1.42f, Math.max(0.025f, width * 0.065f), right, normal,
            0.24f, 0.58f, 1.0f, 0.74f, 0.04f, 1.0f, corona * 0.48f);
        if (wild) {
            Random coronaRandom = new Random(fx.seed * 97L + fx.age / 3L);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * 2.0 * i / 8.0 + fx.age * 0.075 + coronaRandom.nextDouble() * 0.18;
                Vec3 radial = right.scale(Math.cos(a)).add(normal.scale(Math.sin(a))).normalize();
                Vec3 tangent = dir.cross(radial).normalize();
                Vec3 arcEnd = end.add(radial.scale(impactRadius * (1.25 + coronaRandom.nextDouble() * 1.25)))
                    .subtract(dir.scale(coronaRandom.nextDouble() * 0.55));
                ribbon(out, matrix, end, arcEnd, tangent, Math.max(0.025f, width * 0.07f),
                    0.96f, 0.18f, 1.0f, 0.04f, 0.68f, 1.0f, corona * 0.56f);
            }
        }
    }

    private static void renderProjectile(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        float t = Mth.clamp(fx.life(), 0.0f, 1.0f);
        float eased = t * t * (3.0f - 2.0f * t);
        Vec3 axisWorld = fx.end.subtract(fx.start);
        Vec3 headWorld = fx.start.add(axisWorld.scale(eased));
        float tailT = Math.max(0.0f, eased - 0.18f);
        Vec3 tailWorld = fx.start.add(axisWorld.scale(tailT));
        Vec3 head = headWorld.subtract(camera);
        Vec3 tail = tailWorld.subtract(camera);
        Vec3 direction = head.subtract(tail);
        if (direction.lengthSqr() < 1.0e-5) return;
        Vec3 dir = direction.normalize();
        Vec3 basis = Math.abs(dir.y) > 0.90 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        Vec3 right = dir.cross(basis).normalize();
        Vec3 normal = dir.cross(right).normalize();
        float envelope = Math.min(1.0f, (1.0f - t) * 4.0f);
        float width = (0.22f + 0.18f * fx.intensity) * Math.max(0.35f, envelope);

        // R87 projectile = purple outer wake + blue body + white plasma filament.
        ribbon(out, matrix, tail, head, right.add(normal).normalize(), width * 1.85f,
            0.52f, 0.03f, 0.92f, 0.10f, 0.38f, 1.0f, 0.24f * envelope);
        ribbon(out, matrix, tail, head, right, width,
            0.08f, 0.46f, 1.0f, 0.82f, 0.10f, 1.0f, 0.95f);
        ribbon(out, matrix, tail, head, normal, width * 0.72f,
            0.18f, 0.72f, 1.0f, 0.92f, 0.28f, 1.0f, 0.76f);
        ribbon(out, matrix, tail, head, right, Math.max(0.018f, width * 0.20f),
            0.92f, 0.98f, 1.0f, 0.56f, 0.92f, 1.0f, 0.94f);

        float headSize = 0.48f + 0.24f * fx.intensity;
        Vec3 r = right.scale(headSize);
        Vec3 n = normal.scale(headSize);
        ribbon(out, matrix, head.subtract(r), head.add(r), normal, headSize * 0.58f,
            0.88f, 0.24f, 1.0f, 0.06f, 0.72f, 1.0f, 0.98f);
        ribbon(out, matrix, head.subtract(n), head.add(n), right, headSize * 0.58f,
            0.96f, 0.42f, 1.0f, 0.04f, 0.58f, 1.0f, 0.98f);
        float spin = fx.age * 0.17f;
        Vec3 ringU = right.scale(Math.cos(spin)).add(normal.scale(Math.sin(spin))).normalize();
        Vec3 ringV = dir.cross(ringU).normalize();
        orientedRing(out, matrix, head, headSize * 1.35f, Math.max(0.025f, headSize * 0.08f), ringU, ringV,
            0.94f, 0.14f, 1.0f, 0.04f, 0.70f, 1.0f, 0.74f * envelope);
        orientedRing(out, matrix, head, headSize * 1.85f, Math.max(0.018f, headSize * 0.05f), right, normal,
            0.14f, 0.58f, 1.0f, 0.76f, 0.05f, 1.0f, 0.42f * envelope);
    }

    private static void renderMeteorWarning(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        // Actual falling meteor made from world geometry, not a particle sprite. The luminous head
        // travels from the sky endpoint toward the predicted ground impact and leaves a short ribbon trail.
        float t = Mth.clamp(fx.life(), 0.0f, 1.0f);
        float eased = t * t * (3.0f - 2.0f * t);
        Vec3 worldAxis = fx.end.subtract(fx.start);
        Vec3 headWorld = fx.start.add(worldAxis.scale(eased));
        float tailT = Math.max(0.0f, eased - 0.20f);
        Vec3 tailWorld = fx.start.add(worldAxis.scale(tailT));
        Vec3 head = headWorld.subtract(camera);
        Vec3 tail = tailWorld.subtract(camera);
        Vec3 dir = head.subtract(tail);
        if (dir.lengthSqr() > 1.0e-5) {
            dir = dir.normalize();
            Vec3 basis = Math.abs(dir.y) > 0.90 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
            Vec3 right = dir.cross(basis).normalize();
            Vec3 normal = dir.cross(right).normalize();
            float trailWidth = 0.46f + 0.38f * fx.intensity;
            ribbon(out, matrix, tail, head, right, trailWidth,
                0.22f, 0.20f, 1.0f, 0.78f, 0.08f, 1.0f, 0.88f);
            ribbon(out, matrix, tail, head, normal, trailWidth * 0.72f,
                0.06f, 0.62f, 1.0f, 0.92f, 0.30f, 1.0f, 0.70f);
            ribbon(out, matrix, tail, head, right.add(normal).normalize(), trailWidth * 0.42f,
                0.96f, 0.34f, 1.0f, 0.04f, 0.74f, 1.0f, 0.72f);

            float headSize = 1.35f + 0.78f * fx.intensity;
            Vec3 r = right.scale(headSize);
            Vec3 n = normal.scale(headSize);
            ribbon(out, matrix, head.subtract(r), head.add(r), normal, headSize * 0.58f,
                0.84f, 0.20f, 1.0f, 0.08f, 0.72f, 1.0f, 0.96f);
            ribbon(out, matrix, head.subtract(n), head.add(n), right, headSize * 0.58f,
                0.92f, 0.36f, 1.0f, 0.04f, 0.60f, 1.0f, 0.96f);
        }

        Vec3 center = fx.end.subtract(camera);
        float pulse = 0.55f + 0.45f * Math.abs(Mth.sin((fx.age + 1) * 0.75f));
        ring(out, matrix, center, 2.2f + t * 2.8f, 0.10f + pulse * 0.09f,
            0.55f, 0.12f, 1.0f, 0.10f, 0.58f, 1.0f, 0.82f);
    }

    private static void renderImpact(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx, float maxRadius, boolean landing) {
        Vec3 center = fx.end.subtract(camera);
        float t = fx.life();
        float envelope = Math.max(0.0f, 1.0f - t);
        int rings = landing ? 7 : 4;
        for (int i = 0; i < rings; i++) {
            float phase = Mth.clamp(t * 1.35f - i * 0.08f, 0.0f, 1.0f);
            float radius = 1.2f + phase * maxRadius * (0.72f + i * 0.08f);
            float width = (landing ? 0.42f : 0.30f) * envelope * fx.intensity + 0.06f;
            float mix = i / (float)Math.max(1, rings - 1);
            ring(out, matrix, center, radius, width,
                lerp(0.78f, 0.08f, mix), lerp(0.08f, 0.62f, mix), 1.0f,
                0.08f, 0.60f, 1.0f, Math.min(1.0f, envelope * 1.15f));
        }
        // R87: hot inner flash + counter-rotating vertical rings make the impact read as a
        // three-dimensional energy detonation, while the existing ground rings preserve telegraph clarity.
        float hot = Math.min(1.0f, envelope * 1.8f);
        ring(out, matrix, center.add(0.0, 0.11, 0.0), Math.max(0.8f, 2.4f + t * maxRadius * 0.22f),
            0.18f + 0.20f * envelope, 0.98f, 0.92f, 1.0f, 0.22f, 0.82f, 1.0f, hot);
        orientedRing(out, matrix, center.add(0.0, 1.2 + (1.0 - t) * 2.0, 0.0),
            2.2f + t * maxRadius * 0.36f, 0.09f + 0.08f * envelope, new Vec3(1,0,0), new Vec3(0,1,0),
            0.94f, 0.16f, 1.0f, 0.04f, 0.68f, 1.0f, envelope * 0.70f);
        orientedRing(out, matrix, center.add(0.0, 1.2 + (1.0 - t) * 2.0, 0.0),
            2.2f + t * maxRadius * 0.36f, 0.09f + 0.08f * envelope, new Vec3(0,0,1), new Vec3(0,1,0),
            0.18f, 0.62f, 1.0f, 0.84f, 0.06f, 1.0f, envelope * 0.62f);

        // Vertical energy crown gives the impact volume without any particle sprites.
        int spokes = landing ? 24 : 12;
        for (int i = 0; i < spokes; i++) {
            double a = Math.PI * 2.0 * i / spokes + fx.seed * 0.013;
            Vec3 dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            Vec3 a0 = center.add(dir.scale(1.0 + t * 3.0));
            Vec3 a1 = center.add(dir.scale(2.5 + t * maxRadius * 0.55)).add(0.0, (1.0 - t) * (landing ? 12.0 : 4.0), 0.0);
            ribbon(out, matrix, a0, a1, new Vec3(-dir.z, 0.0, dir.x), 0.10f + 0.12f * envelope,
                0.74f, 0.08f, 1.0f, 0.08f, 0.64f, 1.0f, envelope * 0.78f);
        }
    }


    /** Reality distortion: the block platform is physically moved server-side; this draws the field holding it up. */
    private static void renderRealityLift(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 bottom = fx.start.subtract(camera);
        Vec3 top = fx.end.subtract(camera);
        float t = fx.life();
        float pulse = 0.72f + 0.28f * Math.abs(Mth.sin((fx.age + fx.seed * 0.013f) * 0.42f));
        float envelope = Math.min(1.0f, Math.min(t * 4.0f, (1.0f - t) * 4.0f));
        float baseRadius = 3.5f + 1.2f * fx.intensity;
        for (int r = 0; r < 5; r++) {
            float phase = (fx.age * 0.045f + r * 0.19f) % 1.0f;
            float y = (float)(bottom.y + (top.y - bottom.y) * phase);
            float radius = baseRadius * (0.75f + 0.18f * Mth.sin(fx.age * 0.14f + r));
            ring(out, matrix, new Vec3(bottom.x, y, bottom.z), radius, 0.13f + 0.07f * pulse,
                0.72f, 0.06f, 1.0f, 0.05f, 0.68f, 1.0f, envelope * 0.74f);
        }
        int ribs = 16;
        for (int i = 0; i < ribs; i++) {
            double a = Math.PI * 2.0 * i / ribs + fx.age * 0.045 + fx.seed * 0.003;
            Vec3 radial = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            Vec3 tangent = new Vec3(-radial.z, 0.0, radial.x);
            Vec3 a0 = bottom.add(radial.scale(baseRadius));
            Vec3 a1 = top.add(radial.scale(baseRadius * 0.68));
            ribbon(out, matrix, a0, a1, tangent, 0.07f + 0.05f * fx.intensity,
                0.86f, 0.12f, 1.0f, 0.03f, 0.62f, 1.0f, envelope * 0.58f);
        }
    }

    private static void renderRealityDrop(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        renderImpact(out, matrix, camera, fx, 18.0f, true);
        Vec3 center = fx.end.subtract(camera);
        float t = fx.life();
        float envelope = 1.0f - t;
        for (int i = 0; i < 6; i++) {
            float radius = 18.0f * (1.0f - t) * (0.32f + i * 0.11f);
            ring(out, matrix, center.add(0.0, 0.08 + i * 0.04, 0.0), Math.max(0.4f, radius),
                0.08f + envelope * 0.18f, 0.04f, 0.70f, 1.0f, 0.84f, 0.06f, 1.0f, envelope * 0.78f);
        }
    }

    /** Five-second stationary rage field around Thunder. */
    private static void renderRageCore(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 center = fx.start.add(fx.end).scale(0.5).subtract(camera);
        float t = fx.life();
        float fade = Math.min(1.0f, Math.min(t * 5.0f, (1.0f - t) * 5.0f));
        float pulse = 0.78f + 0.22f * Math.abs(Mth.sin(fx.age * 0.52f));
        for (int i = 0; i < 7; i++) {
            float radius = (3.2f + i * 0.72f) * fx.intensity * pulse;
            float y = (i - 3) * 0.58f + Mth.sin(fx.age * 0.16f + i) * 0.42f;
            ring(out, matrix, center.add(0.0, y, 0.0), radius, 0.08f + 0.055f * fx.intensity,
                0.90f, 0.10f, 1.0f, 0.02f, 0.70f, 1.0f, fade * 0.54f);
        }
        int spokes = 20;
        for (int i = 0; i < spokes; i++) {
            double a = Math.PI * 2.0 * i / spokes + fx.age * 0.09;
            Vec3 dir = new Vec3(Math.cos(a), Math.sin(a * 3.0 + fx.age * 0.08) * 0.24, Math.sin(a)).normalize();
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
            ribbon(out, matrix, center.add(dir.scale(1.4)), center.add(dir.scale(8.0 + 3.0 * pulse)), side,
                0.06f + 0.04f * fx.intensity, 0.98f, 0.22f, 1.0f, 0.04f, 0.54f, 1.0f, fade * 0.44f);
        }
    }

    private static void renderRageProjectile(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        renderProjectile(out, matrix, camera, fx);
        float t = Mth.clamp(fx.life(), 0.0f, 1.0f);
        float eased = t * t * (3.0f - 2.0f * t);
        Vec3 head = fx.start.add(fx.end.subtract(fx.start).scale(eased)).subtract(camera);
        float radius = (1.1f + fx.intensity * 0.65f) * Math.max(0.2f, 1.0f - t);
        for (int i = 0; i < 3; i++) {
            ring(out, matrix, head.add(0.0, i * 0.05, 0.0), radius * (0.65f + i * 0.28f),
                0.07f, 0.92f, 0.10f, 1.0f, 0.04f, 0.68f, 1.0f, 0.82f);
        }
    }

    private static void renderRealityPillar(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 top = fx.start.subtract(camera);
        Vec3 bottom = fx.end.subtract(camera);
        Vec3 axis = top.subtract(bottom);
        double height = Math.max(1.0, axis.length());
        float t = fx.life();
        float envelope = Math.min(1.0f, Math.min(t * 6.0f, (1.0f - t) * 4.0f));
        float radius = 1.9f + 0.7f * fx.intensity;
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * 2.0 * i / 10.0 + fx.age * 0.08;
            Vec3 radial = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            Vec3 tangent = new Vec3(-radial.z, 0.0, radial.x);
            Vec3 a0 = bottom.add(radial.scale(radius));
            Vec3 a1 = top.add(radial.scale(radius * 0.35));
            ribbon(out, matrix, a0, a1, tangent, 0.10f + 0.05f * fx.intensity,
                0.88f, 0.08f, 1.0f, 0.03f, 0.72f, 1.0f, envelope * 0.72f);
        }
        int levels = Mth.clamp((int)(height / 5.0), 4, 10);
        for (int i = 0; i <= levels; i++) {
            float f = i / (float)levels;
            Vec3 c = bottom.add(axis.scale(f));
            ring(out, matrix, c, radius * (1.0f - f * 0.42f), 0.08f,
                0.72f, 0.06f, 1.0f, 0.03f, 0.66f, 1.0f, envelope * 0.48f);
        }
    }

    private static void renderRealityCollapse(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        renderImpact(out, matrix, camera, fx, 13.5f, true);
        Vec3 center = fx.end.subtract(camera);
        float t = fx.life();
        float fade = 1.0f - t;
        int shards = 18;
        for (int i = 0; i < shards; i++) {
            double a = Math.PI * 2.0 * i / shards + fx.seed * 0.021;
            Vec3 dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
            Vec3 outer = center.add(dir.scale(13.0 * (1.0 - t * 0.72))).add(0.0, 4.8 * fade, 0.0);
            ribbon(out, matrix, outer, center.add(dir.scale(1.2)), side, 0.08f + 0.08f * fade,
                0.03f, 0.66f, 1.0f, 0.88f, 0.08f, 1.0f, fade * 0.76f);
        }
    }


    /** R83 vertical sky-to-ground lightning lance with a readable impact telegraph. */
    private static void renderArcLance(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        renderBeam(out, matrix, camera, fx, 0.30f, true);
        Vec3 base = fx.end.subtract(camera);
        float t = fx.life();
        float pulse = 0.65f + 0.35f * Math.abs(Mth.sin((fx.age + fx.seed * 0.01f) * 0.72f));
        for (int i = 0; i < 4; i++) {
            ring(out, matrix, base.add(0.0, 0.04 + i * 0.035, 0.0),
                1.4f + i * 0.85f + t * 2.2f, 0.08f + 0.06f * pulse,
                0.86f, 0.08f, 1.0f, 0.02f, 0.66f, 1.0f, 0.82f * (1.0f - t));
        }
    }

    /** Rotating rune/glyph without textures or particles. */
    private static void renderGroundGlyph(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 c = fx.end.subtract(camera);
        float t = fx.life();
        float fade = Math.min(1.0f, Math.min(t * 6.0f, (1.0f - t) * 5.0f));
        float radius = 3.2f + 1.3f * fx.intensity;
        for (int i = 0; i < 4; i++) {
            ring(out, matrix, c.add(0.0, 0.03 + i * 0.018, 0.0), radius * (0.48f + i * 0.18f),
                0.055f + i * 0.012f, 0.74f, 0.05f, 1.0f, 0.02f, 0.68f, 1.0f, fade * 0.78f);
        }
        int spokes = 12;
        for (int i = 0; i < spokes; i++) {
            double a = Math.PI * 2.0 * i / spokes + fx.age * 0.065 + fx.seed * 0.001;
            Vec3 dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
            ribbon(out, matrix, c.add(dir.scale(radius * 0.30)), c.add(dir.scale(radius * 1.12)), side,
                0.045f, 0.96f, 0.18f, 1.0f, 0.04f, 0.62f, 1.0f, fade * 0.62f);
        }
    }

    /** Inverted-gravity volume: stacked horizontal rings plus vertical field lines. */
    private static void renderGravityField(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 c = fx.end.subtract(camera);
        float t = fx.life();
        float envelope = Math.min(1.0f, Math.min(t * 5.0f, (1.0f - t) * 4.0f));
        float radius = 7.0f + 3.5f * fx.intensity;
        for (int i = 0; i < 9; i++) {
            float f = i / 8.0f;
            float y = -1.0f + f * 12.0f + Mth.sin(fx.age * 0.11f + i) * 0.35f;
            float rr = radius * (0.78f + 0.22f * Mth.sin(fx.age * 0.07f + i * 0.8f));
            ring(out, matrix, c.add(0.0, y, 0.0), rr, 0.055f + 0.04f * envelope,
                0.80f, 0.05f, 1.0f, 0.02f, 0.72f, 1.0f, envelope * 0.44f);
        }
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2.0 * i / 16.0 + fx.age * 0.025;
            Vec3 dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
            Vec3 a0 = c.add(dir.scale(radius * 0.92)).add(0.0, -1.0, 0.0);
            Vec3 a1 = c.add(dir.scale(radius * 0.58)).add(0.0, 12.0, 0.0);
            ribbon(out, matrix, a0, a1, side, 0.045f, 0.95f, 0.12f, 1.0f, 0.03f, 0.58f, 1.0f, envelope * 0.42f);
        }
    }

    /** Jagged purple-blue crack from start to end that looks like reality tearing open. */
    private static void renderRealityRift(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 a = fx.start.subtract(camera);
        Vec3 b = fx.end.subtract(camera);
        Vec3 axis = b.subtract(a);
        double len = axis.length();
        if (len < 0.01) return;
        Vec3 dir = axis.normalize();
        Vec3 side = new Vec3(-dir.z, 0.0, dir.x).normalize();
        Random random = new Random(fx.seed * 19L + fx.age / 3L);
        Vec3 prev = a;
        int seg = Mth.clamp((int)(len * 1.6), 10, 72);
        float fade = 1.0f - fx.life();
        for (int i = 1; i <= seg; i++) {
            float f = i / (float)seg;
            Vec3 base = a.add(axis.scale(f));
            double jag = Math.sin(f * Math.PI) * (random.nextDouble() - 0.5) * 1.8 * fx.intensity;
            Vec3 cur = i == seg ? b : base.add(side.scale(jag)).add(0.0, 0.08 + random.nextDouble() * 0.12, 0.0);
            ribbon(out, matrix, prev, cur, new Vec3(0.0, 1.0, 0.0), 0.11f + 0.12f * fade,
                0.88f, 0.08f, 1.0f, 0.02f, 0.66f, 1.0f, fade * 0.92f);
            prev = cur;
        }
    }

    /** Lightning web between two world points with rotating node halos. */
    private static void renderThunderWeb(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        renderBeam(out, matrix, camera, fx, 0.18f, true);
        Vec3 axis = fx.end.subtract(fx.start);
        float fade = Math.min(1.0f, Math.min(fx.life() * 7.0f, (1.0f - fx.life()) * 5.0f));
        for (int i = 1; i <= 4; i++) {
            Vec3 node = fx.start.add(axis.scale(i / 5.0)).subtract(camera);
            float r = 0.65f + 0.18f * i + 0.20f * Mth.sin(fx.age * 0.20f + i);
            orientedRing(out, matrix, node, r, 0.045f, new Vec3(1,0,0), new Vec3(0,1,0),
                0.86f, 0.08f, 1.0f, 0.03f, 0.70f, 1.0f, fade * 0.58f);
        }
    }

    /** Multiple rotating halos around a center, evoking a charged aerial sigil. */
    private static void renderOrbitalHalo(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 c = fx.end.subtract(camera);
        float fade = Math.min(1.0f, Math.min(fx.life() * 5.0f, (1.0f - fx.life()) * 4.0f));
        float r = 6.0f + 3.0f * fx.intensity;
        for (int i = 0; i < 7; i++) {
            float rr = r * (0.48f + i * 0.11f);
            float y = (i - 3) * 0.46f + Mth.sin(fx.age * 0.12f + i) * 0.5f;
            ring(out, matrix, c.add(0.0, y, 0.0), rr, 0.06f,
                0.94f, 0.16f, 1.0f, 0.03f, 0.64f, 1.0f, fade * (0.42f + i * 0.035f));
        }
        orientedRing(out, matrix, c, r * 0.82f, 0.075f, new Vec3(1,0,0), new Vec3(0,1,0),
            0.78f,0.05f,1.0f,0.03f,0.72f,1.0f,fade*0.55f);
        orientedRing(out, matrix, c, r * 0.82f, 0.075f, new Vec3(0,0,1), new Vec3(0,1,0),
            0.78f,0.05f,1.0f,0.03f,0.72f,1.0f,fade*0.55f);
    }

    private static void renderPrismCross(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        renderBeam(out, matrix, camera, fx, 0.22f, true);
        Vec3 c = fx.start.add(fx.end).scale(0.5);
        Vec3 axis = fx.end.subtract(fx.start);
        if (axis.lengthSqr() < 1.0e-5) return;
        Vec3 dir = axis.normalize();
        Vec3 cross = Math.abs(dir.y) > 0.9 ? new Vec3(1,0,0) : dir.cross(new Vec3(0,1,0)).normalize();
        double len = Math.min(34.0, Math.max(8.0, axis.length() * 0.48));
        Effect synthetic = fx.withEndpoints(c.subtract(cross.scale(len)), c.add(cross.scale(len)));
        renderBeam(out, matrix, camera, synthetic, 0.18f, true);
    }

    /** Vertical curtain; used by corridor attacks and dimensional walls. */
    private static void renderVoidWall(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 a = fx.start.subtract(camera);
        Vec3 b = fx.end.subtract(camera);
        Vec3 axis = b.subtract(a);
        double len = axis.length();
        if (len < 0.01) return;
        Vec3 side = axis.normalize();
        Vec3 normal = new Vec3(-side.z, 0.0, side.x).normalize();
        float fade = Math.min(1.0f, Math.min(fx.life() * 6.0f, (1.0f - fx.life()) * 4.0f));
        int strips = Mth.clamp((int)(len / 2.0), 6, 24);
        for (int i = 0; i <= strips; i++) {
            float f = i / (float)strips;
            Vec3 base = a.add(axis.scale(f));
            double h = 10.0 + 5.0 * Math.sin(i * 0.8 + fx.age * 0.09);
            ribbon(out, matrix, base, base.add(0.0, h, 0.0), normal, 0.08f + 0.04f * fx.intensity,
                0.68f, 0.02f, 1.0f, 0.02f, 0.55f, 1.0f, fade * 0.50f);
        }
        ribbon(out, matrix, a.add(0,0.06,0), b.add(0,0.06,0), new Vec3(0,1,0), 0.16f,
            0.98f,0.12f,1.0f,0.03f,0.62f,1.0f,fade*0.82f);
    }

    /** Approximate luminous sphere from three families of great circles + radial lightning. */
    private static void renderNovaSphere(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 c = fx.end.subtract(camera);
        float t = fx.life();
        float envelope = Math.max(0.0f, 1.0f - t);
        float r = (2.0f + t * 16.0f) * (0.72f + 0.22f * fx.intensity);
        orientedRing(out, matrix, c, r, 0.10f, new Vec3(1,0,0), new Vec3(0,0,1), 0.92f,0.12f,1,0.02f,0.68f,1,envelope*0.78f);
        orientedRing(out, matrix, c, r, 0.10f, new Vec3(1,0,0), new Vec3(0,1,0), 0.92f,0.12f,1,0.02f,0.68f,1,envelope*0.72f);
        orientedRing(out, matrix, c, r, 0.10f, new Vec3(0,0,1), new Vec3(0,1,0), 0.92f,0.12f,1,0.02f,0.68f,1,envelope*0.72f);
        for (int i=0;i<18;i++) {
            double a=Math.PI*2*i/18.0 + fx.seed*0.01;
            double y=Math.sin(i*1.73)*0.55;
            Vec3 dir=new Vec3(Math.cos(a),y,Math.sin(a)).normalize();
            Vec3 side=new Vec3(-dir.z,0,dir.x);
            ribbon(out,matrix,c.add(dir.scale(r*0.18)),c.add(dir.scale(r)),side,0.055f,
                0.94f,0.22f,1,0.02f,0.58f,1,envelope*0.56f);
        }
    }

    private static void renderRealityWave(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 c = fx.end.subtract(camera);
        float t = fx.life();
        float fade = 1.0f - t;
        for (int i=0;i<10;i++) {
            float phase=Mth.clamp(t*1.25f-i*0.055f,0,1);
            float r=1.0f+phase*(24.0f+i*1.2f)*fx.intensity*0.65f;
            ring(out,matrix,c.add(0,0.03+i*0.025,0),r,0.055f+fade*0.09f,
                0.84f,0.04f,1,0.02f,0.70f,1,fade*(0.72f-i*0.035f));
        }
    }

    private static void renderSkyPrison(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 c=fx.end.subtract(camera);
        float fade=Math.min(1.0f,Math.min(fx.life()*6.0f,(1.0f-fx.life())*4.0f));
        int pillars=14;
        float radius=8.0f+3.0f*fx.intensity;
        for(int i=0;i<pillars;i++){
            double a=Math.PI*2*i/pillars+fx.age*0.018;
            Vec3 radial=new Vec3(Math.cos(a),0,Math.sin(a));
            Vec3 side=new Vec3(-radial.z,0,radial.x);
            Vec3 base=c.add(radial.scale(radius));
            Vec3 top=base.add(0,18.0+3.0*Math.sin(i+fx.age*0.08),0);
            ribbon(out,matrix,base,top,side,0.09f,0.92f,0.08f,1,0.02f,0.65f,1,fade*0.76f);
        }
        ring(out,matrix,c.add(0,0.05,0),radius,0.12f,0.9f,0.08f,1,0.02f,0.62f,1,fade*0.82f);
        ring(out,matrix,c.add(0,18.0,0),radius*0.72f,0.09f,0.1f,0.55f,1,0.8f,0.08f,1,fade*0.65f);
    }

    private static void renderDimensionShard(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        renderProjectile(out,matrix,camera,fx);
        float t=Mth.clamp(fx.life(),0,1);
        float eased=t*t*(3-2*t);
        Vec3 head=fx.start.add(fx.end.subtract(fx.start).scale(eased)).subtract(camera);
        float fade=Math.max(0.1f,1-t);
        orientedRing(out,matrix,head,0.75f+0.42f*fx.intensity,0.055f,new Vec3(1,0,0),new Vec3(0,1,0),
            0.96f,0.24f,1,0.02f,0.62f,1,fade*0.88f);
        orientedRing(out,matrix,head,0.75f+0.42f*fx.intensity,0.055f,new Vec3(0,0,1),new Vec3(0,1,0),
            0.96f,0.24f,1,0.02f,0.62f,1,fade*0.88f);
    }

    private static void renderEnergyTornado(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 base=fx.end.subtract(camera);
        float fade=Math.min(1.0f,Math.min(fx.life()*5.0f,(1.0f-fx.life())*4.0f));
        int strands=5, seg=48;
        for(int strand=0;strand<strands;strand++){
            Vec3 prev=null;
            for(int i=0;i<=seg;i++){
                float f=i/(float)seg;
                double a=strand*Math.PI*2/strands + f*Math.PI*7 + fx.age*0.10;
                double r=(2.0+f*5.5)*fx.intensity*0.7;
                Vec3 cur=base.add(Math.cos(a)*r,f*22.0,Math.sin(a)*r);
                if(prev!=null){
                    Vec3 tangent=new Vec3(-Math.sin(a),0,Math.cos(a));
                    ribbon(out,matrix,prev,cur,tangent,0.055f+0.025f*fx.intensity,
                        0.9f,0.08f,1,0.02f,0.66f,1,fade*0.56f);
                }
                prev=cur;
            }
        }
    }

    /** Final attack core: dense but still geometric and readable, no particles. */
    private static void renderCataclysmCore(VertexConsumer out, Matrix4f matrix, Vec3 camera, Effect fx) {
        Vec3 c=fx.end.subtract(camera);
        float t=fx.life();
        float fade=Math.min(1.0f,Math.min(t*6.0f,(1.0f-t)*3.0f));
        float pulse=0.78f+0.22f*Math.abs(Mth.sin(fx.age*0.38f));
        for(int i=0;i<12;i++){
            float r=(3.0f+i*1.55f)*pulse*fx.intensity*0.72f;
            float y=(i-5.5f)*0.32f + Mth.sin(fx.age*0.12f+i)*0.48f;
            ring(out,matrix,c.add(0,y,0),r,0.065f+0.025f*fx.intensity,
                0.98f,0.10f,1,0.02f,0.66f,1,fade*(0.52f+i*0.018f));
        }
        orientedRing(out,matrix,c,13.0f*fx.intensity,0.11f,new Vec3(1,0,0),new Vec3(0,1,0),0.92f,0.08f,1,0.02f,0.7f,1,fade*0.66f);
        orientedRing(out,matrix,c,13.0f*fx.intensity,0.11f,new Vec3(0,0,1),new Vec3(0,1,0),0.92f,0.08f,1,0.02f,0.7f,1,fade*0.66f);
        for(int i=0;i<28;i++){
            double a=Math.PI*2*i/28.0+fx.age*0.035;
            Vec3 dir=new Vec3(Math.cos(a),Math.sin(i*1.7)*0.28,Math.sin(a)).normalize();
            Vec3 side=new Vec3(-dir.z,0,dir.x);
            ribbon(out,matrix,c.add(dir.scale(2.0)),c.add(dir.scale(18.0+6.0*pulse)),side,0.05f,
                0.86f,0.06f,1,0.02f,0.58f,1,fade*0.44f);
        }
    }

    private static void orientedRing(VertexConsumer out, Matrix4f matrix, Vec3 center, float radius, float width,
                                     Vec3 u, Vec3 v,
                                     float r0,float g0,float b0,float r1,float g1,float b1,float alpha) {
        Vec3 uu=u.normalize(), vv=v.normalize();
        int segments=Mth.clamp((int)(radius*5.0f),28,112);
        Vec3 prev=center.add(uu.scale(radius));
        for(int i=1;i<=segments;i++){
            double a=Math.PI*2.0*i/segments;
            Vec3 radial=uu.scale(Math.cos(a)).add(vv.scale(Math.sin(a)));
            Vec3 current=center.add(radial.scale(radius));
            Vec3 side=radial.normalize();
            ribbon(out,matrix,prev,current,side,width,r0,g0,b0,r1,g1,b1,alpha);
            prev=current;
        }
    }

    private static void ring(VertexConsumer out, Matrix4f matrix, Vec3 center, float radius, float width,
                             float r0, float g0, float b0, float r1, float g1, float b1, float alpha) {
        int segments = Mth.clamp((int)(radius * 5.0f), 28, 112);
        Vec3 previous = center.add(radius, 0.04, 0.0);
        for (int i = 1; i <= segments; i++) {
            double a = Math.PI * 2.0 * i / segments;
            Vec3 current = center.add(Math.cos(a) * radius, 0.04, Math.sin(a) * radius);
            Vec3 radial = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            ribbon(out, matrix, previous, current, radial, width,
                r0, g0, b0, r1, g1, b1, alpha);
            previous = current;
        }
    }

    private static void ribbon(VertexConsumer out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 side, float width,
                               float ar, float ag, float ab, float br, float bg, float bb, float alpha) {
        Vec3 offset = side.normalize().scale(width);
        Vec3 a1 = a.add(offset), a2 = a.subtract(offset);
        Vec3 b1 = b.add(offset), b2 = b.subtract(offset);
        vertex(out, matrix, a1, ar, ag, ab, alpha);
        vertex(out, matrix, b1, br, bg, bb, alpha);
        vertex(out, matrix, b2, br, bg, bb, alpha);
        vertex(out, matrix, a2, ar, ag, ab, alpha);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 p, float r, float g, float b, float a) {
        out.addVertex(matrix, (float)p.x, (float)p.y, (float)p.z).setColor(r, g, b, a);
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static final class Effect {
        final int effectId;
        final Vec3 start;
        final Vec3 end;
        final int duration;
        final float intensity;
        final int seed;
        int age;
        LightRenderHandle<PointLightData> light;

        Effect(ThunderRenderVfxPayload p) {
            effectId = p.effectId();
            start = new Vec3(p.startX(), p.startY(), p.startZ());
            end = new Vec3(p.endX(), p.endY(), p.endZ());
            duration = p.durationTicks();
            intensity = p.intensity();
            seed = p.seed();
        }

        float life() { return Mth.clamp(age / (float)Math.max(1, duration), 0.0f, 1.0f); }

        Effect withEndpoints(Vec3 syntheticStart, Vec3 syntheticEnd) {
            return new Effect(effectId, syntheticStart, syntheticEnd, duration, intensity, seed, age);
        }

        private Effect(int effectId, Vec3 start, Vec3 end, int duration, float intensity, int seed, int age) {
            this.effectId = effectId;
            this.start = start;
            this.end = end;
            this.duration = duration;
            this.intensity = intensity;
            this.seed = seed;
            this.age = age;
        }

        void ensureLight(Minecraft mc) {
            if (mc.player == null || activeLights >= MAX_LIGHTS) return;
            Vec3 center = start.add(end).scale(0.5);
            if (mc.player.position().distanceToSqr(center) > 120.0 * 120.0) return;
            try {
                float radius = switch (effectId) {
                    case ThunderRenderVfxPayload.LANDING_IMPACT -> 40.0f;
                    case ThunderRenderVfxPayload.METEOR_IMPACT -> 16.0f;
                    case ThunderRenderVfxPayload.PROJECTILE_IMPACT -> 8.0f;
                    case ThunderRenderVfxPayload.BEAM -> 11.0f;
                    case ThunderRenderVfxPayload.REALITY_LIFT -> 18.0f;
                    case ThunderRenderVfxPayload.REALITY_DROP -> 28.0f;
                    case ThunderRenderVfxPayload.RAGE_CORE -> 24.0f;
                    case ThunderRenderVfxPayload.RAGE_PROJECTILE -> 10.0f;
                    case ThunderRenderVfxPayload.REALITY_PILLAR -> 18.0f;
                    case ThunderRenderVfxPayload.REALITY_COLLAPSE -> 22.0f;
                    case ThunderRenderVfxPayload.ARC_LANCE -> 15.0f;
                    case ThunderRenderVfxPayload.GROUND_GLYPH -> 12.0f;
                    case ThunderRenderVfxPayload.GRAVITY_FIELD -> 24.0f;
                    case ThunderRenderVfxPayload.REALITY_RIFT -> 16.0f;
                    case ThunderRenderVfxPayload.THUNDER_WEB -> 14.0f;
                    case ThunderRenderVfxPayload.ORBITAL_HALO -> 22.0f;
                    case ThunderRenderVfxPayload.PRISM_CROSS -> 18.0f;
                    case ThunderRenderVfxPayload.VOID_WALL -> 18.0f;
                    case ThunderRenderVfxPayload.NOVA_SPHERE -> 30.0f;
                    case ThunderRenderVfxPayload.REALITY_WAVE -> 32.0f;
                    case ThunderRenderVfxPayload.SKY_PRISON -> 24.0f;
                    case ThunderRenderVfxPayload.DIMENSION_SHARD -> 11.0f;
                    case ThunderRenderVfxPayload.ENERGY_TORNADO -> 24.0f;
                    case ThunderRenderVfxPayload.CATACLYSM_CORE -> 42.0f;
                    default -> 8.0f;
                };
                PointLightData data = new PointLightData()
                    .setPosition(center.x, center.y, center.z)
                    .setColor(0.34f, 0.18f, 1.0f)
                    .setBrightness(2.4f * intensity)
                    .setRadius(radius)
                    .setOcclusionEnabled(false);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
                activeLights++;
            } catch (RuntimeException ignored) {
                light = null;
            }
        }

        void updateLight() {
            if (light == null || !light.isValid()) return;
            float t = life();
            float pulse = 0.78f + 0.22f * Math.abs(Mth.sin((age + seed * 0.01f) * 0.85f));
            Vec3 center = start.add(end).scale(0.5);
            if (effectId == ThunderRenderVfxPayload.METEOR_WARNING
                || effectId == ThunderRenderVfxPayload.PROJECTILE
                || effectId == ThunderRenderVfxPayload.RAGE_PROJECTILE) {
                float eased = t * t * (3.0f - 2.0f * t);
                center = start.add(end.subtract(start).scale(eased));
            } else if (effectId == ThunderRenderVfxPayload.METEOR_IMPACT
                || effectId == ThunderRenderVfxPayload.LANDING_IMPACT
                || effectId == ThunderRenderVfxPayload.PROJECTILE_IMPACT
                || effectId == ThunderRenderVfxPayload.REALITY_DROP
                || effectId == ThunderRenderVfxPayload.REALITY_COLLAPSE) {
                center = end;
            }
            light.getLightData()
                .setPosition(center.x, center.y, center.z)
                .setColor(lerp(0.62f, 0.08f, t), lerp(0.08f, 0.62f, t), 1.0f)
                .setBrightness(2.8f * intensity * pulse * Math.max(0.18f, 1.0f - t * 0.82f));
        }

        void free() {
            if (light == null) return;
            try { if (light.isValid()) light.free(); } catch (RuntimeException ignored) { }
            light = null;
            if (activeLights > 0) activeLights--;
        }
    }

    private ThunderWorldVfxManager() {}
}
