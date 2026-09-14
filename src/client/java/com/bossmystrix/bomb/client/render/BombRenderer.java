package com.bossmystrix.bomb.client.render;

import com.bossmystrix.bomb.client.model.BombModel;
import com.bossmystrix.bomb.entity.BombEntity;
import com.bossmystrix.bomb.registry.BombEntities;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Source model is rendered at the requested x3 scale; EntityType dimensions use the same factor. */
public final class BombRenderer extends GeoEntityRenderer<BombEntity> {
    public BombRenderer(EntityRendererProvider.Context context) {
        super(context, new BombModel());
        this.scaleWidth = BombEntities.GAMEPLAY_SCALE;
        this.scaleHeight = BombEntities.GAMEPLAY_SCALE;
        this.shadowRadius = 3.15f;
    }

    @Override
    public RenderType getRenderType(BombEntity animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }
}
