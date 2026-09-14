package com.bossmystrix.dragon.client.render;

import com.bossmystrix.dragon.client.model.ThunderDragonBossModel;
import com.bossmystrix.dragon.entity.ThunderDragonBossEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public final class ThunderDragonBossRenderer extends GeoEntityRenderer<ThunderDragonBossEntity> {
    public ThunderDragonBossRenderer(EntityRendererProvider.Context context) {
        super(context, new ThunderDragonBossModel());
        this.scaleWidth = 2.0f;
        this.scaleHeight = 2.0f;
        this.shadowRadius = 6.4f;
    }

    /** Keep the large plane-based wing membranes visible from both sides while banking/flying. */
    @Override
    public RenderType getRenderType(ThunderDragonBossEntity animatable, ResourceLocation texture,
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
    public boolean shouldRender(ThunderDragonBossEntity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        double dx = entity.getX() - cameraX;
        double dy = entity.getY() - cameraY;
        double dz = entity.getZ() - cameraZ;
        return entity.shouldRenderAtSqrDistance(dx * dx + dy * dy + dz * dz);
    }

}
