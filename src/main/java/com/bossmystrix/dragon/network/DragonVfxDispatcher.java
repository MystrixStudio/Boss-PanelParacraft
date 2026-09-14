package com.bossmystrix.dragon.network;

import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.entity.DragonKind;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Sends one state-change packet; clients animate the Veil light locally afterwards. */
public final class DragonVfxDispatcher {
    public static void attack(AbstractDragonBossEntity dragon, int effectId, int durationTicks, float intensity) {
        if (dragon == null || dragon.level().isClientSide) return;
        int kind = dragon.dragonKind() == DragonKind.THUNDER ? 1 : 0;
        DragonAttackVfxPayload payload = DragonAttackVfxPayload.of(dragon.getId(), kind, effectId, durationTicks, intensity);
        for (ServerPlayer player : PlayerLookup.tracking(dragon)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    /** Position-aware arena telegraph/impact. Sent only to nearby players, not the whole server. */
    public static void arena(AbstractDragonBossEntity dragon, int effectId, int stage, int style,
                             Vec3 center, double radius, int durationTicks, float intensity) {
        if (dragon == null || center == null || dragon.level().isClientSide || !(dragon.level() instanceof ServerLevel level)) return;
        CrystalArenaVfxPayload payload = CrystalArenaVfxPayload.of(
            dragon.getId(), effectId, stage, style,
            center.x, center.y, center.z, radius, durationTicks, intensity
        );
        double maxDistanceSq = 176.0 * 176.0;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(center.x, center.y, center.z) <= maxDistanceSq) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    /** Sends a position-aware Thunder render effect to players near either endpoint. */
    public static void thunder(AbstractDragonBossEntity dragon, int effectId, Vec3 start, Vec3 end,
                               int durationTicks, float intensity, int seed) {
        if (dragon == null || start == null || end == null || dragon.level().isClientSide
            || !(dragon.level() instanceof ServerLevel level)) return;
        ThunderRenderVfxPayload payload = ThunderRenderVfxPayload.of(
            dragon.getId(), effectId, start.x, start.y, start.z, end.x, end.y, end.z,
            durationTicks, intensity, seed);
        double maxDistanceSq = 192.0 * 192.0;
        Vec3 center = start.add(end).scale(0.5);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(center.x, center.y, center.z) <= maxDistanceSq
                || player.distanceToSqr(start.x, start.y, start.z) <= maxDistanceSq
                || player.distanceToSqr(end.x, end.y, end.z) <= maxDistanceSq) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    private DragonVfxDispatcher() {}
}
