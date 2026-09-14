package com.bossmystrix.dragon.client.render;

import com.bossmystrix.dragon.client.model.CrystalArenaConstructModel;
import com.bossmystrix.dragon.entity.CrystalArenaConstructEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public final class CrystalArenaConstructRenderer extends GeoEntityRenderer<CrystalArenaConstructEntity> {
    public CrystalArenaConstructRenderer(EntityRendererProvider.Context context) {
        super(context, new CrystalArenaConstructModel());
        this.shadowRadius = 0.0f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
