package com.bossmystrix.bomb.entity;

import com.bossmystrix.bomb.config.BombRuntimeConfigManager;
import com.bossmystrix.bomb.network.BombExplosionVfxPayload;
import com.bossmystrix.bomb.registry.BombDamageTypes;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Stationary Mystrix bomb.
 *
 * Server authority is intentionally tiny: stationary state, local touch detection and one blast.
 * The expensive debris/expansion look is created client-side from one S2C payload.
 */
public final class BombEntity extends Entity implements GeoEntity {
    public static final int STATE_IDLE = 0;
    public static final int STATE_ARMING = 1;
    public static final int STATE_LOCKED = 2;
    public static final int STATE_EXPLODING = 3;

    private static final int SPAWN_GRACE_TICKS = 10;
    private static final int EXPLODE_REMOVE_TICKS = 6; // lets the 0.22s Blockbench explode clip finish

    private static final EntityDataAccessor<Integer> BOMB_STATE = SynchedEntityData.defineId(
        BombEntity.class, EntityDataSerializers.INT);

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.mystrix_bomba.idle");
    private static final RawAnimation ARMING = RawAnimation.begin().thenLoop("animation.mystrix_bomba.arming");
    private static final RawAnimation LOCKED = RawAnimation.begin().thenLoop("animation.mystrix_bomba.locked");
    private static final RawAnimation EXPLODE = RawAnimation.begin().thenPlayAndHold("animation.mystrix_bomba.explode");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int stateTicks;
    private int graceTicks = SPAWN_GRACE_TICKS;
    private boolean blastResolved;

    public BombEntity(EntityType<? extends BombEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
        this.setNoGravity(true);
        this.setCustomName(Component.literal("Bomba"));
        this.setCustomNameVisible(false);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(BOMB_STATE, STATE_IDLE);
    }

    public int bombState() {
        return entityData.get(BOMB_STATE);
    }

    public String bombStateLabel() {
        return switch (bombState()) {
            case STATE_ARMING -> "ARMING";
            case STATE_LOCKED -> "LOCKED";
            case STATE_EXPLODING -> "EXPLODING";
            default -> "IDLE";
        };
    }

    @Override
    public void tick() {
        super.tick();
        // The entity is a fixed mine, never a projectile. This also prevents chunk reloads or
        // collision impulses from slowly drifting it away from the exact OP placement point.
        setDeltaMovement(Vec3.ZERO);
        setNoGravity(true);

        if (level().isClientSide) return;
        if (graceTicks > 0) graceTicks--;

        switch (bombState()) {
            case STATE_IDLE -> tickIdle();
            case STATE_ARMING -> {
                int fuseTicks = BombRuntimeConfigManager.get().fuseTicks();
                int armingTicks = Math.max(1, (int)Math.round(fuseTicks * (28.0 / 38.0)));
                if (++stateTicks >= armingTicks) setState(STATE_LOCKED);
            }
            case STATE_LOCKED -> {
                int fuseTicks = BombRuntimeConfigManager.get().fuseTicks();
                int armingTicks = Math.max(1, (int)Math.round(fuseTicks * (28.0 / 38.0)));
                int lockedTicks = Math.max(1, fuseTicks - armingTicks);
                if (++stateTicks >= lockedTicks) setState(STATE_EXPLODING);
            }
            case STATE_EXPLODING -> {
                if (!blastResolved) resolveBlast();
                if (++stateTicks >= EXPLODE_REMOVE_TICKS) discard();
            }
            default -> setState(STATE_IDLE);
        }
    }

    private void tickIdle() {
        if (graceTicks > 0 || !(level() instanceof ServerLevel level)) return;
        // A 2-tick cadence keeps idle bombs cheap even when an arena contains many of them.
        // The maximum trigger latency is 100 ms, imperceptible next to the authored arming clip.
        if ((tickCount & 1) != 0) return;
        AABB touchBox = getBoundingBox().inflate(0.12);
        boolean touched = !level.getEntities(this, touchBox, entity -> {
            if (entity instanceof ServerPlayer player) {
                return player.isAlive() && !player.isSpectator();
            }
            return entity instanceof SubmarineEntity && !entity.isRemoved();
        }).isEmpty();
        if (touched) arm();
    }

    public boolean arm() {
        if (bombState() != STATE_IDLE) return false;
        setState(STATE_ARMING);
        if (level() instanceof ServerLevel level) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.TNT_PRIMED,
                SoundSource.HOSTILE, 0.85f, 0.82f);
        }
        return true;
    }

    private void setState(int state) {
        entityData.set(BOMB_STATE, state);
        stateTicks = 0;
        if (state == STATE_EXPLODING) blastResolved = false;
    }

    private void resolveBlast() {
        blastResolved = true;
        if (!(level() instanceof ServerLevel level)) return;

        Vec3 center = position().add(0.0, getBbHeight() * 0.42, 0.0);
        double blastRadius = BombRuntimeConfigManager.get().radius();
        double radiusSq = blastRadius * blastRadius;
        AABB area = new AABB(
            center.x - blastRadius, center.y - blastRadius, center.z - blastRadius,
            center.x + blastRadius, center.y + blastRadius, center.z + blastRadius
        );

        // Player-only lethal pulse. Submarines merely trigger the bomb; they are never damaged,
        // and no block explosion is created. The custom damage type bypasses armor/shields but
        // intentionally does NOT bypass totem death protection.
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, area,
            player -> player.isAlive() && !player.isSpectator() && !player.isCreative())) {
            if (player.position().distanceToSqr(center) > radiusSq) continue;
            float effectiveHealth = player.getHealth() + player.getAbsorptionAmount();
            float lethalDamage = Math.max(2048.0f, (effectiveHealth + 40.0f) * 96.0f);
            player.stopUsingItem();
            player.hurt(BombDamageTypes.blast(level, this), lethalDamage);
        }

        // The bomb is structure-safe in every environment, including underwater: no Level#explode,
        // no block mutation, no fluid removal and no server-side debris entities are ever created.
        // Water only changes the client presentation; gameplay damage uses the live runtime radius.
        boolean submerged = isSubmerged(level, center);

        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE,
            SoundSource.HOSTILE, submerged ? 1.15f : 1.55f, submerged ? 0.58f : 0.72f);
        BombExplosionVfxPayload payload = BombExplosionVfxPayload.of(
            center.x, center.y, center.z, blastRadius, random.nextInt(), submerged);
        for (ServerPlayer player : PlayerLookup.around(level, center, Math.max(160.0, blastRadius + 96.0))) {
            ServerPlayNetworking.send(player, payload);
        }

    }

    private static boolean isSubmerged(ServerLevel level, Vec3 center) {
        BlockPos centerPos = BlockPos.containing(center);
        if (level.getFluidState(centerPos).is(FluidTags.WATER)) return true;
        // The x3 bomb is tall; checking the lower body prevents a bomb placed across a waterline
        // from incorrectly using the dry-land debris presentation.
        BlockPos lowerPos = BlockPos.containing(center.x, center.y - 1.6, center.z);
        return level.getFluidState(lowerPos).is(FluidTags.WATER);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // Bombs are map mechanics. OP cleanup is explicit through /bossmystrix bomb remove.
        return false;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("BombState", bombState());
        tag.putInt("StateTicks", stateTicks);
        tag.putInt("GraceTicks", graceTicks);
        tag.putBoolean("BlastResolved", blastResolved);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("BombState")) entityData.set(BOMB_STATE, Math.max(STATE_IDLE, Math.min(STATE_EXPLODING, tag.getInt("BombState"))));
        if (tag.contains("StateTicks")) stateTicks = Math.max(0, tag.getInt("StateTicks"));
        if (tag.contains("GraceTicks")) graceTicks = Math.max(0, tag.getInt("GraceTicks"));
        if (tag.contains("BlastResolved")) blastResolved = tag.getBoolean("BlastResolved");
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "bomb_master", 2, state -> switch (bombState()) {
            case STATE_ARMING -> state.setAndContinue(ARMING);
            case STATE_LOCKED -> state.setAndContinue(LOCKED);
            case STATE_EXPLODING -> state.setAndContinue(EXPLODE);
            default -> state.setAndContinue(IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 192.0 * 192.0;
    }
}
