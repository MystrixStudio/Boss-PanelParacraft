package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * Five-second summon portal from the supplied tower_skeleton_summon_hole.bbmodel.
 * One Tower Skeleton minion emerges after a randomized 30-60 tick delay, matching the source pack.
 */
public final class HydraSummonHoleEntity extends Entity implements GeoEntity {
    public static final int LIFETIME_TICKS = 100;
    public static final int MIN_SPAWN_DELAY = 30;
    public static final int MAX_SPAWN_DELAY = 60;

    private static final RawAnimation SPAWN = RawAnimation.begin().thenPlay("animation.hydra_summon_hole.spawn");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private UUID ownerId;
    private int minionSpawnTick = MIN_SPAWN_DELAY;
    private boolean spawnedMinion;

    public HydraSummonHoleEntity(EntityType<? extends HydraSummonHoleEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public boolean isOwnedBy(HydraEntity owner) {
        return owner != null && ownerId != null && ownerId.equals(owner.getUUID());
    }

    public void configure(HydraEntity owner, int delayTicks) {
        this.ownerId = owner == null ? null : owner.getUUID();
        this.minionSpawnTick = Math.max(MIN_SPAWN_DELAY, Math.min(MAX_SPAWN_DELAY, delayTicks));
    }

    private HydraEntity resolveOwner(ServerLevel level) {
        if (ownerId == null) return null;
        Entity entity = level.getEntity(ownerId);
        return entity instanceof HydraEntity hydra ? hydra : null;
    }

    @Override
    public void tick() {
        super.tick();

        if (!(level() instanceof ServerLevel serverLevel)) {
            if (tickCount >= LIFETIME_TICKS) discard();
            return;
        }

        HydraEntity owner = resolveOwner(serverLevel);
        if (owner == null || !owner.isAlive()) {
            discard();
            return;
        }

        if ((tickCount % 5) == 0) {
            serverLevel.sendParticles(ParticleTypes.DRAGON_BREATH,
                getX(), getY() + 0.35, getZ(), 12, 0.55, 0.12, 0.55, 0.012);
        }

        if (!spawnedMinion && tickCount >= minionSpawnTick) {
            spawnedMinion = true;
            HydraSummonMinionEntity minion = new HydraSummonMinionEntity(ModEntities.HYDRA_SUMMON_MINION, serverLevel);
            minion.setOwner(owner);
            minion.setPos(getX(), getY() + 0.05, getZ());
            minion.setYRot(owner.getRandom().nextFloat() * 360.0f);
            serverLevel.addFreshEntity(minion);
            serverLevel.sendParticles(ParticleTypes.DRAGON_BREATH,
                getX(), getY() + 0.8, getZ(), 28, 0.45, 0.65, 0.45, 0.030);
            HydraDiagnostics.event("SUMMON_MINION", "Hydra #" + owner.getId()
                + " spawned Tower Skeleton minion #" + minion.getId() + " from hole #" + getId());
        }

        if (tickCount >= LIFETIME_TICKS) discard();
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerId != null) tag.putUUID("HydraOwner", ownerId);
        tag.putInt("MinionSpawnTick", minionSpawnTick);
        tag.putBoolean("SpawnedMinion", spawnedMinion);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        ownerId = tag.hasUUID("HydraOwner") ? tag.getUUID("HydraOwner") : null;
        minionSpawnTick = tag.getInt("MinionSpawnTick");
        spawnedMinion = tag.getBoolean("SpawnedMinion");
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "spawn", 0, state -> state.setAndContinue(SPAWN)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
