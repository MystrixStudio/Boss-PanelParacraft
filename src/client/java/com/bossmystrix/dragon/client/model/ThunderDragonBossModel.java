package com.bossmystrix.dragon.client.model;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.entity.ThunderDragonBossEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class ThunderDragonBossModel extends GeoModel<ThunderDragonBossEntity> {
    @Override public ResourceLocation getModelResource(ThunderDragonBossEntity entity) {
        return Bossmystrix.id("geo/entity/thunder_3.geo.json");
    }
    @Override public ResourceLocation getTextureResource(ThunderDragonBossEntity entity) {
        return Bossmystrix.id("textures/entity/dragon/thunder_3_tamed.png");
    }
    @Override public ResourceLocation getAnimationResource(ThunderDragonBossEntity entity) {
        return Bossmystrix.id("animations/entity/thunder_3.animation.json");
    }
}
