package com.bossmystrix.dragon.client;

import com.bossmystrix.client.bossfx.BossVisualEngine;

import com.bossmystrix.dragon.client.render.CrystalDragonBossRenderer;
import com.bossmystrix.dragon.client.render.ThunderDragonBossRenderer;
import com.bossmystrix.dragon.client.render.CrystalBarrageOrbRenderer;
import com.bossmystrix.dragon.client.render.CrystalArenaConstructRenderer;
import com.bossmystrix.dragon.client.screen.DragonControlScreen;
import com.bossmystrix.dragon.client.vfx.DragonVeilVfxManager;
import com.bossmystrix.dragon.client.vfx.DragonCameraShakeManager;
import com.bossmystrix.dragon.client.vfx.DragonPostFxManager;
import com.bossmystrix.dragon.client.vfx.CrystalBarrageVfxManager;
import com.bossmystrix.dragon.client.vfx.CrystalArenaVfxManager;
import com.bossmystrix.dragon.client.vfx.CrystalConstructLightManager;
import com.bossmystrix.dragon.client.vfx.ThunderWorldVfxManager;
import com.bossmystrix.dragon.client.vfx.ThunderPostFxManager;
import com.bossmystrix.dragon.client.particle.CrystalTelegraphParticle;
import com.bossmystrix.dragon.entity.CrystalBarrageOrbEntity;
import com.bossmystrix.dragon.entity.CrystalArenaConstructEntity;
import com.bossmystrix.dragon.network.DragonControlOpenPayload;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import com.bossmystrix.dragon.network.ThunderRenderVfxPayload;
import com.bossmystrix.hydra.registry.ModParticles;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import com.bossmystrix.dragon.registry.DragonBossEntities;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class DragonBossClientBootstrap {
    public static void init() {
        EntityRendererRegistry.register(DragonBossEntities.CRYSTAL_DRAGON, CrystalDragonBossRenderer::new);
        EntityRendererRegistry.register(DragonBossEntities.THUNDER_DRAGON, ThunderDragonBossRenderer::new);
        EntityRendererRegistry.register(DragonBossEntities.CRYSTAL_BARRAGE_ORB, CrystalBarrageOrbRenderer::new);
        EntityRendererRegistry.register(DragonBossEntities.CRYSTAL_ARENA_CONSTRUCT, CrystalArenaConstructRenderer::new);
        ParticleFactoryRegistry.getInstance().register(ModParticles.CRYSTAL_TELEGRAPH, CrystalTelegraphParticle.Provider::new);
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof CrystalBarrageOrbEntity orb) CrystalBarrageVfxManager.onEntityLoad(orb);
            if (entity instanceof CrystalArenaConstructEntity construct) CrystalConstructLightManager.onEntityLoad(construct);
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof CrystalBarrageOrbEntity orb) CrystalBarrageVfxManager.onEntityUnload(orb, net.minecraft.client.Minecraft.getInstance());
            if (entity instanceof CrystalArenaConstructEntity construct) CrystalConstructLightManager.onEntityUnload(construct);
        });
        ClientPlayNetworking.registerGlobalReceiver(DragonControlOpenPayload.TYPE, (payload, context) ->
            context.client().setScreen(new DragonControlScreen(payload.dragonId())));
        ClientPlayNetworking.registerGlobalReceiver(DragonAttackVfxPayload.TYPE, (payload, context) ->
            context.client().execute(() -> {
                DragonVeilVfxManager.trigger(payload);
                DragonCameraShakeManager.trigger(context.client(), payload);
                DragonPostFxManager.trigger(context.client(), payload);
                BossVisualEngine.onDragonAttack(context.client(), payload);
            }));
        ClientPlayNetworking.registerGlobalReceiver(CrystalArenaVfxPayload.TYPE, (payload, context) ->
            context.client().execute(() -> {
                CrystalArenaVfxManager.trigger(context.client(), payload);
                BossVisualEngine.onCrystalArena(context.client(), payload);
            }));
        ClientPlayNetworking.registerGlobalReceiver(ThunderRenderVfxPayload.TYPE, (payload, context) ->
            context.client().execute(() -> {
                ThunderWorldVfxManager.trigger(context.client(), payload);
                BossVisualEngine.onThunderWorld(payload);
            }));
        ThunderWorldVfxManager.init();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            DragonVeilVfxManager.tick(client);
            DragonCameraShakeManager.tick(client);
            DragonPostFxManager.tick(client);
            CrystalBarrageVfxManager.tick(client);
            CrystalArenaVfxManager.tick(client);
            CrystalConstructLightManager.tick(client);
            ThunderWorldVfxManager.tick(client);
            ThunderPostFxManager.tick(client);
        });
    }

    private DragonBossClientBootstrap() {}
}
