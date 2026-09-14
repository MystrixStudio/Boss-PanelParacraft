package com.bossmystrix.bomb.client.model;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.bomb.entity.BombEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class BombModel extends GeoModel<BombEntity> {
    @Override
    public ResourceLocation getModelResource(BombEntity entity) {
        return Bossmystrix.id("geo/entity/bomb.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(BombEntity entity) {
        return Bossmystrix.id("textures/entity/bomb/bomb.png");
    }

    @Override
    public ResourceLocation getAnimationResource(BombEntity entity) {
        return Bossmystrix.id("animations/entity/bomb.animation.json");
    }
}
