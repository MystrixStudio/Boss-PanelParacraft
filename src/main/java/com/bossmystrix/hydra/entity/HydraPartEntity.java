package com.bossmystrix.hydra.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;

/**
 * Invisible vanilla-pickable proxy for one ModelEngine helper hitbox.
 * It is intentionally not a LivingEntity: Hydra AI/effects never target these child boxes.
 */
public final class HydraPartEntity extends Entity {
    private static final EntityDataAccessor<Integer> PARENT_ID = SynchedEntityData.defineId(HydraPartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PART_ID = SynchedEntityData.defineId(HydraPartEntity.class, EntityDataSerializers.INT);

    private HydraEntity cachedParent;
    private int orphanTicks;

    public HydraPartEntity(EntityType<? extends HydraPartEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        // IMPORTANT: do NOT set the proxy entity invisible. Minecraft skips F3+B
        // hitbox rendering for invisible entities. The client NoopRenderer already
        // guarantees that no proxy model is ever drawn.
        setInvisible(false);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PARENT_ID, -1);
        builder.define(PART_ID, HydraPartType.H1_HEAD.id());
    }

    public void configure(HydraEntity parent, HydraPartType partType) {
        this.cachedParent = parent;
        entityData.set(PARENT_ID, parent.getId());
        entityData.set(PART_ID, partType.id());
        refreshDimensions();
        // Keep the entity visible to EntityRenderDispatcher so F3+B can render its box.
        // NoopRenderer makes it visually empty during normal gameplay.
        setInvisible(false);
    }

    public HydraPartType partType() {
        return HydraPartType.byId(entityData.get(PART_ID));
    }

    public int parentId() { return entityData.get(PARENT_ID); }

    public HydraEntity parentHydra() {
        if (cachedParent != null && !cachedParent.isRemoved() && cachedParent.getId() == parentId()) return cachedParent;
        Entity candidate = level().getEntity(parentId());
        cachedParent = candidate instanceof HydraEntity hydra ? hydra : null;
        return cachedParent;
    }

    /** Generated anchors represent center points; vanilla Entity#setPos is feet/bottom-center. */
    public void setCenter(Vec3 center) {
        HydraPartType type = partType();
        setPos(center.x, center.y - type.height() * 0.5, center.z);
        setDeltaMovement(Vec3.ZERO);
    }

    public Vec3 center() {
        return new Vec3(getX(), getY() + getBbHeight() * 0.5, getZ());
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        HydraPartType type = partType();
        return EntityDimensions.fixed(type.width(), type.height());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (PART_ID.equals(accessor)) refreshDimensions();
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide) return;

        HydraEntity parent = parentHydra();
        if (parent == null || parent.isRemoved()) {
            if (++orphanTicks > 20) discard();
        } else {
            orphanTicks = 0;
        }
    }

    /**
     * F3+B only draws entity debug boxes for entities that are not flagged invisible.
     * These proxies use a NoopRenderer client-side, so returning false here does not
     * make a visible model appear; it only lets vanilla render the debug AABB.
     */
    @Override
    public boolean isInvisible() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || amount <= 0f) return false;
        HydraEntity parent = parentHydra();
        if (parent == null || !parent.isAlive()) return false;
        HydraPartType type = partType();
        if (type.isHeadPart() && parent.isHeadMissing(type.head())) return false;
        return parent.hurtFromPart(this, source, amount * type.damageMultiplier());
    }

    @Override public boolean isPickable() { return true; }
    @Override public boolean isAttackable() { return true; }
    @Override public boolean canBeHitByProjectile() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean canCollideWith(Entity other) { return false; }
    @Override public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        // noSave() entity; multipart state belongs to the Hydra.
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        // noSave() entity; multipart state belongs to the Hydra.
    }

    public String debugPart() {
        HydraPartType type = partType();
        return type.debugName() + " entity#" + getId() + " parent#" + parentId()
            + " center=" + String.format("%.2f,%.2f,%.2f", center().x, center().y, center().z)
            + " box=" + String.format("%.2fx%.2f", type.width(), type.height())
            + " debugVisible=" + !isInvisible() + " pickable=" + isPickable();
    }
}
