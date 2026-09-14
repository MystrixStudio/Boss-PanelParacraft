package com.bossmystrix.dragon.client.model;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.entity.CrystalDragonBossEntity;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public final class CrystalDragonBossModel extends GeoModel<CrystalDragonBossEntity> {
    @Override public ResourceLocation getModelResource(CrystalDragonBossEntity entity) {
        return Bossmystrix.id("geo/entity/crystal_boss_r75.geo.json");
    }
    @Override public ResourceLocation getTextureResource(CrystalDragonBossEntity entity) {
        return Bossmystrix.id("textures/entity/dragon/crystal_3_tamed_r75.png");
    }
    @Override public ResourceLocation getAnimationResource(CrystalDragonBossEntity entity) {
        return Bossmystrix.id("animations/entity/crystal_boss_r75.animation.json");
    }
    /**
     * R75 animation-fidelity runtime: visible geometry and wing UVs remain the user's model,
     * while four empty helper bones/reparent links required by the exported animations are restored.
     * Animation expressions are numeric-baked at 30 FPS to avoid Molang evaluator differences
     * between Blockbench/Bedrock and GeckoLib. The R70 underside texture repair is preserved.
     */
    @Override public RenderType getRenderType(CrystalDragonBossEntity entity, ResourceLocation texture) {
        return RenderType.entityCutoutNoCull(texture);
    }

}
