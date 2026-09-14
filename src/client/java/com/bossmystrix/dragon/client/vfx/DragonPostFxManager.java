package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.post.PostProcessingManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Crystal-only Veil pressure shader. It is deliberately a single-pass distortion/tint effect:
 * no blur, no extra framebuffer chain, and no persistent screen effect after the impact ends.
 */
public final class DragonPostFxManager {
    private static final ResourceLocation PIPELINE = Bossmystrix.id("crystal_pressure_fx");
    private static final int PIPELINE_PRIORITY = 1360;
    private static Active active;
    private static ClientLevel lastLevel;
    private static boolean registered;
    private static int healthCheckTicks;

    public static void trigger(Minecraft minecraft, DragonAttackVfxPayload payload) {
        if (minecraft.level == null || minecraft.player == null || payload == null || payload.dragonKind() != 0) return;
        int mode;
        double maxDistance;
        int priority;
        switch (payload.effectId()) {
            case DragonAttackVfxPayload.FOOTSTEP_WALK, DragonAttackVfxPayload.GROUND_WALK -> {
                mode = 0; maxDistance = 44.0; priority = 20;
            }
            case DragonAttackVfxPayload.FOOTSTEP_SPRINT, DragonAttackVfxPayload.GROUND_SPRINT -> {
                mode = 1; maxDistance = 66.0; priority = 35;
            }
            case DragonAttackVfxPayload.STOMP_BURST -> {
                mode = 2; maxDistance = 74.0; priority = 55;
            }
            case DragonAttackVfxPayload.CHARGE_CONTACT -> {
                mode = 2; maxDistance = 56.0; priority = 70;
            }
            case DragonAttackVfxPayload.DIVE_IMPACT -> {
                mode = 3; maxDistance = 100.0; priority = 100;
            }
            case DragonAttackVfxPayload.PROJECTILE -> {
                mode = 4; maxDistance = 64.0; priority = 18;
            }
            case DragonAttackVfxPayload.BARRAGE_CHARGE -> {
                mode = 5; maxDistance = 120.0; priority = 45;
            }
            case DragonAttackVfxPayload.BARRAGE_VOLLEY -> {
                mode = 5; maxDistance = 132.0; priority = 52;
            }
            case DragonAttackVfxPayload.REPULSION -> {
                mode = 2; maxDistance = 86.0; priority = 76;
            }
            case DragonAttackVfxPayload.METEOR_AFTERSHOCK, DragonAttackVfxPayload.MEGA_STOMP -> {
                mode = 3; maxDistance = 112.0; priority = 88;
            }
            case DragonAttackVfxPayload.METEOR_STORM, DragonAttackVfxPayload.CARPET_BOMB, DragonAttackVfxPayload.SPIRAL_STORM -> {
                mode = 5; maxDistance = 144.0; priority = 64;
            }
            case DragonAttackVfxPayload.CROSSFIRE, DragonAttackVfxPayload.HUNTER_BURST -> {
                mode = 4; maxDistance = 128.0; priority = 58;
            }
            case DragonAttackVfxPayload.CRYSTAL_NOVA -> {
                mode = 3; maxDistance = 108.0; priority = 92;
            }
            case DragonAttackVfxPayload.SKYFALL_BARRAGE, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                 DragonAttackVfxPayload.SECTOR_COLLAPSE, DragonAttackVfxPayload.CLOSING_RING,
                 DragonAttackVfxPayload.FAULT_LINES, DragonAttackVfxPayload.ROTATING_CROSS,
                 DragonAttackVfxPayload.MOVING_WALL, DragonAttackVfxPayload.GRID_EXECUTION,
                 DragonAttackVfxPayload.CRYSTAL_MINES -> {
                mode = 6; maxDistance = 156.0; priority = 72;
            }
            case DragonAttackVfxPayload.CATACLYSM -> {
                mode = 7; maxDistance = 176.0; priority = 120;
            }
            default -> { return; }
        }

        Entity entity = minecraft.level.getEntity(payload.dragonId());
        if (!(entity instanceof AbstractDragonBossEntity dragon) || dragon.isRemoved()) return;
        double distance = minecraft.player.distanceTo(dragon);
        if (distance > maxDistance) return;
        float falloff = Mth.clamp((float)(1.0 - distance / maxDistance), 0.10f, 1.0f);
        // R65 keeps only brief accent FX on screen. Expanding rings were removed from the shader;
        // clamp intensity/duration as a second guard so raids remain readable.
        float strength = Mth.clamp(payload.intensity() * falloff * 0.72f, 0.05f, 1.35f);
        int duration = switch (mode) {
            case 0 -> 5;
            case 1 -> 7;
            case 2 -> 9;
            case 3 -> 12;
            case 4 -> 6;
            case 5 -> 10;
            case 6 -> 11;
            case 7 -> 14;
            default -> 6;
        };
        if (active != null && active.priority > priority && active.alive()) return;
        active = new Active(mode, duration, strength, priority);
        healthCheckTicks = 0;
    }


    /** Position-aware pressure pulse for arena telegraphs/impacts. */
    public static void triggerArena(Minecraft minecraft, CrystalArenaVfxPayload payload) {
        if (minecraft == null || minecraft.level == null || minecraft.player == null || payload == null) return;
        double dx = minecraft.player.getX() - payload.x();
        double dy = minecraft.player.getY() - payload.y();
        double dz = minecraft.player.getZ() - payload.z();
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double maxDistance = Math.max(32.0, Math.min(176.0, payload.radius() * 4.5 + 36.0));
        if (distance > maxDistance) return;
        float falloff = Mth.clamp((float)(1.0 - distance / maxDistance), 0.08f, 1.0f);
        int mode = payload.effectId() == DragonAttackVfxPayload.CATACLYSM ? 7 : 6;
        int priority = payload.stage() == CrystalArenaVfxPayload.IMPACT ? (mode == 7 ? 126 : 86) : (mode == 7 ? 108 : 62);
        float stageScale = payload.stage() == CrystalArenaVfxPayload.IMPACT ? 0.72f : payload.stage() == CrystalArenaVfxPayload.SAFE ? 0.26f : 0.38f;
        float strength = Mth.clamp(payload.intensity() * falloff * stageScale, 0.04f, mode == 7 ? 1.45f : 1.10f);
        int duration = payload.stage() == CrystalArenaVfxPayload.IMPACT ? (mode == 7 ? 14 : 10) : 7;
        if (active != null && active.priority > priority && active.alive()) return;
        active = new Active(mode, duration, strength, priority);
        healthCheckTicks = 0;
    }

    /** Local screen pulse when one physical Barrage orb impacts near the camera. */
    public static void triggerLocalBarrageImpact(int variant, float falloff) {
        float strength = (variant == 2 ? 0.92f : variant == 1 ? 0.54f : 0.24f)
            * Mth.clamp(falloff, 0.10f, 1.0f);
        int duration = variant == 2 ? 9 : variant == 1 ? 7 : 4;
        int priority = variant == 2 ? 84 : variant == 1 ? 48 : 24;
        if (active != null && active.priority > priority && active.alive()) return;
        active = new Active(variant >= 1 ? 2 : 4, duration, strength, priority);
        healthCheckTicks = 0;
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
        if (active == null) {
            removePipeline();
            return;
        }
        if (healthCheckTicks-- <= 0) {
            ensurePipeline();
            healthCheckTicks = 4;
        }
        PostPipeline pipeline = postManager().getPipeline(PIPELINE);
        if (pipeline != null) {
            float phase = active.phase();
            float envelope = envelope(active.mode, phase);
            pipeline.getUniformSafe("Mode").setFloat(active.mode);
            pipeline.getUniformSafe("Phase").setFloat(phase);
            pipeline.getUniformSafe("Strength").setFloat(active.strength * envelope);
        }
        active.age++;
        if (!active.alive()) active = null;
    }

    private static float envelope(int mode, float phase) {
        if (mode == 7) return Mth.clamp(1.30f - phase * 0.86f, 0.18f, 1.30f);
        if (mode == 6) return Mth.clamp(0.95f + 0.18f * Mth.sin(phase * 18.8496f), 0.35f, 1.12f) * Mth.clamp((1.0f - phase) / 0.25f, 0.20f, 1.0f);
        if (mode == 3) return Mth.clamp(1.18f - phase * 0.92f, 0.10f, 1.18f);
        if (mode == 2) return Mth.clamp(1.10f - phase * 0.80f, 0.12f, 1.10f);
        if (mode == 1) {
            float in = Mth.clamp(phase / 0.12f, 0.0f, 1.0f);
            float out = Mth.clamp((1.0f - phase) / 0.32f, 0.0f, 1.0f);
            return Math.min(in, out);
        }
        float in = Mth.clamp(phase / 0.18f, 0.0f, 1.0f);
        float out = Mth.clamp((1.0f - phase) / 0.30f, 0.0f, 1.0f);
        return Math.min(in, out);
    }

    private static PostProcessingManager postManager() {
        return VeilRenderSystem.renderer().getPostProcessingManager();
    }

    private static void ensurePipeline() {
        PostProcessingManager manager = postManager();
        if (!manager.isActive(PIPELINE)) manager.add(PIPELINE_PRIORITY, PIPELINE);
        registered = true;
    }

    private static void removePipeline() {
        if (!registered) return;
        registered = false;
        try {
            postManager().remove(PIPELINE);
        } catch (RuntimeException ignored) {
        }
    }

    private static void clear() {
        active = null;
        healthCheckTicks = 0;
        removePipeline();
    }

    private static final class Active {
        final int mode;
        final int duration;
        final float strength;
        final int priority;
        int age;

        Active(int mode, int duration, float strength, int priority) {
            this.mode = mode;
            this.duration = duration;
            this.strength = strength;
            this.priority = priority;
        }

        boolean alive() { return age < duration; }
        float phase() { return Mth.clamp((age + 0.5f) / Math.max(1.0f, duration), 0.0f, 1.0f); }
    }

    private DragonPostFxManager() {}
}
