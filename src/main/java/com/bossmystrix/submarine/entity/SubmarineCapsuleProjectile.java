package com.bossmystrix.submarine.entity;

import com.bossmystrix.submarine.SubmarineColor;
import com.bossmystrix.submarine.config.SubmarineSpeedConfigManager;
import com.bossmystrix.submarine.registry.SubmarineEntities;
import com.bossmystrix.submarine.registry.SubmarineItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Physical deployment capsule.
 *
 * <p>R44 deploys immediately on first water contact instead of waiting for the capsule to hit a
 * solid block. A land impact performs a bounded nearest-water lookup and deploys there whenever
 * possible, so throwing the capsule beside a lake still produces a usable submarine in water.</p>
 */
public final class SubmarineCapsuleProjectile extends ThrowableItemProjectile {
    private static final int SAFE_TIMEOUT_TICKS = 20 * 15;
    private static final int OWNER_WATER_SEARCH_RADIUS = 12;
    private static final int OWNER_WATER_SEARCH_VERTICAL = 10;
    private static final double MAX_OWNER_DEPLOY_DISTANCE_SQR = 12.0 * 12.0;

    public SubmarineCapsuleProjectile(EntityType<? extends SubmarineCapsuleProjectile> type, Level level) {
        super(type, level);
    }

    public SubmarineCapsuleProjectile(EntityType<? extends SubmarineCapsuleProjectile> type, LivingEntity owner, Level level) {
        super(type, owner, level);
    }

    @Override
    protected Item getDefaultItem() {
        return SubmarineItems.SUBMARINE_CAPSULE;
    }

    @Override
    protected double getDefaultGravity() {
        return 0.027;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel serverLevel) || isRemoved()) return;

        if (!SubmarineSpeedConfigManager.isUsageEnabled()) {
            returnCapsuleToOwnerOrDrop();
            return;
        }

        // Deploy the instant the projectile enters water; do not wait for a block collision below.
        if (isTouchingWater(serverLevel)) {
            deploy(serverLevel, waterSurfacePosition(serverLevel, blockPosition(), position()));
            return;
        }

        if (tickCount >= SAFE_TIMEOUT_TICKS && !isRemoved()) {
            returnCapsuleToOwnerOrDrop();
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel serverLevel) || isRemoved()) return;

        Vec3 hit = result.getLocation();
        Vec3 deployment = nearestWaterDeployment(serverLevel, hit).orElse(hit.add(0.0, 0.25, 0.0));
        deploy(serverLevel, deployment);
    }

    private boolean isTouchingWater(ServerLevel level) {
        if (isInWater()) return true;
        BlockPos pos = blockPosition();
        return level.getFluidState(pos).is(FluidTags.WATER)
            || level.getFluidState(pos.below()).is(FluidTags.WATER);
    }

    private Optional<Vec3> nearestWaterDeployment(ServerLevel level, Vec3 origin) {
        // Deployment is owner-centric. The old 48/96 block search could place a submarine far away
        // from the player who threw the capsule. Prefer the impact only when it is already nearby,
        // otherwise search a small bounded area around the thrower.
        if (getOwner() instanceof Player owner) {
            Vec3 ownerPos = owner.position();
            double dx = origin.x - ownerPos.x;
            double dz = origin.z - ownerPos.z;
            if ((dx * dx + dz * dz) <= MAX_OWNER_DEPLOY_DISTANCE_SQR) {
                BlockPos hitPos = BlockPos.containing(origin);
                if (level.hasChunkAt(hitPos) && (level.getFluidState(hitPos).is(FluidTags.WATER)
                    || level.getFluidState(hitPos.below()).is(FluidTags.WATER))) {
                    BlockPos water = level.getFluidState(hitPos).is(FluidTags.WATER) ? hitPos : hitPos.below();
                    return Optional.of(waterSurfacePosition(level, water, origin));
                }
            }

            Optional<BlockPos> nearest = BlockPos.findClosestMatch(
                owner.blockPosition(), OWNER_WATER_SEARCH_RADIUS, OWNER_WATER_SEARCH_VERTICAL,
                pos -> level.hasChunkAt(pos) && level.getFluidState(pos).is(FluidTags.WATER)
            );
            if (nearest.isPresent()) {
                BlockPos water = nearest.get();
                return Optional.of(waterSurfacePosition(level, water, Vec3.atCenterOf(water)));
            }

            // No nearby water: still deploy close to the thrower rather than teleporting the vehicle
            // dozens of blocks away. This preserves the previous land fallback behavior.
            Vec3 forward = owner.getLookAngle();
            Vec3 close = ownerPos.add(forward.x * 3.0, 0.25, forward.z * 3.0);
            return Optional.of(close);
        }

        return Optional.of(origin.add(0.0, 0.25, 0.0));
    }

    /** Prefer the top of the local water column so the vehicle is immediately usable. */
    private static Vec3 waterSurfacePosition(ServerLevel level, BlockPos waterPos, Vec3 fallbackXZ) {
        BlockPos cursor = waterPos;
        // Bounded vertical walk: ocean/lake columns are normally much shorter than this.
        for (int i = 0; i < 32 && level.getFluidState(cursor.above()).is(FluidTags.WATER); i++) {
            cursor = cursor.above();
        }
        return new Vec3(fallbackXZ.x, cursor.getY() + 0.45, fallbackXZ.z);
    }

    private void deploy(ServerLevel serverLevel, Vec3 deployment) {
        if (isRemoved()) return;
        if (!SubmarineSpeedConfigManager.isUsageEnabled()) {
            returnCapsuleToOwnerOrDrop();
            return;
        }

        Vec3 safeDeployment = nearestWaterDeployment(serverLevel, deployment).orElse(deployment);
        SubmarineEntity submarine = new SubmarineEntity(SubmarineEntities.SUBMARINE, serverLevel);
        submarine.setPos(safeDeployment.x, safeDeployment.y, safeDeployment.z);
        if (getOwner() != null) submarine.setYRot(getOwner().getYRot());

        SubmarineColor color = SubmarineItems.colorOf(getItem());
        submarine.setSubmarineColor(color);
        if (getOwner() instanceof Player player) submarine.bindOwner(player);

        if (!serverLevel.addFreshEntity(submarine)) {
            ItemStack stack = getItem().copy();
            if (!(getOwner() instanceof Player player) || !player.getInventory().add(stack)) {
                spawnAtLocation(stack);
            }
        }
        discard();
    }

    private void returnCapsuleToOwnerOrDrop() {
        if (isRemoved()) return;
        ItemStack stack = getItem().copy();
        if (getOwner() instanceof Player player && player.getInventory().add(stack)) {
            discard();
            return;
        }
        spawnAtLocation(stack);
        discard();
    }
}
