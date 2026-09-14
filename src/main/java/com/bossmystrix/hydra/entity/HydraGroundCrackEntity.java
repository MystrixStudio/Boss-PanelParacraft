package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.combat.HydraFriendlyFire;
import com.bossmystrix.hydra.registry.ModSounds;
import com.bossmystrix.hydra.util.HydraMath;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class HydraGroundCrackEntity extends Entity implements GeoEntity {
    private static final RawAnimation SPAWN = RawAnimation.begin().thenPlay("animation.hydra_ground_break.spawn");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private HydraEntity owner;

    public HydraGroundCrackEntity(EntityType<? extends HydraGroundCrackEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void setOwner(HydraEntity owner) { this.owner = owner; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel level && tickCount == 1) impact(level);
        if (tickCount >= 40) discard();
    }

    private void impact(ServerLevel level) {
        float pitch = .9f + random.nextFloat() * .2f;
        level.playSound(null, getX(), getY(), getZ(), ModSounds.GROUND_CRACK, SoundSource.HOSTILE, 4f, pitch);
        HydraDiagnostics.event("SOUND", "Ground crack #" + getId() + " sound=" + ModSounds.GROUND_CRACK.getLocation()
            + " volume=4.0 pitch=" + String.format("%.3f", pitch));
        var state = level.getBlockState(blockPosition().below());
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), getX(), getY()+.2, getZ(), 25, 1.4,.25,1.4,.18);
        AABB box = getBoundingBox().inflate(4.0, 2.5, 4.0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e != owner && !HydraFriendlyFire.isOwnedSummon(e, owner))) {
            if (owner != null) e.hurt(level.damageSources().mobAttack(owner), owner.scaleDamage(1f));
            else e.hurt(level.damageSources().generic(), 1f);
            Vec3 away = owner != null ? HydraMath.horizontalAway(owner, e) : e.position().subtract(position()).multiply(1,0,1).normalize();
            e.setDeltaMovement(e.getDeltaMovement().add(away.scale(.4)).add(0,.6,0));
            e.hurtMarked = true;
            HydraDiagnostics.event("GROUND_HIT", "Ground crack #" + getId() + " hit " + e.getName().getString()
                + "#" + e.getId() + " owner=" + (owner == null ? "none" : "Hydra#" + owner.getId()));
        }
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "spawn", 0, state -> state.setAndContinue(SPAWN)));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
