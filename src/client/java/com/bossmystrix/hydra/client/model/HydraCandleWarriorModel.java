package com.bossmystrix.hydra.client.model;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraCandleWarriorEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class HydraCandleWarriorModel extends GeoModel<HydraCandleWarriorEntity> {
    @Override
    public ResourceLocation getModelResource(HydraCandleWarriorEntity entity) {
        return HydraBootstrap.id("geo/entity/hydra_candle_warrior.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(HydraCandleWarriorEntity entity) {
        return HydraBootstrap.id("textures/entity/hydra_candle_warrior.png");
    }

    @Override
    public ResourceLocation getAnimationResource(HydraCandleWarriorEntity entity) {
        return HydraBootstrap.id("animations/entity/hydra_candle_warrior.animation.json");
    }
}
