package com.bossmystrix.client.bossfx;

import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import com.bossmystrix.dragon.network.ThunderRenderVfxPayload;
import com.bossmystrix.hydra.network.HydraAttackVfxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

/** Entry point for the shared R86 visual layer. */
public final class BossVisualEngine {
    private static boolean initialized;

    public static void init() {
        if (initialized) return;
        initialized = true;
        BossWorldVisualManager.init();
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> BossPresenceLightManager.onEntityLoad(entity));
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> BossPresenceLightManager.onEntityUnload(entity));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            BossPresenceLightManager.tick(client);
            BossWorldVisualManager.tick(client);
            BossVisualPostFxManager.tick(client);
        });
    }

    public static void onHydraAttack(Minecraft mc, HydraAttackVfxPayload payload) {
        // R87: Hydra keeps its original R85 attack VFX exactly as authored.
        // The shared engine only adds lighting/post-processing; it must NOT inject
        // extra world-space ribbons, beams, shockwaves, rifts, halos or volumes.
        int mode = switch (payload.effectId()) {
            case HydraAttackVfxPayload.DEATH -> 4;
            case HydraAttackVfxPayload.LANDING, HydraAttackVfxPayload.STOMP, HydraAttackVfxPayload.ROAR -> 3;
            case HydraAttackVfxPayload.FLAMETHROWER, HydraAttackVfxPayload.HEAD_BREAK -> 2;
            default -> 1;
        };
        int priority = payload.effectId() == HydraAttackVfxPayload.DEATH ? 120 : mode >= 3 ? 92 : 62;
        BossVisualPostFxManager.trigger(BossVisualProfile.HYDRA, mode, payload.durationTicks(), payload.intensity(), priority);
    }

    public static void onHydraRoar() {
        BossVisualPostFxManager.trigger(BossVisualProfile.HYDRA, 3, 24, 0.92f, 96);
    }

    public static void onDragonAttack(Minecraft mc, DragonAttackVfxPayload payload) {
        BossWorldVisualManager.triggerDragon(mc, payload);
        BossVisualProfile profile = payload.dragonKind() == 1 ? BossVisualProfile.THUNDER : BossVisualProfile.CRYSTAL;
        int mode = switch (payload.effectId()) {
            case DragonAttackVfxPayload.DIVE_IMPACT, DragonAttackVfxPayload.CATACLYSM,
                 DragonAttackVfxPayload.THUNDER_LANDING, DragonAttackVfxPayload.THUNDER_RAGE -> 4;
            case DragonAttackVfxPayload.CRYSTAL_NOVA, DragonAttackVfxPayload.MEGA_STOMP,
                 DragonAttackVfxPayload.THUNDER_BEAM, DragonAttackVfxPayload.THUNDER_REALITY -> 3;
            case DragonAttackVfxPayload.BREATH, DragonAttackVfxPayload.BARRAGE_VOLLEY,
                 DragonAttackVfxPayload.METEOR_STORM, DragonAttackVfxPayload.THUNDER_MULTISHOT -> 2;
            default -> 1;
        };
        BossVisualPostFxManager.trigger(profile, mode, payload.durationTicks(), payload.intensity(), mode >= 4 ? 116 : mode >= 3 ? 88 : 58);
    }

    public static void onCrystalArena(Minecraft mc, CrystalArenaVfxPayload payload) {
        BossWorldVisualManager.triggerCrystalArena(mc, payload);
        int mode = payload.stage() == CrystalArenaVfxPayload.IMPACT ? 3 : 1;
        BossVisualPostFxManager.trigger(BossVisualProfile.CRYSTAL, mode, payload.durationTicks(), payload.intensity(), mode == 3 ? 86 : 48);
    }

    public static void onThunderWorld(ThunderRenderVfxPayload payload) {
        int mode = switch (payload.effectId()) {
            case ThunderRenderVfxPayload.CATACLYSM_CORE, ThunderRenderVfxPayload.NOVA_SPHERE,
                 ThunderRenderVfxPayload.LANDING_IMPACT, ThunderRenderVfxPayload.REALITY_COLLAPSE -> 4;
            case ThunderRenderVfxPayload.BEAM, ThunderRenderVfxPayload.REALITY_WAVE,
                 ThunderRenderVfxPayload.GRAVITY_FIELD, ThunderRenderVfxPayload.THUNDER_WEB -> 3;
            default -> 2;
        };
        BossVisualPostFxManager.trigger(BossVisualProfile.THUNDER, mode, payload.durationTicks(), payload.intensity(), mode >= 4 ? 124 : mode == 3 ? 94 : 68);
    }

    public static void clear() {
        BossPresenceLightManager.clear();
        BossWorldVisualManager.clear();
        BossVisualPostFxManager.clear();
    }

    private BossVisualEngine() {}
}
