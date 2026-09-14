package com.bossmystrix.bomb.registry;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.bomb.entity.BombEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** Entity registration for the stationary x3 Mystrix mine/bomb. */
public final class BombEntities {
    public static final float GAMEPLAY_SCALE = 3.0f;
    private static final float SOURCE_WIDTH = 2.0f;
    private static final float SOURCE_HEIGHT = 2.375f;
    /**
     * Source bbmodel render bounds are ~1.99 x 2.38 x 1.72 blocks at 1x.
     * The requested gameplay scale is x3, so the physical hitbox is scaled with the renderer.
     */
    public static final EntityType<BombEntity> BOMB = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        Bossmystrix.id("bomb"),
        EntityType.Builder.<BombEntity>of(BombEntity::new, MobCategory.MISC)
            .sized(SOURCE_WIDTH * GAMEPLAY_SCALE, SOURCE_HEIGHT * GAMEPLAY_SCALE)
            .clientTrackingRange(64)
            .updateInterval(1)
            .build("bossmystrix:bomb")
    );

    public static void init() {
        // Force class initialization/registration. BombEntity is not a LivingEntity and needs no attributes.
    }

    private BombEntities() {}
}
