package com.bossmystrix.hydra.registry;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.effect.AbyssalDisorientationEffect;
import com.bossmystrix.hydra.effect.InvertedRealityEffect;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;

/** Custom status effects used by the reusable Hydra roar variants. */
public final class ModEffects {
    public static final Holder<MobEffect> ABYSSAL_DISORIENTATION = Registry.registerForHolder(
        BuiltInRegistries.MOB_EFFECT,
        HydraBootstrap.id("abyssal_disorientation"),
        new AbyssalDisorientationEffect()
    );

    public static final Holder<MobEffect> INVERTED_REALITY = Registry.registerForHolder(
        BuiltInRegistries.MOB_EFFECT,
        HydraBootstrap.id("inverted_reality"),
        new InvertedRealityEffect()
    );

    /** Forces static registration during common bootstrap. */
    public static void init() {
        // no-op
    }

    private ModEffects() {}
}
