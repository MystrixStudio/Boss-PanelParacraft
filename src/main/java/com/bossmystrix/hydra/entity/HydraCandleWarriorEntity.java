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
 * R29 infected-purple adaptation of LittleRoom Archivist's Candle Warrior summon.
 * Only the summon itself is ported; none of the Archivist boss logic is required.
 */
public final class HydraCandleWarriorEntity extends Monster implements GeoEntity {
    public static final int SPAWN_LOCK_TICKS = 50;
    public static final int MAX_LIFETIME_TICKS = 20 * 55;
    public static final double BASE_MAX_HEALTH = 52.0;
    public static final double BASE_ATTACK_DAMAGE = 9.0;
    public static final double BASE_ARMOR = 12.0;
    public static final double BASE_TOUGHNESS = 3.0;


    private static final RawAnimation SPAWN = RawAnimation.begin().thenPlay("animation.hydra_candle_warrior.spawn");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.hydra_candle_warrior.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.hydra_candle_warrior.walk");
    private static final RawAnimation AIR = RawAnimation.begin().thenLoop("animation.hydra_candle_warrior.inair");
    private static final RawAnimation ATTACK_1 = RawAnimation.begin().thenPlay("animation.hydra_candle_warrior.attack_1");
    private static final RawAnimation ATTACK_2 = RawAnimation.begin().thenPlay("animation.hydra_candle_warrior.attack_2");
    private static final RawAnimation LAND = RawAnimation.begin().thenPlay("animation.hydra_candle_warrior.land");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private UUID ownerId;
    private boolean wasOnGround = true;

    public HydraCandleWarriorEntity(EntityType<? extends HydraCandleWarriorEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, BASE_MAX_HEALTH)
            .add(Attributes.ATTACK_DAMAGE, BASE_ATTACK_DAMAGE)
            .add(Attributes.MOVEMENT_SPEED, 0.34)
            .add(Attributes.FOLLOW_RANGE, 72.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.80)
            .add(Attributes.ARMOR, BASE_ARMOR)
            .add(Attributes.ARMOR_TOUGHNESS, BASE_TOUGHNESS)
            .add(Attributes.ATTACK_KNOCKBACK, 0.70);
    }

    public void setOwner(HydraEntity owner) {
        ownerId = owner == null ? null : owner.getUUID();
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
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.18, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.85));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 14.0f));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel serverLevel)) return;

        HydraEntity owner = resolveOwner();
        if (owner == null || !owner.isAlive() || tickCount >= MAX_LIFETIME_TICKS) {
            discard();
            return;
        }

        // Persistent corrupted-purple identity without turning the whole arena into particle spam.
        int interval = tickCount <= SPAWN_LOCK_TICKS ? 2 : 6;
        if ((tickCount % interval) == 0) {
            int count = tickCount <= SPAWN_LOCK_TICKS ? 7 : 2;
            serverLevel.sendParticles(ParticleTypes.DRAGON_BREATH,
                getX(), getY() + 1.0, getZ(), count, 0.36, 0.70, 0.36, 0.010);
        }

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

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // R34: attacks, projectiles and lingering effects owned by this summon's Hydra are friendly fire.
        if (HydraFriendlyFire.isDamageFromOwner(source, ownerId)) return false;
        return super.hurt(source, amount);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        if (tickCount <= SPAWN_LOCK_TICKS) return false;
        if (!level().isClientSide) triggerAnim("main", random.nextBoolean() ? "attack_1" : "attack_2");

        boolean hurt = super.doHurtTarget(target);
        if (hurt) {
            // Candle Warrior attacks are short-range pressure: a small pop-up and brief burn make
            // corner camping more dangerous without replacing the Hydra's main attacks.
            target.setRemainingFireTicks(Math.max(target.getRemainingFireTicks(), 40));
            if (target instanceof Player player) {
                var motion = player.getDeltaMovement();
                player.setDeltaMovement(motion.x, Math.max(motion.y, 0.38), motion.z);
                player.hurtMarked = true;
            }
        }
        return hurt;
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // Source pack uses PreventOtherDrops: true.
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
        AnimationController<HydraCandleWarriorEntity> main = new AnimationController<>(this, "main", 3, state -> {
            if (tickCount <= SPAWN_LOCK_TICKS) return state.setAndContinue(SPAWN);
            if (!onGround()) return state.setAndContinue(AIR);
            return state.setAndContinue(state.isMoving() ? WALK : IDLE);
        });
        main.triggerableAnim("attack_1", ATTACK_1);
        main.triggerableAnim("attack_2", ATTACK_2);
        main.triggerableAnim("land", LAND);
        controllers.add(main);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
