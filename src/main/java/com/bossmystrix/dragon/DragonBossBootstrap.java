package com.bossmystrix.dragon;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.config.BossConfigManager;
import com.bossmystrix.dragon.command.DragonBossCommands;
import com.bossmystrix.dragon.control.DragonControlAction;
import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.network.DragonControlActionPayload;
import com.bossmystrix.dragon.network.DragonControlOpenPayload;
import com.bossmystrix.dragon.network.DragonControlStatPayload;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import com.bossmystrix.dragon.network.ThunderRenderVfxPayload;
import com.bossmystrix.dragon.registry.DragonBossEntities;
import com.bossmystrix.dragon.registry.DragonBossSounds;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class DragonBossBootstrap {
    public static final String REVISION = "R99_EXTENDED_Y_DRAGON_RENDER";

    public static void init() {
        DragonBossSounds.init();
        DragonBossEntities.init();
        PayloadTypeRegistry.playS2C().register(DragonControlOpenPayload.TYPE, DragonControlOpenPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(DragonAttackVfxPayload.TYPE, DragonAttackVfxPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(CrystalArenaVfxPayload.TYPE, CrystalArenaVfxPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ThunderRenderVfxPayload.TYPE, ThunderRenderVfxPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(DragonControlActionPayload.TYPE, DragonControlActionPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(DragonControlStatPayload.TYPE, DragonControlStatPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(DragonControlActionPayload.TYPE, (payload, context) -> {
            var player = context.player();
            if (!player.hasPermissions(2)) return;
            var entity = player.level().getEntity(payload.dragonId());
            if (!(entity instanceof AbstractDragonBossEntity dragon) || dragon.isRemoved()) return;
            DragonControlAction action = DragonControlAction.fromNetworkId(payload.actionId());
            if (action != null) dragon.handleAdminAction(player, action);
        });
        ServerPlayNetworking.registerGlobalReceiver(DragonControlStatPayload.TYPE, (payload, context) -> {
            var player = context.player();
            if (!player.hasPermissions(2)) return;
            var entity = player.level().getEntity(payload.dragonId());
            if (!(entity instanceof AbstractDragonBossEntity dragon) || dragon.isRemoved()) return;
            if (!Double.isFinite(payload.value())) return;
            boolean persistent = switch (payload.statId()) {
                case DragonControlStatPayload.MAX_HEALTH -> { dragon.setLiveMaxHealth(payload.value()); yield true; }
                case DragonControlStatPayload.CURRENT_HEALTH -> { dragon.setLiveCurrentHealth(payload.value()); yield false; }
                case DragonControlStatPayload.ATTACK_DAMAGE -> { dragon.setLiveAttackDamage(payload.value()); yield true; }
                case DragonControlStatPayload.FLIGHT_HEIGHT -> { dragon.setLiveFlightHeight(payload.value()); yield true; }
                case DragonControlStatPayload.FLIGHT_SPEED -> { dragon.setLiveFlightSpeed(payload.value()); yield true; }
                case DragonControlStatPayload.ORBIT_RADIUS -> { dragon.setLiveOrbitRadius(payload.value()); yield true; }
                default -> false;
            };
            if (persistent) BossConfigManager.captureDragonStat(dragon.dragonKind(), payload.statId(), dragon);
        });
        DragonBossCommands.register();
        Bossmystrix.LOGGER.info("Dragon boss {} registered: Crystal + Thunder x2, layered flight/attacks and particle-free Thunder VFX", REVISION);
    }

    private DragonBossBootstrap() {}
}
