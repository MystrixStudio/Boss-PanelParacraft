package com.bossmystrix.hydra.mixin;

import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Raises vanilla encounter ceilings for MAX_HEALTH and ATTACK_DAMAGE.
 *
 * <p>The Hydra director intentionally supports encounter-scale health values far above 512
 * hearts. LivingEntity#getMaxHealth is final in 1.21.1, so the cleanest compatible route is to
 * relax the sanitizer of the singleton MAX_HEALTH attribute itself. Other attributes keep their
 * vanilla ranges unchanged.</p>
 */
@Mixin(RangedAttribute.class)
public abstract class RangedAttributeMixin {
    private static final double BOSS_MYSTRIX_ENCOUNTER_STAT_CAP = (double) Float.MAX_VALUE / 32.0;

    @Inject(method = "sanitizeValue", at = @At("HEAD"), cancellable = true)
    private void bossmystrix$allowEncounterScaleMaxHealth(double value, CallbackInfoReturnable<Double> cir) {
        if (Attributes.MAX_HEALTH != null && (Object) this == Attributes.MAX_HEALTH.value()) {
            cir.setReturnValue(Math.max(1.0, Math.min(BOSS_MYSTRIX_ENCOUNTER_STAT_CAP, value)));
            return;
        }
        if (Attributes.ATTACK_DAMAGE != null && (Object) this == Attributes.ATTACK_DAMAGE.value()) {
            cir.setReturnValue(Math.max(0.0, Math.min(BOSS_MYSTRIX_ENCOUNTER_STAT_CAP, value)));
        }
    }
}
