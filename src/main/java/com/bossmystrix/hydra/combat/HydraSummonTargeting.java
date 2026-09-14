package com.bossmystrix.hydra.combat;

import com.bossmystrix.hydra.entity.HydraCandleWarriorEntity;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.entity.HydraSummonMinionEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * R35 shared target allocator for every Hydra-owned summon family.
 *
 * <p>Each Minecraft {@link Mob} still has one navigation target at a time, but the encounter as a
 * whole is multi-target: this allocator redistributes Tower Skeleton minions and Candle Warriors
 * across all valid players instead of letting every add collapse onto the nearest player.</p>
 *
 * <p>Distribution is deliberately load-first. Distance and line of sight are only tie-breakers
 * between players that currently have the same number of assigned adds. This keeps multiplayer
 * pressure fair and deterministic while still choosing sensible local targets.</p>
 */
public final class HydraSummonTargeting {
    /** Matches the Hydra's existing anti-camp / pressure envelope. */
    public static final double TARGET_RADIUS = 96.0;

    /** Normal rebalance cadence: 60 ticks = 3 seconds. */
    public static final int REBALANCE_INTERVAL_TICKS = 60;

    /**
     * Soft cap used while there is another player below the cap. If the encounter has more summons
     * than players * 3, the allocator keeps distributing them evenly instead of leaving extras idle.
     */
    public static final int SOFT_MAX_SUMMONS_PER_PLAYER = 3;

    private HydraSummonTargeting() {}

    public static void tick(ServerLevel level, HydraEntity hydra) {
        if (hydra.tickCount % REBALANCE_INTERVAL_TICKS != 0) return;
        rebalance(level, hydra);
    }

    public static void rebalance(ServerLevel level, HydraEntity hydra) {
        if (level == null || hydra == null || !hydra.isAlive()) return;

        List<ServerPlayer> players = validPlayers(level, hydra);
        List<Mob> summons = ownedSummons(level, hydra);
        if (summons.isEmpty()) return;

        if (players.isEmpty()) {
            for (Mob summon : summons) summon.setTarget(null);
            return;
        }

        // Stable order prevents every rebalance from randomly reshuffling all targets.
        summons.sort(Comparator.comparingInt(Entity::getId));
        players.sort(Comparator.comparingInt(Entity::getId));

        Map<UUID, Integer> assigned = new HashMap<>();
        for (ServerPlayer player : players) assigned.put(player.getUUID(), 0);

        for (Mob summon : summons) {
            ServerPlayer target = chooseTarget(summon, players, assigned);
            summon.setTarget(target);
            assigned.merge(target.getUUID(), 1, Integer::sum);
        }
    }

    private static List<ServerPlayer> validPlayers(ServerLevel level, HydraEntity hydra) {
        double maxDistanceSqr = TARGET_RADIUS * TARGET_RADIUS;
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.isCreative()) continue;
            if (player.distanceToSqr(hydra) > maxDistanceSqr) continue;
            players.add(player);
        }
        return players;
    }

    private static List<Mob> ownedSummons(ServerLevel level, HydraEntity hydra) {
        AABB area = hydra.getBoundingBox().inflate(TARGET_RADIUS + 24.0);
        List<Mob> result = new ArrayList<>();

        result.addAll(level.getEntitiesOfClass(HydraSummonMinionEntity.class, area,
            entity -> entity.isAlive() && entity.isOwnedBy(hydra)));
        result.addAll(level.getEntitiesOfClass(HydraCandleWarriorEntity.class, area,
            entity -> entity.isAlive() && entity.isOwnedBy(hydra)));

        return result;
    }

    private static ServerPlayer chooseTarget(Mob summon, List<ServerPlayer> players,
                                             Map<UUID, Integer> assigned) {
        boolean someoneBelowSoftCap = players.stream()
            .anyMatch(player -> assigned.getOrDefault(player.getUUID(), 0) < SOFT_MAX_SUMMONS_PER_PLAYER);

        int minimumLoad = Integer.MAX_VALUE;
        for (ServerPlayer player : players) {
            int load = assigned.getOrDefault(player.getUUID(), 0);
            if (someoneBelowSoftCap && load >= SOFT_MAX_SUMMONS_PER_PLAYER) continue;
            minimumLoad = Math.min(minimumLoad, load);
        }

        // Defensive fallback; this can only happen if the candidate set changes unexpectedly.
        if (minimumLoad == Integer.MAX_VALUE) {
            for (ServerPlayer player : players) {
                minimumLoad = Math.min(minimumLoad, assigned.getOrDefault(player.getUUID(), 0));
            }
        }

        ServerPlayer best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (ServerPlayer player : players) {
            int load = assigned.getOrDefault(player.getUUID(), 0);
            if (someoneBelowSoftCap && load >= SOFT_MAX_SUMMONS_PER_PLAYER) continue;
            if (load != minimumLoad) continue;

            double score = preferenceScore(summon, player);
            if (score < bestScore) {
                bestScore = score;
                best = player;
            }
        }

        return best != null ? best : players.get(0);
    }

    private static double preferenceScore(Mob summon, ServerPlayer player) {
        double distance = Math.sqrt(summon.distanceToSqr(player));
        double score = distance;

        // Preserve a target when the load is already equally balanced, reducing visible target jitter.
        if (summon.getTarget() == player) score -= 6.0;

        if (summon instanceof HydraCandleWarriorEntity) {
            // Candle Warriors are anti-corner pressure. Slightly prefer players outside direct LOS so
            // their navigation keeps hidden/camping players occupied instead of dogpiling the tank.
            if (!summon.hasLineOfSight(player)) score -= 4.0;
        } else {
            // Tower Skeleton melee adds are more readable when they prefer a visible route.
            if (!summon.hasLineOfSight(player)) score += 5.0;
        }

        return score;
    }
}
