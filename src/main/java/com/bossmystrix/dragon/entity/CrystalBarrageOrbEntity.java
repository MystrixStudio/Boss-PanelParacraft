package com.bossmystrix.dragon.entity;

import com.bossmystrix.dragon.registry.DragonBossEntities;
import com.bossmystrix.dragon.registry.DragonBossSounds;
import com.bossmystrix.hydra.registry.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Native projectile used by Crystal Barrage. R60 renders it as an original GeckoLib crystal model
 * while CrystalBarrageVfxManager adds trail particles and Veil light. No vanilla dragon projectile,
 * dragon-breath cloud or vanilla projectile visual is involved.
 */
public final class CrystalBarrageOrbEntity extends AbstractHurtingProjectile implements GeoEntity {
    public static final int NORMAL = 0;
    public static final int HEAVY = 1;
    public static final int OVERCHARGED = 2;

    private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(
        CrystalBarrageOrbEntity.class, EntityDataSerializers.INT);
    private static final int MAX_LIFETIME_TICKS = 90;
    private static final RawAnimation SPIN = RawAnimation.begin().thenLoop("animation.crystal_projectile.spin");
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public CrystalBarrageOrbEntity(EntityType<? extends CrystalBarrageOrbEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public CrystalBarrageOrbEntity(Level level, LivingEntity owner, Vec3 direction, int variant, double speed) {
        super(DragonBossEntities.CRYSTAL_BARRAGE_ORB, owner, safeDirection(direction), level);
        this.noCulling = true;
        setVariant(variant);
        Vec3 velocity = safeDirection(direction).scale(Math.max(0.6, speed));
        setDeltaMovement(velocity);
    }

    private static Vec3 safeDirection(Vec3 direction) {
        if (direction == null || direction.lengthSqr() < 1.0e-8) return new Vec3(0.0, -1.0, 0.0);
        return direction.normalize();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(VARIANT, NORMAL);
    }

    public int variant() {
        return Mth.clamp(entityData.get(VARIANT), NORMAL, OVERCHARGED);
    }

    public void setVariant(int variant) {
        entityData.set(VARIANT, Mth.clamp(variant, NORMAL, OVERCHARGED));
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 motion = getDeltaMovement();
        if (motion.lengthSqr() > 1.0e-6) {
            double horizontal = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
            setYRot((float)(Mth.atan2(motion.x, motion.z) * (180.0 / Math.PI)));
            setXRot((float)(-Mth.atan2(motion.y, Math.max(1.0e-5, horizontal)) * (180.0 / Math.PI)));
        }
        if (!level().isClientSide) {
            if (tickCount <= 26) steerTowardNearbyPlayer();
            if (tickCount >= MAX_LIFETIME_TICKS) discard();
        }
    }

    /**
     * R76 mild homing. It only runs during the first 26 ticks and blends 12% toward the nearest
     * player each tick, so players can still dodge laterally instead of facing perfect aimbot shots.
     */
    private void steerTowardNearbyPlayer() {
        if (!(getOwner() instanceof AbstractDragonBossEntity dragon)
            || dragon.dragonKind() != DragonKind.CRYSTAL) return;

        AABB search = getBoundingBox().inflate(32.0, 20.0, 32.0);
        Player best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Player player : level().getEntitiesOfClass(Player.class, search,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            double distance = distanceToSqr(player);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = player;
            }
        }
        if (best == null) return;

        Vec3 motion = getDeltaMovement();
        double speed = motion.length();
        if (speed < 0.05) return;

        Vec3 predicted = best.getEyePosition().add(best.getDeltaMovement().multiply(2.6, 0.6, 2.6));
        Vec3 desired = predicted.subtract(position());
        if (desired.lengthSqr() < 1.0e-6) return;

        Vec3 currentDir = motion.normalize();
        Vec3 desiredDir = desired.normalize();
        Vec3 steered = currentDir.scale(0.88).add(desiredDir.scale(0.12));
        if (steered.lengthSqr() < 1.0e-6) return;
        setDeltaMovement(steered.normalize().scale(speed));
    }

    @Override
    protected ParticleOptions getTrailParticle() {
        // Tiny fallback only. The actual visible trail is client-side and uses the BossMystrix
        // full-bright fireball/spark particles plus Veil lights.
        return ModParticles.HYDRA_SPARK;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;

        int variant = variant();
        double radius = switch (variant) {
            case OVERCHARGED -> 11.5;
            case HEAVY -> 7.4;
            default -> 4.6;
        };
        float legacyDamage = switch (variant) {
            case OVERCHARGED -> 11.0f;
            case HEAVY -> 7.5f;
            default -> 4.5f;
        };
        double push = switch (variant) {
            case OVERCHARGED -> 1.85;
            case HEAVY -> 1.10;
            default -> 0.58;
        };

        Entity ownerEntity = getOwner();
        AbstractDragonBossEntity dragon = ownerEntity instanceof AbstractDragonBossEntity d ? d : null;
        float damage = legacyDamage;
        if (dragon != null && dragon.dragonKind() == DragonKind.CRYSTAL) {
            damage = (float)Math.min(Float.MAX_VALUE / 32.0,
                legacyDamage * Math.max(0.0, dragon.liveAttackDamage()) / 13.0);
        }
        Vec3 impact = result.getLocation();
        AABB area = new AABB(impact, impact).inflate(radius, radius * 0.55, radius);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            double distance = player.position().distanceTo(impact);
            if (distance > radius) continue;
            float scale = (float)Mth.clamp(1.0 - distance / Math.max(0.01, radius), 0.32, 1.0);
            player.hurt(dragon != null ? level.damageSources().mobAttack(dragon) : level.damageSources().generic(), damage * scale);
            Vec3 away = player.position().subtract(impact).multiply(1.0, 0.08, 1.0);
            if (away.lengthSqr() < 1.0e-5) away = new Vec3(0.0, 0.05, 1.0);
            away = away.normalize();
            player.push(away.x * push, 0.08 + push * 0.035, away.z * push);
            Vec3 pushed = player.getDeltaMovement();
            if (pushed.y > 0.20) player.setDeltaMovement(pushed.x, 0.20, pushed.z);
            player.hurtMarked = true;
        }

        double coreScale = variant == OVERCHARGED ? 7.8 : variant == HEAVY ? 4.8 : 2.7;
        double waveScale = variant == OVERCHARGED ? 11.5 : variant == HEAVY ? 7.0 : 4.1;
        level.sendParticles(ModParticles.HYDRA_FIREBALL, impact.x, impact.y + 0.30, impact.z,
            0, coreScale, 0.0, 0.0, 1.0);
        level.sendParticles(ModParticles.HYDRA_BLASTWAVE, impact.x, impact.y + 0.04, impact.z,
            0, waveScale, 0.0, 0.0, 1.0);
        level.sendParticles(ModParticles.HYDRA_SMOKE, impact.x, impact.y + 0.10, impact.z,
            0, variant == OVERCHARGED ? 5.4 : variant == HEAVY ? 3.1 : 1.7, 0.7, 0.0, 1.0);
        int sparks = variant == OVERCHARGED ? 28 : variant == HEAVY ? 16 : 8;
        for (int i = 0; i < sparks; i++) {
            double a = random.nextDouble() * Math.PI * 2.0;
            double rr = 0.4 + random.nextDouble() * radius * 0.72;
            level.sendParticles(ModParticles.HYDRA_SPARK,
                impact.x + Math.cos(a) * rr,
                impact.y + 0.25 + random.nextDouble() * 1.6,
                impact.z + Math.sin(a) * rr,
                0, variant == OVERCHARGED ? 0.90 : 0.58, 0.0, 0.0, 1.0);
        }
        // Keep the original projectile impact as the primary readable sound. User SFX are a
        // quiet additive layer so large barrages do not become painfully loud.
        level.playSound(null, impact.x, impact.y, impact.z, DragonBossSounds.PROJECTILE,
            SoundSource.HOSTILE, variant == OVERCHARGED ? 3.4f : variant == HEAVY ? 2.5f : 1.65f,
            variant == OVERCHARGED ? 0.60f : variant == HEAVY ? 0.76f : 0.94f);
        if (variant == OVERCHARGED || (variant == HEAVY && random.nextFloat() < 0.35f)) {
            level.playSound(null, impact.x, impact.y, impact.z,
                variant == OVERCHARGED ? DragonBossSounds.CRYSTAL_EXPLOSION_HEAVY : DragonBossSounds.CRYSTAL_EXPLOSION,
                SoundSource.HOSTILE, variant == OVERCHARGED ? 1.10f : 0.62f,
                variant == OVERCHARGED ? 0.82f : 0.92f + random.nextFloat() * 0.06f);
        }
        discard();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("CrystalVariant", variant());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("CrystalVariant")) setVariant(tag.getInt("CrystalVariant"));
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "spin", 0, state -> state.setAndContinue(SPIN)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }
}
