package com.bossmystrix.bomb.client.vfx;

import com.bossmystrix.bomb.network.BombExplosionVfxPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Random;

/**
 * One-shot client explosion presentation: expanding shock rings plus local block-fragment debris.
 * No FallingBlockEntity or other server entity is created and no real block is removed.
 */
public final class BombExplosionVfxManager {
    private static final Deque<ExplosionFx> ACTIVE = new ArrayDeque<>();
    private static final int MAX_ACTIVE = 24;

    public static void init() {
        WorldRenderEvents.AFTER_ENTITIES.register(BombExplosionVfxManager::render);
        ClientTickEvents.END_CLIENT_TICK.register(BombExplosionVfxManager::tick);
    }

    public static void trigger(Minecraft client, BombExplosionVfxPayload payload) {
        if (client == null || client.level == null || client.player == null || payload == null) return;
        Vec3 center = new Vec3(payload.x(), payload.y(), payload.z());
        if (client.player.position().distanceToSqr(center) > 192.0 * 192.0) return;

        while (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.pollFirst();
        ACTIVE.addLast(new ExplosionFx(center, payload.radius(), payload.seed(), payload.submerged()));
        // Dry bombs keep the authored fake block-expansion look. Underwater bombs deliberately
        // skip block debris so players never read the VFX as structural destruction.
        if (!payload.submerged()) spawnBlockDebris(client.level, center, payload.radius(), payload.seed());
    }

    private static void spawnBlockDebris(ClientLevel level, Vec3 center, float radius, int seed) {
        Random random = new Random(seed * 31L + 0xB04B5L);
        // Large enough to read as an expanding block shell, but still bounded for weak clients.
        int fragments = 84;
        BlockPos.MutableBlockPos sample = new BlockPos.MutableBlockPos();
        for (int i = 0; i < fragments; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double sampleRadius = 1.0 + random.nextDouble() * Math.min(5.0, radius * 0.42);
            int sx = Mth.floor(center.x + Math.cos(angle) * sampleRadius);
            int sz = Mth.floor(center.z + Math.sin(angle) * sampleRadius);
            int sy = Mth.floor(center.y - 1.0 - random.nextDouble() * 2.0);
            BlockState state = Blocks.AIR.defaultBlockState();
            // Bombs may be deliberately suspended several blocks above the arena. Search downward
            // locally so the debris still copies the actual floor instead of disappearing in air.
            for (int down = 0; down <= 14; down++) {
                sample.set(sx, sy - down, sz);
                state = level.getBlockState(sample);
                if (!state.isAir()) break;
            }
            if (state.isAir()) state = Blocks.STONE.defaultBlockState();

            double vertical = (random.nextDouble() - 0.10) * 0.75;
            double horizontal = 0.34 + random.nextDouble() * 0.72;
            double vx = Math.cos(angle) * horizontal * (0.65 + radius / 24.0);
            double vz = Math.sin(angle) * horizontal * (0.65 + radius / 24.0);
            double px = center.x + (random.nextDouble() - 0.5) * 2.0;
            double py = center.y + (random.nextDouble() - 0.25) * 2.2;
            double pz = center.z + (random.nextDouble() - 0.5) * 2.0;
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), px, py, pz, vx, vertical, vz);
        }
    }

    private static void tick(Minecraft client) {
        if (client.level == null) {
            ACTIVE.clear();
            return;
        }
        Iterator<ExplosionFx> it = ACTIVE.iterator();
        while (it.hasNext()) {
            ExplosionFx fx = it.next();
            if (++fx.age >= fx.duration) it.remove();
        }
    }

    private static void render(WorldRenderContext context) {
        if (ACTIVE.isEmpty() || context.matrixStack() == null || context.consumers() == null) return;
        PoseStack stack = context.matrixStack();
        Matrix4f matrix = stack.last().pose();
        VertexConsumer out = context.consumers().getBuffer(RenderType.lightning());
        Vec3 camera = context.camera().getPosition();

        for (ExplosionFx fx : ACTIVE) {
            float t = fx.age / (float)Math.max(1, fx.duration - 1);
            float fade = 1.0f - t;
            Vec3 c = fx.center.subtract(camera).add(0.0, 0.08, 0.0);
            for (int i = 0; i < 5; i++) {
                float delay = i * 0.075f;
                float local = Mth.clamp((t - delay) / Math.max(0.05f, 1.0f - delay), 0.0f, 1.0f);
                float radius = fx.radius * (0.08f + 0.92f * local);
                float width = (fx.submerged ? 0.34f : 0.24f) + 0.18f * fade;
                float mix = i / 4.0f;
                if (fx.submerged) {
                    // Underwater: cyan/blue pressure front. World-space geometry only; no blocks,
                    // fluids or submarine entities are modified.
                    ring(out, matrix, c.add(0.0, i * 0.035, 0.0), radius, width,
                        0.45f + mix * 0.18f, 0.82f + mix * 0.12f, 1.0f,
                        Math.max(0.0f, fade * (0.72f - i * 0.08f)));
                    if (i < 3) {
                        verticalRingX(out, matrix, c, radius * 0.78f, width * 0.72f,
                            0.58f, 0.90f, 1.0f, Math.max(0.0f, fade * 0.42f));
                        verticalRingZ(out, matrix, c, radius * 0.78f, width * 0.72f,
                            0.40f, 0.72f, 1.0f, Math.max(0.0f, fade * 0.36f));
                    }
                } else {
                    ring(out, matrix, c.add(0.0, i * 0.025, 0.0), radius, width,
                        1.0f, 0.92f - mix * 0.34f, 0.72f - mix * 0.48f,
                        Math.max(0.0f, fade * (0.82f - i * 0.10f)));
                }
            }
        }
    }

    private static void ring(VertexConsumer out, Matrix4f m, Vec3 c, float radius, float width,
                             float r, float g, float b, float a) {
        if (radius <= 0.01f || a <= 0.001f) return;
        int segments = 64;
        float half = width * 0.5f;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            float x0i = (float)(c.x + Math.cos(a0) * Math.max(0.0f, radius - half));
            float z0i = (float)(c.z + Math.sin(a0) * Math.max(0.0f, radius - half));
            float x0o = (float)(c.x + Math.cos(a0) * (radius + half));
            float z0o = (float)(c.z + Math.sin(a0) * (radius + half));
            float x1i = (float)(c.x + Math.cos(a1) * Math.max(0.0f, radius - half));
            float z1i = (float)(c.z + Math.sin(a1) * Math.max(0.0f, radius - half));
            float x1o = (float)(c.x + Math.cos(a1) * (radius + half));
            float z1o = (float)(c.z + Math.sin(a1) * (radius + half));
            float y = (float)c.y;
            vertex(out, m, x0i, y, z0i, r, g, b, a);
            vertex(out, m, x0o, y, z0o, r, g, b, a);
            vertex(out, m, x1o, y, z1o, r, g, b, a);
            vertex(out, m, x1i, y, z1i, r, g, b, a);
        }
    }

    private static void verticalRingX(VertexConsumer out, Matrix4f m, Vec3 c, float radius, float width,
                                      float r, float g, float b, float a) {
        verticalRing(out, m, c, radius, width, r, g, b, a, true);
    }

    private static void verticalRingZ(VertexConsumer out, Matrix4f m, Vec3 c, float radius, float width,
                                      float r, float g, float b, float a) {
        verticalRing(out, m, c, radius, width, r, g, b, a, false);
    }

    private static void verticalRing(VertexConsumer out, Matrix4f m, Vec3 c, float radius, float width,
                                     float r, float g, float b, float a, boolean xPlane) {
        if (radius <= 0.01f || a <= 0.001f) return;
        int segments = 48;
        float half = width * 0.5f;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2.0 * i / segments;
            double a1 = Math.PI * 2.0 * (i + 1) / segments;
            double ri = Math.max(0.0f, radius - half);
            double ro = radius + half;
            float s0i = (float)(Math.cos(a0) * ri), y0i = (float)(c.y + Math.sin(a0) * ri);
            float s0o = (float)(Math.cos(a0) * ro), y0o = (float)(c.y + Math.sin(a0) * ro);
            float s1i = (float)(Math.cos(a1) * ri), y1i = (float)(c.y + Math.sin(a1) * ri);
            float s1o = (float)(Math.cos(a1) * ro), y1o = (float)(c.y + Math.sin(a1) * ro);
            if (xPlane) {
                vertex(out, m, (float)c.x + s0i, y0i, (float)c.z, r,g,b,a);
                vertex(out, m, (float)c.x + s0o, y0o, (float)c.z, r,g,b,a);
                vertex(out, m, (float)c.x + s1o, y1o, (float)c.z, r,g,b,a);
                vertex(out, m, (float)c.x + s1i, y1i, (float)c.z, r,g,b,a);
            } else {
                vertex(out, m, (float)c.x, y0i, (float)c.z + s0i, r,g,b,a);
                vertex(out, m, (float)c.x, y0o, (float)c.z + s0o, r,g,b,a);
                vertex(out, m, (float)c.x, y1o, (float)c.z + s1o, r,g,b,a);
                vertex(out, m, (float)c.x, y1i, (float)c.z + s1i, r,g,b,a);
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f m, float x, float y, float z,
                               float r, float g, float b, float a) {
        out.addVertex(m, x, y, z).setColor(r, g, b, a);
    }

    private static final class ExplosionFx {
        final Vec3 center;
        final float radius;
        final int seed;
        final boolean submerged;
        final int duration = 24;
        int age;

        ExplosionFx(Vec3 center, float radius, int seed, boolean submerged) {
            this.center = center;
            this.radius = radius;
            this.seed = seed;
            this.submerged = submerged;
        }
    }

    private BombExplosionVfxManager() {}
}
