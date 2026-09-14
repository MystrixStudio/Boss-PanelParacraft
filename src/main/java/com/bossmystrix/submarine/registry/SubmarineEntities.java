package com.bossmystrix.submarine.registry;

import com.bossmystrix.submarine.SubmarineBootstrap;
import com.bossmystrix.submarine.entity.SubmarineCapsuleProjectile;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class SubmarineEntities {
    /** The source ModelEngine hitbox is a 40x40x40 cube = 2.5 blocks. */
    public static final EntityType<SubmarineEntity> SUBMARINE = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        SubmarineBootstrap.id("submarine"),
        EntityType.Builder.<SubmarineEntity>of(SubmarineEntity::new, MobCategory.MISC)
            .sized(2.5f, 2.5f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .build("bossmystrix:submarine")
    );

    public static final EntityType<SubmarineCapsuleProjectile> SUBMARINE_CAPSULE_PROJECTILE = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        SubmarineBootstrap.id("submarine_capsule_projectile"),
        EntityType.Builder.<SubmarineCapsuleProjectile>of(SubmarineCapsuleProjectile::new, MobCategory.MISC)
            .sized(0.5f, 0.5f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .noSave()
            .build("bossmystrix:submarine_capsule_projectile")
    );

    public static void init() {
        FabricDefaultAttributeRegistry.register(SUBMARINE, SubmarineEntity.createAttributes());
    }
    private SubmarineEntities() {}
}
