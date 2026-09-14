package com.bossmystrix.hydra.registry;

import com.bossmystrix.hydra.HydraBootstrap;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;

/** Custom particles used by the Hydra's infected-purple explosion/shockwave effects. */
public final class ModParticles {
    public static final SimpleParticleType HYDRA_BLASTWAVE = register("hydra_blastwave");
    public static final SimpleParticleType HYDRA_FIREBALL = register("hydra_fireball");
    public static final SimpleParticleType HYDRA_SMOKE = register("hydra_smoke");
    public static final SimpleParticleType HYDRA_SPARK = register("hydra_spark");
    /** Crystal arena telegraph ring. xSpeed=radius, ySpeed=style, zSpeed=lifetime. */
    public static final SimpleParticleType CRYSTAL_TELEGRAPH = register("crystal_telegraph");

    private static SimpleParticleType register(String path) {
        return Registry.register(
            BuiltInRegistries.PARTICLE_TYPE,
            HydraBootstrap.id(path),
            FabricParticleTypes.simple(true)
        );
    }

    /** Forces class loading/registration during common bootstrap. */
    public static void init() {
        // Registration happens in the static field initializers above.
    }

    private ModParticles() {}
}
