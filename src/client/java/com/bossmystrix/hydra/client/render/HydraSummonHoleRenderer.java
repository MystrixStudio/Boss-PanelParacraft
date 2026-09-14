package com.bossmystrix.hydra.client.render;

import com.bossmystrix.hydra.client.model.HydraSummonHoleModel;
import com.bossmystrix.hydra.entity.HydraSummonHoleEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public final class HydraSummonHoleRenderer extends GeoEntityRenderer<HydraSummonHoleEntity> {
    public HydraSummonHoleRenderer(EntityRendererProvider.Context context) {
        super(context, new HydraSummonHoleModel());
        this.shadowRadius = 0.0f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
