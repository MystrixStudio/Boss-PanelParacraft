package com.bossmystrix.hydra.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Marker/effect-side prediction for Hydra's Abyssal Disorientation.
 *
 * <p>The authoritative X/Z lock, ascent cap, effect-removal transition and slam impact are owned
 * by HydraAbyssalSlamManager on the logical server. This small vertical interpolation remains here
 * so the client sees smooth levitation between server corrections without disabling attack/use
 * inputs.</p>
 */
public final class AbyssalDisorientationEffect extends MobEffect {
    public AbyssalDisorientationEffect() {
        super(MobEffectCategory.HARMFUL, 0x5668A8);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity.level().isClientSide) {
            Vec3 velocity = entity.getDeltaMovement();
            double targetY = 0.12D + 0.02D * Math.max(0, amplifier);
            double nextY = velocity.y + (targetY - velocity.y) * 0.18D;
            entity.setDeltaMovement(velocity.x, nextY, velocity.z);
        }
        entity.resetFallDistance();
        return true;
    }
}
