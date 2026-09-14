package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import com.bossmystrix.hydra.registry.ModEffects;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.post.PostProcessingManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * Veil-backed Hydra full-screen VFX owner.
 *
 * <p>R40 adds two gameplay-status modes driven directly by synchronized MobEffects:</p>
 * <ul>
 *   <li>5 = Abyssal Disorientation: saturation drain + cold infected vignette.</li>
 *   <li>6 = Inverted Reality: aspect-correct 0..180 degree world rotation.</li>
 * </ul>
 *
 * <p>The potion state is the source of truth. There is no STOP packet, no perspective/F5 check,
 * and no per-frame allocation. As soon as the status effect disappears the shader fades back out
 * and the Veil pipeline is removed when no other Hydra screen effect remains.</p>
 */
public final class HydraPostFxManager {
    private static final ResourceLocation PIPELINE = HydraBootstrap.id("hydra_screen_fx");
    private static final int PIPELINE_PRIORITY = 1350;

    private static Active active;
    private static boolean stunRequested;
    private static ClientLevel lastLevel;
    private static int pipelineHealthCheckTicks;
    private static boolean pipelineRegistered;

    private static int statusMode = -1;
    private static int statusAgeTicks;

    public static void triggerRoar() {
        start(0, 20, 1.0f, 100, false);
    }

    public static void trigger(HydraScreenFxPayload payload) {
        if (payload == null) return;
        switch (payload.effectId()) {
            case HydraScreenFxPayload.EFFECT_IMPACT ->
                start(1, payload.durationTicks(), payload.intensity(), 80, false);
            case HydraScreenFxPayload.EFFECT_CORRUPTION ->
                start(2, payload.durationTicks(), payload.intensity(), 40, false);
            case HydraScreenFxPayload.EFFECT_HEAT ->
                start(4, payload.durationTicks(), payload.intensity(), 55, false);
            default -> {
                // Old/malformed VFX packets fail soft and never spam logs.
            }
        }
    }

    public static void triggerStun() {
        stunRequested = true;
        start(3, 80, 1.10f, 130, true);
    }

    public static void clearStun() {
        stunRequested = false;
        if (active != null && active.mode == 3) active = null;
        pipelineHealthCheckTicks = 0;
    }

    private static void start(int mode, int durationTicks, float intensity, int priority, boolean persistent) {
        int duration = Mth.clamp(durationTicks, 2, 120);
        float clampedIntensity = Mth.clamp(intensity, 0.05f, 1.35f);
        if (active != null && active.priority > priority && active.isAlive()) return;

        active = new Active(mode, duration, clampedIntensity, priority, persistent);
        // Render-state changes remain owned by the consolidated client tick, not packet callbacks.
        pipelineHealthCheckTicks = 0;
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            if (lastLevel != null || active != null || stunRequested || pipelineRegistered || statusMode >= 0) {
                clearAll();
                lastLevel = null;
            }
            return;
        }

        if (lastLevel == null) {
            lastLevel = minecraft.level;
        } else if (lastLevel != minecraft.level) {
            clearAll();
            lastLevel = minecraft.level;
        }

        if (active == null && stunRequested) {
            start(3, 80, 1.10f, 130, true);
        }

        StatusVisual status = resolvePotionVisual(minecraft);
        boolean hasNormalFx = active != null;
        if (status == null && !hasNormalFx) {
            removePipeline();
            return;
        }

        // Veil owns this pipeline independently from Minecraft's perspective/post slot.
        // F5 does not recreate or clear it. Health-check only 5 times/second.
        if (pipelineHealthCheckTicks-- <= 0) {
            ensurePipeline();
            pipelineHealthCheckTicks = 4;
        }

        PostPipeline pipeline = postManager().getPipeline(PIPELINE);
        if (pipeline != null) {
            if (status != null) {
                // Potion effects deliberately outrank transient Hydra screen flashes. Their gameplay
                // state must remain visually stable for the full HUD timer.
                pipeline.getUniformSafe("Mode").setFloat(status.mode);
                pipeline.getUniformSafe("Phase").setFloat(status.phase);
                pipeline.getUniformSafe("Strength").setFloat(status.strength);
            } else if (active != null) {
                float phase = active.phase();
                float strength = active.intensity * envelope(active, phase);
                pipeline.getUniformSafe("Mode").setFloat(active.mode);
                pipeline.getUniformSafe("Phase").setFloat(phase);
                pipeline.getUniformSafe("Strength").setFloat(strength);
            }
        }

        // Transient FX continue aging behind a potion visual rather than pausing and unexpectedly
        // replaying after the potion ends.
        if (active != null) {
            active.elapsedTicks++;
            if (!active.persistent && active.elapsedTicks >= active.totalTicks) active = null;
        }
    }

    private static StatusVisual resolvePotionVisual(Minecraft minecraft) {
        MobEffectInstance inverted = minecraft.player.getEffect(ModEffects.INVERTED_REALITY);
        MobEffectInstance abyssal = minecraft.player.getEffect(ModEffects.ABYSSAL_DISORIENTATION);

        int desiredMode;
        MobEffectInstance instance;
        if (inverted != null) {
            desiredMode = 6;
            instance = inverted;
        } else if (abyssal != null) {
            desiredMode = 5;
            instance = abyssal;
        } else {
            statusMode = -1;
            statusAgeTicks = 0;
            return null;
        }

        if (statusMode != desiredMode) {
            statusMode = desiredMode;
            statusAgeTicks = 0;
            pipelineHealthCheckTicks = 0;
        } else {
            statusAgeTicks++;
        }

        int fadeInTicks = desiredMode == 6 ? 9 : 12;
        int fadeOutTicks = desiredMode == 6 ? 11 : 14;
        float fadeIn = Mth.clamp((statusAgeTicks + 1.0f) / fadeInTicks, 0.0f, 1.0f);
        float fadeOut = Mth.clamp(instance.getDuration() / (float) fadeOutTicks, 0.0f, 1.0f);
        float strength = Math.min(fadeIn, fadeOut);
        float phase = (minecraft.player.tickCount % 120) / 120.0f;
        return new StatusVisual(desiredMode, strength, phase);
    }

    private static float envelope(Active fx, float phase) {
        if (fx.mode == 3) {
            return 0.83f + 0.17f * (float)Math.sin(phase * Math.PI * 2.0);
        }
        if (fx.mode == 1) {
            return Mth.clamp(1.12f - phase * 0.76f, 0.28f, 1.12f);
        }
        if (fx.mode == 0) {
            float fadeIn = Mth.clamp(phase / 0.12f, 0.0f, 1.0f);
            float fadeOut = Mth.clamp((1.0f - phase) / 0.14f, 0.0f, 1.0f);
            return Math.min(fadeIn, fadeOut);
        }
        if (fx.mode == 4) {
            float fadeIn = Mth.clamp(phase / 0.18f, 0.0f, 1.0f);
            float fadeOut = Mth.clamp((1.0f - phase) / 0.28f, 0.0f, 1.0f);
            return Math.min(fadeIn, fadeOut) * 0.78f;
        }
        float fadeIn = Mth.clamp(phase / 0.20f, 0.0f, 1.0f);
        float fadeOut = Mth.clamp((1.0f - phase) / 0.25f, 0.0f, 1.0f);
        return Math.min(fadeIn, fadeOut);
    }

    private static PostProcessingManager postManager() {
        return VeilRenderSystem.renderer().getPostProcessingManager();
    }

    private static void ensurePipeline() {
        PostProcessingManager manager = postManager();
        if (!manager.isActive(PIPELINE)) manager.add(PIPELINE_PRIORITY, PIPELINE);
        pipelineRegistered = true;
    }

    private static void removePipeline() {
        if (!pipelineRegistered) return;
        pipelineRegistered = false;
        try {
            postManager().remove(PIPELINE);
        } catch (RuntimeException ignored) {
            // Renderer may already be rebuilding/shutting down.
        }
    }

    private static void clearAll() {
        active = null;
        stunRequested = false;
        statusMode = -1;
        statusAgeTicks = 0;
        pipelineHealthCheckTicks = 0;
        removePipeline();
    }

    private static final class Active {
        final int mode;
        final int totalTicks;
        final float intensity;
        final int priority;
        final boolean persistent;
        int elapsedTicks;

        Active(int mode, int totalTicks, float intensity, int priority, boolean persistent) {
            this.mode = mode;
            this.totalTicks = totalTicks;
            this.intensity = intensity;
            this.priority = priority;
            this.persistent = persistent;
        }

        boolean isAlive() {
            return persistent || elapsedTicks < totalTicks;
        }

        float phase() {
            if (persistent) {
                return ((elapsedTicks % Math.max(1, totalTicks)) + 0.5f) / Math.max(1.0f, totalTicks);
            }
            return Mth.clamp((elapsedTicks + 0.5f) / Math.max(1.0f, totalTicks), 0.0f, 1.0f);
        }
    }

    private record StatusVisual(int mode, float strength, float phase) {}

    private HydraPostFxManager() {}
}
