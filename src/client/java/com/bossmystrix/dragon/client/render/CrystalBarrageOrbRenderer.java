package com.bossmystrix.dragon.client.render;

import com.bossmystrix.dragon.client.model.CrystalBarrageOrbModel;
import com.bossmystrix.dragon.entity.CrystalBarrageOrbEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public final class CrystalBarrageOrbRenderer extends GeoEntityRenderer<CrystalBarrageOrbEntity> {
    public CrystalBarrageOrbRenderer(EntityRendererProvider.Context context) {
        super(context, new CrystalBarrageOrbModel());
        this.shadowRadius = 0.0f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
