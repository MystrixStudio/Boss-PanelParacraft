package com.bossmystrix.hydra.client.model;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraSummonHoleEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class HydraSummonHoleModel extends GeoModel<HydraSummonHoleEntity> {
    @Override
    public ResourceLocation getModelResource(HydraSummonHoleEntity entity) {
        return HydraBootstrap.id("geo/entity/hydra_summon_hole.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(HydraSummonHoleEntity entity) {
        return HydraBootstrap.id("textures/entity/hydra_summon_hole.png");
    }

    @Override
    public ResourceLocation getAnimationResource(HydraSummonHoleEntity entity) {
        return HydraBootstrap.id("animations/entity/hydra_summon_hole.animation.json");
    }
}
