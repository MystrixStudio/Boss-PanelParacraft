package com.bossmystrix.hydra.client.model;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraPlayerSlashFxEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class HydraPlayerSlashFxModel extends GeoModel<HydraPlayerSlashFxEntity> {
    @Override
    public ResourceLocation getModelResource(HydraPlayerSlashFxEntity entity) {
        return HydraBootstrap.id("geo/entity/hydra_player_slash_fx.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(HydraPlayerSlashFxEntity entity) {
        return HydraBootstrap.id("textures/entity/hydra_player_slash_fx.png");
    }

    @Override
    public ResourceLocation getAnimationResource(HydraPlayerSlashFxEntity entity) {
        return HydraBootstrap.id("animations/entity/hydra_player_slash_fx.animation.json");
    }
}
