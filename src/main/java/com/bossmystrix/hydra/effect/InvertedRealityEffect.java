package com.bossmystrix.hydra.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** Marker MobEffect. The upside-down world transform is rendered client-side through Veil. */
public final class InvertedRealityEffect extends MobEffect {
    public InvertedRealityEffect() {
        super(MobEffectCategory.HARMFUL, 0xA137D8);
    }
}
