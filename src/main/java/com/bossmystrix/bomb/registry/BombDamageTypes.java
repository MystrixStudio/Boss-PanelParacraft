package com.bossmystrix.bomb.registry;

import com.bossmystrix.Bossmystrix;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Bomb damage is lethal/totem-compatible while bypassing armor durability through datapack tags. */
public final class BombDamageTypes {
    public static final ResourceKey<DamageType> BOMB_BLAST = ResourceKey.create(
        Registries.DAMAGE_TYPE, Bossmystrix.id("bomb_blast"));

    public static DamageSource blast(Level level, Entity bomb) {
        Holder<DamageType> holder = level.registryAccess()
            .registryOrThrow(Registries.DAMAGE_TYPE)
            .getHolderOrThrow(BOMB_BLAST);
        return new DamageSource(holder, bomb);
    }

    private BombDamageTypes() {}
}
