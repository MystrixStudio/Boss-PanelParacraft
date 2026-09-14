package com.bossmystrix.dragon.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Visual-only 3D crystal construct used by the Crystal Dragon arena director.
 * Gameplay remains in AbstractDragonBossEntity; this entity only gives telegraphs a readable 3D silhouette.
 */
public final class CrystalArenaConstructEntity extends Entity implements GeoEntity {
    public static final int CLUSTER = 0;
    public static final int PILLAR = 1;
    public static final int MINE = 2;
    public static final int OVERCHARGED_CORE = 3;
    public static final int SAFE_BEACON = 4;

    private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(
        CrystalArenaConstructEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(
        CrystalArenaConstructEntity.class, EntityDataSerializers.INT);
    private static final RawAnimation PULSE = RawAnimation.begin().thenLoop("animation.crystal_construct.pulse");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public CrystalArenaConstructEntity(EntityType<? extends CrystalArenaConstructEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(VARIANT, CLUSTER);
        builder.define(LIFETIME, 30);
    }

    public int variant() {
        return Mth.clamp(entityData.get(VARIANT), CLUSTER, SAFE_BEACON);
    }

    public void setVariant(int variant) {
        entityData.set(VARIANT, Mth.clamp(variant, CLUSTER, SAFE_BEACON));
    }

    public int lifetime() {
        return Mth.clamp(entityData.get(LIFETIME), 4, 240);
    }

    public void setLifetime(int ticks) {
        entityData.set(LIFETIME, Mth.clamp(ticks, 4, 240));
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(0.0, 0.0, 0.0);
        if (!level().isClientSide && tickCount >= lifetime()) discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Variant")) setVariant(tag.getInt("Variant"));
        if (tag.contains("Lifetime")) setLifetime(tag.getInt("Lifetime"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Variant", variant());
        tag.putInt("Lifetime", lifetime());
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "pulse", 0, state -> state.setAndContinue(PULSE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 176.0 * 176.0;
    }
}
