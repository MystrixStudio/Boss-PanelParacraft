package com.bossmystrix.hydra.registry;

import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.entity.HydraCandleWarriorEntity;
import com.bossmystrix.hydra.entity.HydraGroundCrackEntity;
import com.bossmystrix.hydra.entity.HydraPartEntity;
import com.bossmystrix.hydra.entity.HydraPlayerSlashFxEntity;
import com.bossmystrix.hydra.entity.HydraSeveredHeadEntity;
import com.bossmystrix.hydra.entity.HydraSummonHoleEntity;
import com.bossmystrix.hydra.entity.HydraSummonMinionEntity;
import com.bossmystrix.hydra.entity.HydraOrbProjectile;
import com.bossmystrix.hydra.util.HydraScale;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final EntityType<HydraEntity> HYDRA = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("hydra"),
        EntityType.Builder.of(HydraEntity::new, MobCategory.MONSTER)
            // R13: this is only the low physical/grounding footprint of the owner entity.
            // Damageable torso volume is reconstructed by three animated ob_torso proxies.
            .sized(3.5f * HydraScale.MODEL, 2.0f * HydraScale.MODEL)
            .clientTrackingRange(64)
            .updateInterval(1)
            .build("bossmystrix:hydra")
    );

    public static final EntityType<HydraPartEntity> HYDRA_PART = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("hydra_part"),
        EntityType.Builder.<HydraPartEntity>of(HydraPartEntity::new, MobCategory.MISC)
            .sized(0.5f, 0.5f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .noSummon()
            .noSave()
            .build("bossmystrix:hydra_part")
    );

    public static final EntityType<HydraSeveredHeadEntity> SEVERED_HEAD = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("severed_head"),
        EntityType.Builder.of(HydraSeveredHeadEntity::new, MobCategory.MISC)
            // Original dismembered piece is an ArmorStand. Matching its narrow collision
            // footprint prevents the large GeckoLib visual from hovering on a 2x2 hitbox.
            .sized(0.5f * HydraScale.MODEL, 1.975f * HydraScale.MODEL)
            .clientTrackingRange(32)
            .updateInterval(1)
            .noSave()
            .build("bossmystrix:severed_head")
    );

    public static final EntityType<HydraGroundCrackEntity> GROUND_CRACK = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("ground_crack"),
        EntityType.Builder.<HydraGroundCrackEntity>of(HydraGroundCrackEntity::new, MobCategory.MISC)
            .sized(0.1f, 0.1f)
            .clientTrackingRange(32)
            .updateInterval(1)
            .noSave()
            .build("bossmystrix:ground_crack")
    );

    public static final EntityType<HydraPlayerSlashFxEntity> PLAYER_SLASH_FX = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("player_slash_fx"),
        EntityType.Builder.<HydraPlayerSlashFxEntity>of(HydraPlayerSlashFxEntity::new, MobCategory.MISC)
            // 3x3 gameplay footprint; noPhysics/isPickable=false keeps it purely as an FX hazard.
            .sized(3.0f, 3.0f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .noSummon()
            .noSave()
            .build("bossmystrix:player_slash_fx")
    );

    public static final EntityType<HydraSummonHoleEntity> HYDRA_SUMMON_HOLE = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("hydra_summon_hole"),
        EntityType.Builder.<HydraSummonHoleEntity>of(HydraSummonHoleEntity::new, MobCategory.MISC)
            .sized(0.1f, 0.1f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .noSummon()
            .noSave()
            .build("bossmystrix:hydra_summon_hole")
    );

    public static final EntityType<HydraSummonMinionEntity> HYDRA_SUMMON_MINION = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("hydra_summon_minion"),
        EntityType.Builder.of(HydraSummonMinionEntity::new, MobCategory.MONSTER)
            // Source model is narrow but nearly 3 blocks tall; this keeps navigation practical
            // while matching the visible skeleton closely enough for melee/collision.
            .sized(0.9f, 2.75f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .noSummon()
            .noSave()
            .build("bossmystrix:hydra_summon_minion")
    );


    public static final EntityType<HydraOrbProjectile> HYDRA_ORB = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("hydra_orb"),
        EntityType.Builder.<HydraOrbProjectile>of(HydraOrbProjectile::new, MobCategory.MISC)
            .sized(0.85f, 0.85f)
            .clientTrackingRange(96)
            .updateInterval(1)
            .noSummon()
            .noSave()
            .build("bossmystrix:hydra_orb")
    );

    public static final EntityType<HydraCandleWarriorEntity> HYDRA_CANDLE_WARRIOR = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        HydraBootstrap.id("hydra_candle_warrior"),
        EntityType.Builder.of(HydraCandleWarriorEntity::new, MobCategory.MONSTER)
            .sized(0.9f, 2.6f)
            .clientTrackingRange(64)
            .updateInterval(1)
            .noSummon()
            .noSave()
            .build("bossmystrix:hydra_candle_warrior")
    );

    public static void init() {
        FabricDefaultAttributeRegistry.register(HYDRA, HydraEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(HYDRA_SUMMON_MINION, HydraSummonMinionEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(HYDRA_CANDLE_WARRIOR, HydraCandleWarriorEntity.createAttributes());
    }

    private ModEntities() {}
}
