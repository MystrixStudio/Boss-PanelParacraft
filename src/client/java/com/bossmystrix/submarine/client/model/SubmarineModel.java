package com.bossmystrix.submarine.client.model;

import com.bossmystrix.submarine.SubmarineBootstrap;
import com.bossmystrix.submarine.SubmarineColor;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** Uses a dedicated occupied atlas so ModelEngine's red interior/yoke tint stays bone-local. */
public final class SubmarineModel extends GeoModel<SubmarineEntity> {
    @Override
    public ResourceLocation getModelResource(SubmarineEntity entity) {
        return SubmarineBootstrap.id(entity.isVehicle()
            ? "geo/entity/submarine_active.geo.json"
            : "geo/entity/submarine.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(SubmarineEntity entity) {
        // Preserve the original resource ids for the default paint so existing resource packs
        // and the source-faithful glowmask continue to work unchanged.
        if (entity.getSubmarineColor() == SubmarineColor.ORIGINAL) {
            return SubmarineBootstrap.id(entity.isVehicle()
                ? "textures/entity/submarine_active.png"
                : "textures/entity/submarine.png");
        }

        String suffix = entity.getSubmarineColor().id();
        return SubmarineBootstrap.id(entity.isVehicle()
            ? "textures/entity/submarine_" + suffix + "_active.png"
            : "textures/entity/submarine_" + suffix + ".png");
    }

    @Override
    public ResourceLocation getAnimationResource(SubmarineEntity entity) {
        return SubmarineBootstrap.id("animations/entity/submarine.animation.json");
    }
}
