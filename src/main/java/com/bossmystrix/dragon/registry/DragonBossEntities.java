package com.bossmystrix.dragon.registry;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.entity.CrystalDragonBossEntity;
import com.bossmystrix.dragon.entity.CrystalBarrageOrbEntity;
import com.bossmystrix.dragon.entity.CrystalArenaConstructEntity;
import com.bossmystrix.dragon.entity.DragonKind;
import com.bossmystrix.dragon.entity.ThunderDragonBossEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class DragonBossEntities {
    public static final EntityType<CrystalDragonBossEntity> CRYSTAL_DRAGON = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        Bossmystrix.id("crystal_dragon"),
        EntityType.Builder.of(CrystalDragonBossEntity::new, MobCategory.MONSTER)
            .sized(8.4f, 8.0f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .build("bossmystrix:crystal_dragon")
    );

    public static final EntityType<ThunderDragonBossEntity> THUNDER_DRAGON = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        Bossmystrix.id("thunder_dragon"),
        EntityType.Builder.of(ThunderDragonBossEntity::new, MobCategory.MONSTER)
            .sized(8.4f, 8.0f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .build("bossmystrix:thunder_dragon")
    );

    public static final EntityType<CrystalBarrageOrbEntity> CRYSTAL_BARRAGE_ORB = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        Bossmystrix.id("crystal_barrage_orb"),
        EntityType.Builder.<CrystalBarrageOrbEntity>of(CrystalBarrageOrbEntity::new, MobCategory.MISC)
            .sized(0.72f, 0.72f)
            .clientTrackingRange(96)
            .updateInterval(1)
            .noSummon()
            .noSave()
            .build("bossmystrix:crystal_barrage_orb")
    );

    public static final EntityType<CrystalArenaConstructEntity> CRYSTAL_ARENA_CONSTRUCT = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        Bossmystrix.id("crystal_arena_construct"),
        EntityType.Builder.<CrystalArenaConstructEntity>of(CrystalArenaConstructEntity::new, MobCategory.MISC)
            .sized(1.0f, 2.6f)
            .clientTrackingRange(112)
            .updateInterval(2)
            .noSummon()
            .noSave()
            .build("bossmystrix:crystal_arena_construct")
    );

    public static void init() {
        FabricDefaultAttributeRegistry.register(CRYSTAL_DRAGON, AbstractDragonBossEntity.createAttributes(DragonKind.CRYSTAL));
        FabricDefaultAttributeRegistry.register(THUNDER_DRAGON, AbstractDragonBossEntity.createAttributes(DragonKind.THUNDER));
    }

    private DragonBossEntities() {}
}
