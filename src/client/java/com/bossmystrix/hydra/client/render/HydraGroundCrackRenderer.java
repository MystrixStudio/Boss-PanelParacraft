package com.bossmystrix.hydra.client.render;
import com.bossmystrix.hydra.client.model.HydraGroundCrackModel;
import com.bossmystrix.hydra.entity.HydraGroundCrackEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
public final class HydraGroundCrackRenderer extends GeoEntityRenderer<HydraGroundCrackEntity> {
    public HydraGroundCrackRenderer(EntityRendererProvider.Context context){super(context,new HydraGroundCrackModel());this.shadowRadius=0f;}
}
