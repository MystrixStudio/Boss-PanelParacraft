package com.bossmystrix.client.bossfx;

import com.bossmystrix.Bossmystrix;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.post.PostProcessingManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Shared selective bloom / exposure / chromatic-accent pass for all bosses.
 * Existing boss-specific post FX are kept; this layer is intentionally short and composable.
 */
public final class BossVisualPostFxManager {
    private static final ResourceLocation PIPELINE = Bossmystrix.id("boss_visual_engine");
    private static final int PRIORITY = 1385;
    private static Active active;
    private static ClientLevel lastLevel;
    private static boolean registered;
    private static int healthCheck;

    public static void trigger(BossVisualProfile profile, int mode, int duration, float intensity, int priority) {
        if (profile == null) return;
        BossVisualQuality q = BossFxBudgetManager.quality();
        if (q == BossVisualQuality.LOW && priority < 70) return;
        float qualityScale = switch (q) {
            case LOW -> 0.48f;
            case MEDIUM -> 0.70f;
            case HIGH -> 0.92f;
            case ULTRA -> 1.08f;
        };
        float strength = Mth.clamp(intensity * qualityScale, 0.04f, 1.35f);
        int ticks = Math.max(3, Math.min(60, duration));
        if (active != null && active.alive() && active.priority > priority) return;
        active = new Active(profile, mode, ticks, strength, priority);
        healthCheck = 0;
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
        BossVisualProfile ambientProfile = BossPresenceLightManager.ambientProfile();
        float ambientStrength = BossPresenceLightManager.ambientStrength();
        if (active == null && (ambientProfile == null || ambientStrength <= 0.001f)) {
            removePipeline();
            return;
        }
        if (healthCheck-- <= 0) {
            ensurePipeline();
            healthCheck = 4;
        }
        PostPipeline pipeline = manager().getPipeline(PIPELINE);
        if (pipeline != null) {
            if (active != null) {
                float phase = active.phase();
                float env = envelope(phase, active.mode);
                pipeline.getUniformSafe("Profile").setFloat(active.profile.shaderId());
                pipeline.getUniformSafe("Mode").setFloat(active.mode);
                pipeline.getUniformSafe("Phase").setFloat(phase);
                pipeline.getUniformSafe("Strength").setFloat(active.strength * env);
            } else {
                float phase = (mc.player.tickCount % 160) / 160.0f;
                pipeline.getUniformSafe("Profile").setFloat(ambientProfile.shaderId());
                pipeline.getUniformSafe("Mode").setFloat(0.0f);
                pipeline.getUniformSafe("Phase").setFloat(phase);
                pipeline.getUniformSafe("Strength").setFloat(ambientStrength);
            }
            pipeline.getUniformSafe("Quality").setFloat(BossFxBudgetManager.quality().ordinal());
        }
        if (active != null) {
            active.age++;
            if (!active.alive()) active = null;
        }
    }

    private static float envelope(float phase, int mode) {
        float in = Mth.clamp(phase / 0.10f, 0.0f, 1.0f);
        float out = Mth.clamp((1.0f - phase) / (mode >= 3 ? 0.34f : 0.22f), 0.0f, 1.0f);
        float pulse = mode >= 2 ? 0.90f + 0.10f * Mth.sin(phase * 25.1327f) : 1.0f;
        return Math.min(in, out) * pulse;
    }

    private static PostProcessingManager manager() {
        return VeilRenderSystem.renderer().getPostProcessingManager();
    }

    private static void ensurePipeline() {
        PostProcessingManager manager = manager();
        if (!manager.isActive(PIPELINE)) manager.add(PRIORITY, PIPELINE);
        registered = true;
    }

    private static void removePipeline() {
        if (!registered) return;
        registered = false;
        try { manager().remove(PIPELINE); } catch (RuntimeException ignored) { }
    }

    public static void clear() {
        active = null;
        healthCheck = 0;
        removePipeline();
    }

    private static final class Active {
        final BossVisualProfile profile;
        final int mode;
        final int duration;
        final float strength;
        final int priority;
        int age;

        Active(BossVisualProfile profile, int mode, int duration, float strength, int priority) {
            this.profile = profile;
            this.mode = mode;
            this.duration = duration;
            this.strength = strength;
            this.priority = priority;
        }

        boolean alive() { return age < duration; }
        float phase() { return Mth.clamp((age + 0.5f) / Math.max(1.0f, duration), 0.0f, 1.0f); }
    }

    private BossVisualPostFxManager() {}
}
