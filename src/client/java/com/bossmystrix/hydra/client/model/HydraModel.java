package com.bossmystrix.hydra.client.model;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class HydraModel extends GeoModel<HydraEntity> {
    @Override public ResourceLocation getModelResource(HydraEntity entity) {
        return HydraBootstrap.id("geo/entity/hydra_heads_" + entity.getHeadMask() + ".geo.json");
    }
    @Override public ResourceLocation getTextureResource(HydraEntity entity) {
        return HydraBootstrap.id("textures/entity/hydra.png");
    }
    @Override public ResourceLocation getAnimationResource(HydraEntity entity) {
        return HydraBootstrap.id("animations/entity/hydra.animation.json");
    }
}
