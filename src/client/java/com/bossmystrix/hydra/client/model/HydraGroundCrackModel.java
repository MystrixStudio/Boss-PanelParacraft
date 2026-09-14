package com.bossmystrix.hydra.client.model;
import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraGroundCrackEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
public final class HydraGroundCrackModel extends GeoModel<HydraGroundCrackEntity> {
    @Override public ResourceLocation getModelResource(HydraGroundCrackEntity e){return HydraBootstrap.id("geo/entity/hydra_ground_break.geo.json");}
    @Override public ResourceLocation getTextureResource(HydraGroundCrackEntity e){return HydraBootstrap.id("textures/entity/hydra_ground_break.png");}
    @Override public ResourceLocation getAnimationResource(HydraGroundCrackEntity e){return HydraBootstrap.id("animations/entity/hydra_ground_break.animation.json");}
}
