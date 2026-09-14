package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.combat.HydraFriendlyFire;
import com.bossmystrix.hydra.combat.HydraBreathFieldManager;
import com.bossmystrix.hydra.registry.ModEntities;
import com.bossmystrix.hydra.registry.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Native Hydra corruption orb.
 *
 * <p>This intentionally does NOT extend DragonFireball: that entity forces the vanilla
 * Ender-Dragon projectile renderer/trail. The Hydra orb keeps the same gravity-free accelerating
 * projectile movement through AbstractHurtingProjectile while owning its visuals and impact.</p>
 */
public final class HydraOrbProjectile extends AbstractHurtingProjectile {
    private static final float IMPACT_DAMAGE = 8.0f;
    private static final double IMPACT_RADIUS = 3.25;
    private static final int MAX_LIFETIME_TICKS = 180;
    private static final float BREATH_GAMEPLAY_RADIUS = 4.25f;
    private static final float BREATH_VISUAL_RADIUS = BREATH_GAMEPLAY_RADIUS * 2.0f;

    public HydraOrbProjectile(EntityType<? extends HydraOrbProjectile> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    public HydraOrbProjectile(Level level, LivingEntity owner, Vec3 direction) {
        super(ModEntities.HYDRA_ORB, owner, safeDirection(direction), level);
        this.noCulling = true;
    }

    private static Vec3 safeDirection(Vec3 direction) {
        if (direction == null || direction.lengthSqr() < 1.0e-8) return new Vec3(0.0, 0.0, 1.0);
        return direction.normalize();
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount >= MAX_LIFETIME_TICKS) {
            discard();
        }
    }

    @Override
    protected ParticleOptions getTrailParticle() {
        // Tiny purple motes only; the actual visible core/trail is rendered by the client VFX
        // manager. Using WITCH here avoids the Ender Dragon's breath particle entirely.
        return ParticleTypes.WITCH;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // Keep the boss projectile stable and non-deflectable by ordinary attacks.
        return false;
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;

        Entity ownerEntity = getOwner();
        HydraEntity hydra = ownerEntity instanceof HydraEntity h ? h : null;

        List<LivingEntity> victims = level.getEntitiesOfClass(
            LivingEntity.class,
            getBoundingBox().inflate(IMPACT_RADIUS),
            entity -> entity.isAlive()
                && entity != ownerEntity
                && (hydra == null || (!entity.isAlliedTo(hydra) && !HydraFriendlyFire.isOwnedSummon(entity, hydra)))
        );

        for (LivingEntity victim : victims) {
            if (hydra != null) victim.hurt(level.damageSources().mobAttack(hydra), hydra.scaleDamage(IMPACT_DAMAGE));
            else victim.hurt(level.damageSources().generic(), IMPACT_DAMAGE);
        }

        Vec3 pos = result.getLocation();
        level.sendParticles(ModParticles.HYDRA_FIREBALL,
            pos.x, pos.y, pos.z, 5, 0.30, 0.30, 0.30, 0.0);
        level.sendParticles(ModParticles.HYDRA_SPARK,
            pos.x, pos.y, pos.z, 22, 0.75, 0.75, 0.75, 0.08);
        level.sendParticles(ModParticles.HYDRA_SMOKE,
            pos.x, pos.y, pos.z, 4, 0.22, 0.18, 0.22, 0.0);
        level.playSound(null, pos.x, pos.y, pos.z,
            SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.35f,
            0.68f + random.nextFloat() * 0.18f);

        // Persistent Ender-Dragon-style purple breath zone. The AreaEffectCloud owns the exact
        // vanilla DRAGON_BREATH visuals while HydraBreathFieldManager supplies filtered periodic
        // magical damage so Hydra and its owned summons cannot friendly-fire themselves.
        Vec3 cloudPos = lingeringCloudGround(level, pos);
        AreaEffectCloud breathField = new AreaEffectCloud(level, cloudPos.x, cloudPos.y + 0.10, cloudPos.z);
        if (hydra != null) breathField.setOwner(hydra);
        breathField.setParticle(ParticleTypes.DRAGON_BREATH);
        // R48: x2 visual dragon-breath footprint. Damage radius is deliberately kept at the old
        // 4.25-block gameplay value by HydraBreathFieldManager so dense 80-player barrages look
        // enormous without silently doubling each cloud's lethal area too.
        breathField.setRadius(BREATH_VISUAL_RADIUS);
        breathField.setDuration(180);
        breathField.setWaitTime(0);
        breathField.setRadiusPerTick(-0.0250f);
        if (level.addFreshEntity(breathField)) {
            HydraBreathFieldManager.register(level, breathField, hydra, BREATH_GAMEPLAY_RADIUS);
        }

        discard();
    }


    private Vec3 lingeringCloudGround(ServerLevel level, Vec3 impact) {
        HitResult ground = level.clip(new ClipContext(
            impact.add(0.0, 1.0, 0.0), impact.add(0.0, -12.0, 0.0),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this
        ));
        return ground.getType() == HitResult.Type.MISS ? impact : ground.getLocation();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0 * 128.0;
    }
}
