package com.bossmystrix.submarine.client.render;

import com.bossmystrix.submarine.client.model.SubmarineModel;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public final class SubmarineRenderer extends GeoEntityRenderer<SubmarineEntity> {
    public SubmarineRenderer(EntityRendererProvider.Context context) {
        super(context, new SubmarineModel());
        this.shadowRadius = 1.5f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
