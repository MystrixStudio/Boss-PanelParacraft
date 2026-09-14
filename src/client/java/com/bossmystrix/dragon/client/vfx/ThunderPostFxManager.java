package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.network.ThunderRenderVfxPayload;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.post.PostProcessingManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Short purple→blue Veil screen shader accent for Thunder energy; world geometry remains primary. */
public final class ThunderPostFxManager {
    private static final ResourceLocation PIPELINE = Bossmystrix.id("thunder_energy_fx");
    private static final int PRIORITY = 1370;
    private static Active active;
    private static ClientLevel lastLevel;
    private static boolean registered;

    public static void trigger(int effectId, int duration, float intensity) {
        int mode = switch (effectId) {
            case ThunderRenderVfxPayload.BEAM, ThunderRenderVfxPayload.PROJECTILE,
                 ThunderRenderVfxPayload.RAGE_PROJECTILE, ThunderRenderVfxPayload.THUNDER_WEB,
                 ThunderRenderVfxPayload.DIMENSION_SHARD, ThunderRenderVfxPayload.PRISM_CROSS -> 0;
            case ThunderRenderVfxPayload.METEOR_WARNING, ThunderRenderVfxPayload.REALITY_LIFT,
                 ThunderRenderVfxPayload.REALITY_PILLAR, ThunderRenderVfxPayload.ARC_LANCE,
                 ThunderRenderVfxPayload.GROUND_GLYPH, ThunderRenderVfxPayload.ORBITAL_HALO,
                 ThunderRenderVfxPayload.SKY_PRISON, ThunderRenderVfxPayload.ENERGY_TORNADO -> 1;
            case ThunderRenderVfxPayload.METEOR_IMPACT, ThunderRenderVfxPayload.PROJECTILE_IMPACT,
                 ThunderRenderVfxPayload.REALITY_RIFT, ThunderRenderVfxPayload.VOID_WALL -> 2;
            case ThunderRenderVfxPayload.LANDING_IMPACT, ThunderRenderVfxPayload.REALITY_DROP,
                 ThunderRenderVfxPayload.REALITY_COLLAPSE, ThunderRenderVfxPayload.RAGE_CORE,
                 ThunderRenderVfxPayload.GRAVITY_FIELD, ThunderRenderVfxPayload.NOVA_SPHERE,
                 ThunderRenderVfxPayload.REALITY_WAVE, ThunderRenderVfxPayload.CATACLYSM_CORE -> 3;
            default -> 0;
        };
        int d = switch (mode) { case 3 -> 18; case 2 -> 12; case 1 -> 8; default -> 6; };
        float strength = Mth.clamp(intensity * (mode == 3 ? 0.66f : mode == 2 ? 0.48f : 0.27f), 0.04f, 1.25f);
        active = new Active(mode, Math.min(Math.max(2, duration), d), strength);
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            clear(); lastLevel = null; return;
        }
        if (lastLevel == null) lastLevel = minecraft.level;
        else if (lastLevel != minecraft.level) { clear(); lastLevel = minecraft.level; }
        if (active == null) { remove(); return; }
        ensure();
        PostPipeline pipeline = manager().getPipeline(PIPELINE);
        if (pipeline != null) {
            float phase = active.age / (float)Math.max(1, active.duration);
            float envelope = active.mode >= 2 ? Math.max(0.0f, 1.0f - phase) : (float)Math.sin(Math.PI * phase);
            pipeline.getUniformSafe("Mode").setFloat(active.mode);
            pipeline.getUniformSafe("Phase").setFloat(phase);
            pipeline.getUniformSafe("Strength").setFloat(active.strength * envelope);
        }
        if (++active.age >= active.duration) active = null;
    }

    private static PostProcessingManager manager() { return VeilRenderSystem.renderer().getPostProcessingManager(); }
    private static void ensure() {
        if (!manager().isActive(PIPELINE)) manager().add(PRIORITY, PIPELINE);
        registered = true;
    }
    private static void remove() {
        if (!registered) return;
        registered = false;
        try { manager().remove(PIPELINE); } catch (RuntimeException ignored) { }
    }
    private static void clear() { active = null; remove(); }
    private static final class Active {
        final int mode, duration; final float strength; int age;
        Active(int mode, int duration, float strength) { this.mode=mode; this.duration=duration; this.strength=strength; }
    }
    private ThunderPostFxManager() {}
}
