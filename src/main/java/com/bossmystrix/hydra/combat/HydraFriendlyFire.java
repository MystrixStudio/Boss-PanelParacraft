package com.bossmystrix.hydra.combat;

import com.bossmystrix.hydra.entity.HydraCandleWarriorEntity;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.entity.HydraPartEntity;
import com.bossmystrix.hydra.entity.HydraSummonMinionEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

import java.util.UUID;

/** Shared R34 rules preventing a Hydra from damaging or knocking around its own summons. */
public final class HydraFriendlyFire {
    public static boolean isOwnedSummon(Entity entity, HydraEntity hydra) {
        if (entity == null || hydra == null) return false;
        if (entity instanceof HydraSummonMinionEntity minion) return minion.isOwnedBy(hydra);
        if (entity instanceof HydraCandleWarriorEntity candle) return candle.isOwnedBy(hydra);
        return false;
    }

    public static boolean isDamageFromOwner(DamageSource source, UUID ownerId) {
        if (source == null || ownerId == null) return false;
        return belongsToOwner(source.getEntity(), ownerId) || belongsToOwner(source.getDirectEntity(), ownerId);
    }

    private static boolean belongsToOwner(Entity entity, UUID ownerId) {
        if (entity == null) return false;
        if (entity instanceof HydraEntity hydra) return ownerId.equals(hydra.getUUID());
        if (entity instanceof HydraPartEntity part) {
            HydraEntity hydra = part.parentHydra();
            return hydra != null && ownerId.equals(hydra.getUUID());
        }
        if (entity instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            return owner instanceof HydraEntity hydra && ownerId.equals(hydra.getUUID());
        }
        return false;
    }

    private HydraFriendlyFire() {}
}
