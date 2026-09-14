package com.bossmystrix.bomb.client;

import com.bossmystrix.bomb.client.render.BombRenderer;
import com.bossmystrix.bomb.client.vfx.BombExplosionVfxManager;
import com.bossmystrix.bomb.network.BombExplosionVfxPayload;
import com.bossmystrix.bomb.registry.BombEntities;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class BombClientBootstrap {
    public static void init() {
        EntityRendererRegistry.register(BombEntities.BOMB, BombRenderer::new);
        BombExplosionVfxManager.init();
        ClientPlayNetworking.registerGlobalReceiver(BombExplosionVfxPayload.TYPE, (payload, context) ->
            context.client().execute(() -> BombExplosionVfxManager.trigger(context.client(), payload)));
    }

    private BombClientBootstrap() {}
}
