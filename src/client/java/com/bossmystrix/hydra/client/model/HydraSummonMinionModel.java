package com.bossmystrix.hydra.client.model;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraSummonMinionEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class HydraSummonMinionModel extends GeoModel<HydraSummonMinionEntity> {
    @Override
    public ResourceLocation getModelResource(HydraSummonMinionEntity entity) {
        return HydraBootstrap.id("geo/entity/hydra_summon_minion.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(HydraSummonMinionEntity entity) {
        return HydraBootstrap.id("textures/entity/hydra_summon_minion.png");
    }

    @Override
    public ResourceLocation getAnimationResource(HydraSummonMinionEntity entity) {
        return HydraBootstrap.id("animations/entity/hydra_summon_minion.animation.json");
    }
}
