package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.combat.HydraFriendlyFire;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * R17 Hydra summon using the supplied LittleRoom Tower Skeleton minion blueprint.
 *
 * <p>The original MythicMobs minion has a two-second spawn animation, then becomes a fast
 * melee distraction. This native version keeps that readable emergence window, has no drops,
 * and self-cleans when its owning Hydra dies or after a bounded encounter lifetime.</p>
 */
public final class HydraSummonMinionEntity extends Monster implements GeoEntity {
    public static final int SPAWN_LOCK_TICKS = 40;
    public static final int MAX_LIFETIME_TICKS = 20 * 60;
    public static final double BASE_MAX_HEALTH = 44.0;
    public static final double BASE_ATTACK_DAMAGE = 8.0;
    public static final double BASE_ARMOR = 10.0;
    public static final double BASE_TOUGHNESS = 2.0;


    private static final RawAnimation SPAWN = RawAnimation.begin().thenPlay("animation.hydra_summon_minion.spawn");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.hydra_summon_minion.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.hydra_summon_minion.walk");
    private static final RawAnimation AIR = RawAnimation.begin().thenLoop("animation.hydra_summon_minion.in_air");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.hydra_summon_minion.attack_1");
    private static final RawAnimation LAND = RawAnimation.begin().thenPlay("animation.hydra_summon_minion.land");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private UUID ownerId;
    private boolean wasOnGround = true;

    public HydraSummonMinionEntity(EntityType<? extends HydraSummonMinionEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, BASE_MAX_HEALTH)
            .add(Attributes.ATTACK_DAMAGE, BASE_ATTACK_DAMAGE)
            .add(Attributes.MOVEMENT_SPEED, 0.36)
            .add(Attributes.FOLLOW_RANGE, 64.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.75)
            .add(Attributes.ARMOR, BASE_ARMOR)
            .add(Attributes.ARMOR_TOUGHNESS, BASE_TOUGHNESS)
            .add(Attributes.ATTACK_KNOCKBACK, 0.55);
    }

    public void setOwner(HydraEntity owner) {
        this.ownerId = owner == null ? null : owner.getUUID();
        if (owner != null && !level().isClientSide) applyOwnerTuning(owner, false);
    }

    /** Applies the owning Hydra's live operator tuning to this already-spawned summon. */
    public void applyOwnerTuning(HydraEntity owner, boolean preserveHealthRatio) {
        if (owner == null || level().isClientSide) return;
        float ratio = getMaxHealth() <= 0.0f ? 1.0f : Math.max(0.0f, Math.min(1.0f, getHealth() / getMaxHealth()));
        var maxHealth = getAttribute(Attributes.MAX_HEALTH);
        var attack = getAttribute(Attributes.ATTACK_DAMAGE);
        var armor = getAttribute(Attributes.ARMOR);
        var toughness = getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (maxHealth != null) maxHealth.setBaseValue(BASE_MAX_HEALTH * owner.getSummonHealthScale());
        if (attack != null) attack.setBaseValue(BASE_ATTACK_DAMAGE * owner.getSummonDamageScale());
        if (armor != null) armor.setBaseValue(BASE_ARMOR * owner.getSummonArmorScale());
        if (toughness != null) toughness.setBaseValue(BASE_TOUGHNESS * owner.getSummonArmorScale());
        setHealth(preserveHealthRatio ? Math.max(1.0f, getMaxHealth() * ratio) : getMaxHealth());
    }

    public boolean isOwnedBy(HydraEntity owner) {
        return owner != null && ownerId != null && ownerId.equals(owner.getUUID());
    }

    private HydraEntity resolveOwner() {
        if (ownerId == null || !(level() instanceof ServerLevel serverLevel)) return null;
        Entity entity = serverLevel.getEntity(ownerId);
        return entity instanceof HydraEntity hydra ? hydra : null;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0f));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    public void tick() {
        super.tick();

        if (level() instanceof ServerLevel serverLevel) {
            HydraEntity owner = resolveOwner();
            if (owner == null || !owner.isAlive() || tickCount >= MAX_LIFETIME_TICKS) {
                discard();
                return;
            }

            // R19: every Hydra summon visibly carries the same purple corruption.
            // Keep this server-driven so all nearby clients see an identical aura.
            int particleInterval = tickCount <= SPAWN_LOCK_TICKS ? 2 : 5;
            if ((tickCount % particleInterval) == 0) {
                int count = tickCount <= SPAWN_LOCK_TICKS ? 6 : 2;
                serverLevel.sendParticles(ParticleTypes.DRAGON_BREATH,
                    getX(), getY() + 0.85, getZ(), count, 0.30, 0.55, 0.30, 0.008);
            }

            // Match the source spawn skill: movement speed is effectively zero for 40 ticks.
            if (tickCount <= SPAWN_LOCK_TICKS) {
                getNavigation().stop();
                setDeltaMovement(0.0, getDeltaMovement().y, 0.0);
            }

            boolean grounded = onGround();
            if (!wasOnGround && grounded && tickCount > SPAWN_LOCK_TICKS) {
                triggerAnim("main", "land");
            }
            wasOnGround = grounded;
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // R34: attacks, projectiles and lingering effects owned by this summon's Hydra are friendly fire.
        if (HydraFriendlyFire.isDamageFromOwner(source, ownerId)) return false;
        return super.hurt(source, amount);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        if (tickCount <= SPAWN_LOCK_TICKS) return false;
        if (!level().isClientSide) triggerAnim("main", "attack");
        return super.doHurtTarget(target);
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // Original MythicMobs minion has PreventOtherDrops: true.
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (ownerId != null) tag.putUUID("HydraOwner", ownerId);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        ownerId = tag.hasUUID("HydraOwner") ? tag.getUUID("HydraOwner") : null;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        AnimationController<HydraSummonMinionEntity> main = new AnimationController<>(this, "main", 3, state -> {
            if (tickCount <= SPAWN_LOCK_TICKS) return state.setAndContinue(SPAWN);
            if (!onGround()) return state.setAndContinue(AIR);
            return state.setAndContinue(state.isMoving() ? WALK : IDLE);
        });
        main.triggerableAnim("attack", ATTACK);
        main.triggerableAnim("land", LAND);
        controllers.add(main);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
