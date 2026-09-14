package com.bossmystrix.hydra.mixin;

import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface DisplayAccessor {
    @Invoker("setBillboardConstraints") void hydra$setBillboard(Display.BillboardConstraints value);
    @Invoker("setBrightnessOverride") void hydra$setBrightness(Brightness value);
    @Invoker("setViewRange") void hydra$setViewRange(float value);
    @Invoker("setShadowRadius") void hydra$setShadowRadius(float value);
    @Invoker("setShadowStrength") void hydra$setShadowStrength(float value);
    @Invoker("setPosRotInterpolationDuration") void hydra$setTeleportDuration(int ticks);
    @Invoker("setTransformation") void hydra$setTransformation(Transformation transformation);
}
