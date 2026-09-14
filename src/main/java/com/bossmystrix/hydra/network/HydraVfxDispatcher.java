package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.util.HydraScale;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Server-side event dispatcher. Deliberately contains no ticking state and no VFX logging. */
public final class HydraVfxDispatcher {

    public static void attackNearby(HydraEntity hydra, int effectId, int variant,
                                    int durationTicks, float intensity, double radius) {
        if (!(hydra.level() instanceof ServerLevel)) return;
        HydraAttackVfxPayload payload = HydraAttackVfxPayload.of(
            effectId, hydra.getId(), variant, durationTicks, intensity);
        // Light events go to every client that is actually tracking the Hydra. This is both
        // cheaper than scanning the whole player list and guarantees that all players who can
        // render the boss receive the same Veil attack-light state. The legacy radius argument
        // is retained at call sites for compatibility but no longer hides lights from trackers.
        for (ServerPlayer player : PlayerLookup.tracking(hydra)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    /** One small marker per spawned orb; never repeated while the projectile is flying. */
    public static void projectileSpawn(HydraEntity hydra, int projectileId) {
        if (!(hydra.level() instanceof ServerLevel)) return;
        HydraProjectileVfxPayload payload = new HydraProjectileVfxPayload(projectileId);
        for (ServerPlayer player : PlayerLookup.tracking(hydra)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void screenNearby(HydraEntity hydra, HydraScreenFxPayload payload, double radius) {
        if (!(hydra.level() instanceof ServerLevel level)) return;
        double scaledRadius = HydraScale.distance(radius);
        double radiusSq = scaledRadius * scaledRadius;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            if (player.distanceToSqr(hydra) > radiusSq) continue;
            ServerPlayNetworking.send(player, payload);
        }
    }

    private HydraVfxDispatcher() {}
}
