package com.bossmystrix.hydra.mixin;

import com.bossmystrix.hydra.client.CameraShakeManager;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup", at = @At("RETURN"))
    private void hydra$applyShake(BlockGetter level, Entity focusedEntity, boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
        Camera camera = (Camera)(Object)this;
        float[] shake = CameraShakeManager.sample(camera.getPosition(), partialTick);
        if (shake[0] != 0 || shake[1] != 0)
            setRotation(camera.getYRot() + shake[0], camera.getXRot() + shake[1]);
    }
}
