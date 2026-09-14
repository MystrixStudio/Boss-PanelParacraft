package com.bossmystrix.dragon.client.model;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.entity.CrystalBarrageOrbEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class CrystalBarrageOrbModel extends GeoModel<CrystalBarrageOrbEntity> {
    @Override
    public ResourceLocation getModelResource(CrystalBarrageOrbEntity entity) {
        return switch (entity.variant()) {
            case CrystalBarrageOrbEntity.OVERCHARGED -> Bossmystrix.id("geo/entity/crystal_projectile_overcharged.geo.json");
            case CrystalBarrageOrbEntity.HEAVY -> Bossmystrix.id("geo/entity/crystal_projectile_heavy.geo.json");
            default -> Bossmystrix.id("geo/entity/crystal_projectile_normal.geo.json");
        };
    }

    @Override
    public ResourceLocation getTextureResource(CrystalBarrageOrbEntity entity) {
        return entity.variant() == CrystalBarrageOrbEntity.OVERCHARGED
            ? Bossmystrix.id("textures/entity/crystal_construct/crystal_overcharged.png")
            : Bossmystrix.id("textures/entity/crystal_construct/crystal_projectile.png");
    }

    @Override
    public ResourceLocation getAnimationResource(CrystalBarrageOrbEntity entity) {
        return Bossmystrix.id("animations/entity/crystal_construct.animation.json");
    }
}
