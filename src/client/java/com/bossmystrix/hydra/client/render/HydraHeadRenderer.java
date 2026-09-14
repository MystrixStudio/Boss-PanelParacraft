package com.bossmystrix.hydra.client.render;
import com.bossmystrix.hydra.client.model.HydraHeadModel;
import com.bossmystrix.hydra.util.HydraScale;
import com.bossmystrix.hydra.entity.HydraSeveredHeadEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
public final class HydraHeadRenderer extends GeoEntityRenderer<HydraSeveredHeadEntity> {
    public HydraHeadRenderer(EntityRendererProvider.Context context){
        super(context,new HydraHeadModel());
        this.scaleWidth = HydraScale.MODEL;
        this.scaleHeight = HydraScale.MODEL;
        this.shadowRadius = 1.1f * HydraScale.MODEL;
    }
}
