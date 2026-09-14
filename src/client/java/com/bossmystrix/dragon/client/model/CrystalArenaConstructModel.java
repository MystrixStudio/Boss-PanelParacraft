package com.bossmystrix.dragon.client.model;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.entity.CrystalArenaConstructEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class CrystalArenaConstructModel extends GeoModel<CrystalArenaConstructEntity> {
    @Override
    public ResourceLocation getModelResource(CrystalArenaConstructEntity entity) {
        return switch (entity.variant()) {
            case CrystalArenaConstructEntity.PILLAR -> Bossmystrix.id("geo/entity/crystal_construct_pillar.geo.json");
            case CrystalArenaConstructEntity.MINE -> Bossmystrix.id("geo/entity/crystal_construct_mine.geo.json");
            case CrystalArenaConstructEntity.OVERCHARGED_CORE -> Bossmystrix.id("geo/entity/crystal_construct_core.geo.json");
            case CrystalArenaConstructEntity.SAFE_BEACON -> Bossmystrix.id("geo/entity/crystal_construct_safe.geo.json");
            default -> Bossmystrix.id("geo/entity/crystal_construct_cluster.geo.json");
        };
    }

    @Override
    public ResourceLocation getTextureResource(CrystalArenaConstructEntity entity) {
        return switch (entity.variant()) {
            case CrystalArenaConstructEntity.SAFE_BEACON -> Bossmystrix.id("textures/entity/crystal_construct/crystal_safe.png");
            case CrystalArenaConstructEntity.OVERCHARGED_CORE -> Bossmystrix.id("textures/entity/crystal_construct/crystal_overcharged.png");
            default -> Bossmystrix.id("textures/entity/crystal_construct/crystal_construct.png");
        };
    }

    @Override
    public ResourceLocation getAnimationResource(CrystalArenaConstructEntity entity) {
        return Bossmystrix.id("animations/entity/crystal_construct.animation.json");
    }
}
