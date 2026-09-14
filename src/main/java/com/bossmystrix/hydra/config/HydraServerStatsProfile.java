package com.bossmystrix.hydra.config;

import com.bossmystrix.config.BossConfigManager;
import com.bossmystrix.hydra.entity.HydraEntity;
import net.minecraft.server.MinecraftServer;

/**
 * Compatibility facade retained for the existing Hydra panel code.
 * R91 moved the persistent defaults from hydra_stats.properties to config/bossmystrix/bosses/hydra.json.
 */
public final class HydraServerStatsProfile {
    public static void applyToFreshSpawn(MinecraftServer server, HydraEntity hydra) {
        BossConfigManager.applyToHydra(hydra);
    }

    public static void capturePersistentStat(MinecraftServer server, int statId, HydraEntity hydra) {
        BossConfigManager.captureHydraStat(statId, hydra);
    }

    public static void clear(MinecraftServer server) {
        // Global JSON config is process-wide and immutable until explicit /bossmystrix config reload.
    }

    private HydraServerStatsProfile() {}
}
