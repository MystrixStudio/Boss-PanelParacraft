package com.bossmystrix.hydra.client.render;

import com.bossmystrix.hydra.client.model.HydraSummonMinionModel;
import com.bossmystrix.hydra.entity.HydraSummonMinionEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public final class HydraSummonMinionRenderer extends GeoEntityRenderer<HydraSummonMinionEntity> {
    public HydraSummonMinionRenderer(EntityRendererProvider.Context context) {
        super(context, new HydraSummonMinionModel());
        this.shadowRadius = 0.45f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
