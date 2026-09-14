package com.bossmystrix.hydra.client.render;

import com.bossmystrix.hydra.client.model.HydraPlayerSlashFxModel;
import com.bossmystrix.hydra.entity.HydraPlayerSlashFxEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class HydraPlayerSlashFxRenderer extends GeoEntityRenderer<HydraPlayerSlashFxEntity> {
    public HydraPlayerSlashFxRenderer(EntityRendererProvider.Context context) {
        super(context, new HydraPlayerSlashFxModel());
        this.shadowRadius = 0f;
    }
}
