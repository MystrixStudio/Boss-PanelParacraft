package com.bossmystrix.dragon.client.render;

import com.bossmystrix.dragon.client.model.CrystalDragonBossModel;
import com.bossmystrix.dragon.entity.CrystalDragonBossEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public final class CrystalDragonBossRenderer extends GeoEntityRenderer<CrystalDragonBossEntity> {
    public CrystalDragonBossRenderer(EntityRendererProvider.Context context) {
        super(context, new CrystalDragonBossModel());
        this.scaleWidth = 2.0f;
        this.scaleHeight = 2.0f;
        this.shadowRadius = 6.4f;
        // R56: emissive crystal highlights render independently from world light.
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
    /**
     * GeckoLib 4 renderer-level guard for the Crystal's plane-based wing membranes.
     * Keeping this here as well as on the model guarantees that both the normal entity pass
     * and renderer-selected passes use a double-sided cutout material.
     */
    @Override
    public RenderType getRenderType(CrystalDragonBossEntity animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }

    /**
     * R100: giant-rig / extended-Y render fix.
     *
     * The entity already uses noCulling=true. R99 accidentally reintroduced a frustum
     * test here with a guessed visual AABB, which can still reject a huge animated wing
     * rig at particular camera angles/heights (reported around Y=163). For these raid
     * bosses we deliberately bypass frustum culling completely and retain only the very
     * large distance guard. There are only a handful of bosses, so this is substantially
     * safer than trying to approximate every animated bone with one static AABB.
     */
    @Override
    public boolean shouldRender(CrystalDragonBossEntity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        double dx = entity.getX() - cameraX;
        double dy = entity.getY() - cameraY;
        double dz = entity.getZ() - cameraZ;
        return entity.shouldRenderAtSqrDistance(dx * dx + dy * dy + dz * dz);
    }

}
