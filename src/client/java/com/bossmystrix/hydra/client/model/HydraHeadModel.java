package com.bossmystrix.hydra.client.model;
import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraSeveredHeadEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
public final class HydraHeadModel extends GeoModel<HydraSeveredHeadEntity> {
    @Override public ResourceLocation getModelResource(HydraSeveredHeadEntity e){return HydraBootstrap.id("geo/entity/hydra_head.geo.json");}
    @Override public ResourceLocation getTextureResource(HydraSeveredHeadEntity e){return HydraBootstrap.id("textures/entity/hydra_head.png");}
    @Override public ResourceLocation getAnimationResource(HydraSeveredHeadEntity e){return HydraBootstrap.id("animations/entity/hydra_head.animation.json");}
}
