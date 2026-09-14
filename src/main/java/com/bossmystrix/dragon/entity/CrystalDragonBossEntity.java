package com.bossmystrix.dragon.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

public final class CrystalDragonBossEntity extends AbstractDragonBossEntity {
    public CrystalDragonBossEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level, DragonKind.CRYSTAL);
    }
}
