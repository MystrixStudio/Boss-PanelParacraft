package com.bossmystrix.submarine;

import com.bossmystrix.submarine.command.SubmarineCommands;
import com.bossmystrix.submarine.config.SubmarineSpeedConfigManager;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import com.bossmystrix.submarine.network.SubmarineControlPayload;
import com.bossmystrix.submarine.network.SubmarineStorageOpenPayload;
import com.bossmystrix.submarine.network.SubmarineStorePayload;
import com.bossmystrix.submarine.registry.SubmarineEntities;
import com.bossmystrix.submarine.registry.SubmarineItems;
import com.bossmystrix.submarine.registry.SubmarineSounds;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;

/** Independent common bootstrap for the LittleRoom submarine transport. */
public final class SubmarineBootstrap {
    public static final String MOD_ID = "bossmystrix";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static void init() {
        SubmarineSpeedConfigManager.init();
        SubmarineSounds.init();
        SubmarineEntities.init();
        SubmarineItems.init();

        PayloadTypeRegistry.playC2S().register(SubmarineControlPayload.TYPE, SubmarineControlPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SubmarineStorePayload.TYPE, SubmarineStorePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SubmarineStorageOpenPayload.TYPE, SubmarineStorageOpenPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SubmarineControlPayload.TYPE, (payload, context) -> {
            var player = context.player();
            var entity = player.level().getEntity(payload.submarineId());
            if (!(entity instanceof SubmarineEntity submarine) || submarine.isRemoved()) return;
            if (!SubmarineSpeedConfigManager.isUsageEnabled() || !submarine.isOwner(player)) {
                if (player.getVehicle() == submarine) player.stopRiding();
                return;
            }
            if (!submarine.hasPassenger(player) || player.getVehicle() != submarine) return;

            submarine.applyRiderInput(
                player,
                payload.forward(),
                payload.turn(),
                payload.jump(),
                payload.sneak(),
                payload.pitch()
            );
        });

        ServerPlayNetworking.registerGlobalReceiver(SubmarineStorePayload.TYPE, (payload, context) -> {
            var player = context.player();
            var entity = player.level().getEntity(payload.submarineId());
            if (!(entity instanceof SubmarineEntity submarine) || submarine.isRemoved()) return;
            submarine.storeFor(player);
        });

        SubmarineCommands.register();
    }

    private SubmarineBootstrap() {}
}
