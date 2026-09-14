package com.bossmystrix.hydra.client;

import com.bossmystrix.client.bossfx.BossVisualEngine;

import com.bossmystrix.hydra.client.render.HydraGroundCrackRenderer;
import com.bossmystrix.hydra.client.render.HydraCandleWarriorRenderer;
import com.bossmystrix.hydra.client.render.HydraHeadRenderer;
import com.bossmystrix.hydra.client.render.HydraPlayerSlashFxRenderer;
import com.bossmystrix.hydra.client.render.HydraRenderer;
import com.bossmystrix.hydra.client.render.HydraSummonHoleRenderer;
import com.bossmystrix.hydra.client.render.HydraSummonMinionRenderer;
import com.bossmystrix.hydra.entity.HydraOrbProjectile;
import com.bossmystrix.hydra.client.screen.HydraControlScreen;
import com.bossmystrix.hydra.client.particle.HydraBlastWaveParticle;
import com.bossmystrix.hydra.client.particle.HydraFireballParticle;
import com.bossmystrix.hydra.client.particle.HydraSmokeParticle;
import com.bossmystrix.hydra.client.particle.HydraSparkParticle;
import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.registry.ModEntities;
import com.bossmystrix.hydra.registry.ModParticles;
import com.bossmystrix.hydra.registry.ModEffects;
import com.bossmystrix.hydra.network.HydraRoarPayload;
import com.bossmystrix.hydra.network.HydraAttackVfxPayload;
import com.bossmystrix.hydra.network.HydraProjectileVfxPayload;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import com.bossmystrix.hydra.network.HydraControlOpenPayload;
import com.bossmystrix.hydra.network.HydraStunStatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.renderer.entity.NoopRenderer;

/** Client-only renderer/effects bootstrap. */
public final class HydraClientBootstrap {
    public static void init() {
        try {
            EntityRendererRegistry.register(ModEntities.HYDRA, HydraRenderer::new);
            EntityRendererRegistry.register(ModEntities.HYDRA_PART, NoopRenderer::new);
            EntityRendererRegistry.register(ModEntities.SEVERED_HEAD, HydraHeadRenderer::new);
            EntityRendererRegistry.register(ModEntities.GROUND_CRACK, HydraGroundCrackRenderer::new);
            EntityRendererRegistry.register(ModEntities.PLAYER_SLASH_FX, HydraPlayerSlashFxRenderer::new);
            EntityRendererRegistry.register(ModEntities.HYDRA_SUMMON_HOLE, HydraSummonHoleRenderer::new);
            EntityRendererRegistry.register(ModEntities.HYDRA_SUMMON_MINION, HydraSummonMinionRenderer::new);
            EntityRendererRegistry.register(ModEntities.HYDRA_CANDLE_WARRIOR, HydraCandleWarriorRenderer::new);
            EntityRendererRegistry.register(ModEntities.HYDRA_ORB, NoopRenderer::new);
            ParticleFactoryRegistry.getInstance().register(ModParticles.HYDRA_BLASTWAVE, HydraBlastWaveParticle.Provider::new);
            ParticleFactoryRegistry.getInstance().register(ModParticles.HYDRA_FIREBALL, HydraFireballParticle.Provider::new);
            ParticleFactoryRegistry.getInstance().register(ModParticles.HYDRA_SMOKE, HydraSmokeParticle.Provider::new);
            ParticleFactoryRegistry.getInstance().register(ModParticles.HYDRA_SPARK, HydraSparkParticle.Provider::new);
            ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
                if (entity instanceof com.bossmystrix.hydra.entity.HydraEntity hydra) {
                    HydraPresenceLightManager.onEntityLoad(hydra);
                } else if (entity instanceof com.bossmystrix.hydra.entity.HydraSummonMinionEntity
                    || entity instanceof com.bossmystrix.hydra.entity.HydraCandleWarriorEntity) {
                    HydraSummonLightManager.onEntityLoad(entity);
                } else if (entity instanceof HydraOrbProjectile orb) {
                    HydraProjectileVfxManager.onEntityLoad(orb);
                }
            });
            ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
                if (entity instanceof com.bossmystrix.hydra.entity.HydraEntity hydra) {
                    HydraPresenceLightManager.onEntityUnload(hydra);
                } else if (entity instanceof com.bossmystrix.hydra.entity.HydraSummonMinionEntity
                    || entity instanceof com.bossmystrix.hydra.entity.HydraCandleWarriorEntity) {
                    HydraSummonLightManager.onEntityUnload(entity);
                } else if (entity instanceof HydraOrbProjectile orb) {
                    HydraProjectileVfxManager.onEntityUnload(orb, net.minecraft.client.Minecraft.getInstance());
                }
            });
            ClientPlayNetworking.registerGlobalReceiver(HydraRoarPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    CameraShakeManager.triggerGlobalRoar();
                    HydraPostFxManager.triggerRoar();
                    BossVisualEngine.onHydraRoar();
                }));
            ClientPlayNetworking.registerGlobalReceiver(HydraAttackVfxPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    HydraVeilLightManager.trigger(payload);
                    BossVisualEngine.onHydraAttack(context.client(), payload);
                }));
            ClientPlayNetworking.registerGlobalReceiver(HydraProjectileVfxPayload.TYPE, (payload, context) ->
                context.client().execute(() -> HydraProjectileVfxManager.markHydraProjectile(payload.projectileId())));
            ClientPlayNetworking.registerGlobalReceiver(HydraScreenFxPayload.TYPE, (payload, context) ->
                context.client().execute(() -> HydraPostFxManager.trigger(payload)));
            ClientPlayNetworking.registerGlobalReceiver(HydraControlOpenPayload.TYPE, (payload, context) ->
                context.client().setScreen(new HydraControlScreen(payload.hydraId())));
            ClientPlayNetworking.registerGlobalReceiver(HydraStunStatePayload.TYPE, (payload, context) ->
                HydraStunClientManager.applyState(payload));
            // One consolidated client-tick hook for all Hydra state. The previous setup invoked
            // stun input twice per tick (START + END) and registered several independent listeners.
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                // R41: suppress only locomotion inputs during Abyssal Disorientation. Mouse look,
                // attack, use-item, bow/crossbow charge and shield controls remain untouched.
                if (client.player != null && client.player.hasEffect(ModEffects.ABYSSAL_DISORIENTATION)) {
                    var input = client.player.input;
                    input.leftImpulse = 0.0f;
                    input.forwardImpulse = 0.0f;
                    input.up = false;
                    input.down = false;
                    input.left = false;
                    input.right = false;
                    input.jumping = false;
                    input.shiftKeyDown = false;
                }
                HydraStunClientManager.tick(client);
                CameraShakeManager.tick(client);
                HydraPostFxManager.tick(client);
                HydraPresenceLightManager.tick(client);
                HydraSummonLightManager.tick(client);
                HydraVeilLightManager.tick(client);
                HydraProjectileVfxManager.tick(client);
            });
            HudRenderCallback.EVENT.register((graphics, tickCounter) -> HydraBossHud.render(graphics));
            HudRenderCallback.EVENT.register((graphics, tickCounter) -> HydraStunClientManager.renderHud(graphics));
            HydraDiagnostics.info("CLIENT", "Hydra client registered: R41 renderers, custom upper-left boss HUD, Veil Hydra aura/attack lights, capped summon presence lights, Abyssal/Inverted potion VFX that survive F5, native purple Hydra orbs, stun VFX, and normalized SPACE mash HUD.");
        } catch (RuntimeException ex) {
            HydraDiagnostics.error("CLIENT_INIT", "Failed to initialize Hydra client render subsystem", ex, null);
            throw ex;
        }
    }

    private HydraClientBootstrap() {}
}
