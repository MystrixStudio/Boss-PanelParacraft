package com.bossmystrix.bomb;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.bomb.command.BombCommands;
import com.bossmystrix.bomb.config.BombRuntimeConfigManager;
import com.bossmystrix.tool.registry.ToolItems;
import com.bossmystrix.bomb.network.BombExplosionVfxPayload;
import com.bossmystrix.bomb.registry.BombEntities;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/** Common/server bootstrap for the independent bomb mechanic. */
public final class BombBootstrap {
    public static void init() {
        BombRuntimeConfigManager.init();
        BombEntities.init();
        ToolItems.init();
        PayloadTypeRegistry.playS2C().register(BombExplosionVfxPayload.TYPE, BombExplosionVfxPayload.CODEC);
        BombCommands.register();
        Bossmystrix.LOGGER.info("BossMystrix bomb registered: x3 stationary hitbox, live runtime radius/fuse, bomb placement wand, client debris VFX");
    }

    private BombBootstrap() {}
}
