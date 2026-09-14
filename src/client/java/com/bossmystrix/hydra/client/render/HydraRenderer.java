package com.bossmystrix.hydra.client.render;
import com.bossmystrix.hydra.client.model.HydraModel;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.util.HydraScale;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
public final class HydraRenderer extends GeoEntityRenderer<HydraEntity> {
    public HydraRenderer(EntityRendererProvider.Context context) {
        super(context, new HydraModel());
        this.scaleWidth = HydraScale.MODEL;
        this.scaleHeight = HydraScale.MODEL;
        this.shadowRadius = 3.5f * HydraScale.MODEL;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
