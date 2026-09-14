package com.bossmystrix.hydra.registry;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Damage sources whose mitigation rules are defined by data-pack damage-type tags. */
public final class ModDamageTypes {
    public static final ResourceKey<DamageType> EXPANSIVE_EXPLOSION = ResourceKey.create(
        Registries.DAMAGE_TYPE, HydraBootstrap.id("expansive_explosion"));

    /**
     * Omnidirectional Hydra landing damage. The backing type bypasses shield and hurt cooldown,
     * while intentionally NOT bypassing armor, resistance or enchantment mitigation.
     */
    public static DamageSource expansiveExplosion(Level level, Entity hydra) {
        Holder<DamageType> holder = level.registryAccess()
            .registryOrThrow(Registries.DAMAGE_TYPE)
            .getHolderOrThrow(EXPANSIVE_EXPLOSION);
        return new DamageSource(holder, hydra);
    }

    private ModDamageTypes() {}
}
