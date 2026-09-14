package com.bossmystrix.hydra.combat;

import com.bossmystrix.hydra.entity.HydraEntity;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Gameplay layer for Hydra's persistent purple dragon-breath fields.
 *
 * <p>The visible cloud remains a vanilla AreaEffectCloud with DRAGON_BREATH particles. Damage is
 * applied here instead of adding a vanilla HARM potion to the cloud so we can exclude the Hydra
 * and every owned summon. Fields resolve their entity by UUID and only scan their own small AABB
 * every 10 ticks; there is no global world scan.</p>
 */
public final class HydraBreathFieldManager {
    private static final int DAMAGE_INTERVAL_TICKS = 10;
    private static final int MAX_FIELDS_PER_HYDRA = 64;
    private static final float AUTHORED_MAGIC_DAMAGE = 2.0f; // 1 heart at x1, twice per second
    private static final Map<UUID, Field> FIELDS = new HashMap<>();

    public static void register(ServerLevel level, AreaEffectCloud cloud, HydraEntity hydra, float gameplayRadius) {
        if (level == null || cloud == null) return;
        UUID hydraId = hydra == null ? null : hydra.getUUID();
        if (hydraId != null) evictOldestFieldIfNeeded(level, hydraId);

        float visualRadius = Math.max(0.1f, cloud.getRadius());
        float damageRadiusScale = Math.max(0.01f, gameplayRadius) / visualRadius;
        FIELDS.put(cloud.getUUID(), new Field(level.dimension(), hydraId, damageRadiusScale, 0));
    }

    /**
     * R48 safety budget for 80-player raids. Projectile impacts can happen faster than the
     * nine-second cloud lifetime, so a projectile-only cap is insufficient. Keep the newest
     * 64 clouds per Hydra and discard the oldest one when the budget is full.
     */
    private static void evictOldestFieldIfNeeded(ServerLevel level, UUID hydraId) {
        UUID oldestId = null;
        int oldestAge = -1;
        int count = 0;
        for (Map.Entry<UUID, Field> entry : FIELDS.entrySet()) {
            Field field = entry.getValue();
            if (!level.dimension().equals(field.dimension) || !hydraId.equals(field.hydraId)) continue;
            count++;
            if (field.age > oldestAge) {
                oldestAge = field.age;
                oldestId = entry.getKey();
            }
        }
        if (count < MAX_FIELDS_PER_HYDRA || oldestId == null) return;

        Entity oldest = level.getEntity(oldestId);
        if (oldest instanceof AreaEffectCloud) oldest.discard();
        FIELDS.remove(oldestId);
    }

    public static void tick(MinecraftServer server) {
        if (FIELDS.isEmpty()) return;
        Iterator<Map.Entry<UUID, Field>> iterator = FIELDS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Field> entry = iterator.next();
            Field field = entry.getValue();
            ServerLevel level = server.getLevel(field.dimension);
            if (level == null) {
                iterator.remove();
                continue;
            }
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof AreaEffectCloud cloud) || cloud.isRemoved()) {
                iterator.remove();
                continue;
            }

            if (++field.age % DAMAGE_INTERVAL_TICKS != 0) continue;
            HydraEntity hydra = null;
            if (field.hydraId != null) {
                Entity owner = level.getEntity(field.hydraId);
                if (owner instanceof HydraEntity h && !h.isRemoved()) hydra = h;
            }

            float radius = Math.max(0.1f, cloud.getRadius() * field.damageRadiusScale);
            // Query only the gameplay footprint, not the x2 visual AreaEffectCloud bounding box.
            AABB area = new AABB(
                cloud.getX() - radius - 0.5, cloud.getY() - 1.2, cloud.getZ() - radius - 0.5,
                cloud.getX() + radius + 0.5, cloud.getY() + 2.2, cloud.getZ() + radius + 0.5
            );
            final HydraEntity ownerHydra = hydra;
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area, entityVictim ->
                entityVictim.isAlive()
                    && entityVictim != ownerHydra
                    && (ownerHydra == null || (!entityVictim.isAlliedTo(ownerHydra)
                        && !HydraFriendlyFire.isOwnedSummon(entityVictim, ownerHydra))))) {
                double dx = victim.getX() - cloud.getX();
                double dz = victim.getZ() - cloud.getZ();
                if (dx * dx + dz * dz > radius * radius) continue;
                float damage = ownerHydra == null
                    ? AUTHORED_MAGIC_DAMAGE
                    : ownerHydra.scaleDamage(AUTHORED_MAGIC_DAMAGE);
                victim.hurt(level.damageSources().magic(), damage);
            }
        }
    }

    public static void clearAll() {
        FIELDS.clear();
    }

    private static final class Field {
        final ResourceKey<Level> dimension;
        final UUID hydraId;
        final float damageRadiusScale;
        int age;

        Field(ResourceKey<Level> dimension, UUID hydraId, float damageRadiusScale, int age) {
            this.dimension = dimension;
            this.hydraId = hydraId;
            this.damageRadiusScale = damageRadiusScale;
            this.age = age;
        }
    }

    private HydraBreathFieldManager() {}
}
