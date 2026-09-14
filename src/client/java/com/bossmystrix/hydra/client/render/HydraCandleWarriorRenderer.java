package com.bossmystrix.hydra.client.render;

import com.bossmystrix.hydra.client.model.HydraCandleWarriorModel;
import com.bossmystrix.hydra.entity.HydraCandleWarriorEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public final class HydraCandleWarriorRenderer extends GeoEntityRenderer<HydraCandleWarriorEntity> {
    public HydraCandleWarriorRenderer(EntityRendererProvider.Context context) {
        super(context, new HydraCandleWarriorModel());
        this.shadowRadius = 0.45f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
