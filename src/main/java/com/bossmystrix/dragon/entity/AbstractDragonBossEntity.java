package com.bossmystrix.dragon.entity;

import com.bossmystrix.config.BossConfigManager;
import com.bossmystrix.dragon.control.DragonControlAction;
import com.bossmystrix.dragon.network.DragonControlOpenPayload;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import com.bossmystrix.dragon.network.DragonVfxDispatcher;
import com.bossmystrix.dragon.network.ThunderRenderVfxPayload;
import com.bossmystrix.dragon.registry.DragonBossSounds;
import com.bossmystrix.dragon.registry.DragonBossEntities;
import com.bossmystrix.hydra.registry.ModParticles;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Shared server-authoritative boss shell for the two imported Dragon 3 rigs.
 *
 * New dragons always spawn asleep. They never auto-wake from proximity or damage; an OP must use
 * the control panel. Once awake, AUTO IA can alternate between ground pursuit, true aerial orbit,
 * dives and landing. The visible animation is selected from the authored Add-On animation set.
 */
public abstract class AbstractDragonBossEntity extends Monster implements GeoEntity {
    private static final EntityDataAccessor<Integer> BOSS_STATE = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> AUTO_AI = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ACTION_ACTIVE = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> GROUND_SPRINTING = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.BOOLEAN);
    /** Crystal ground charge is synchronized so animation/panel never infer it from navigation jitter. */
    private static final EntityDataAccessor<Boolean> CRYSTAL_CHARGING = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.BOOLEAN);
    /** Crystal ground technique: 0=none, 1=idle, 3=sprint. Legacy id 2 is normalized to sprint. */
    private static final EntityDataAccessor<Integer> CRYSTAL_GROUND_TECHNIQUE = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.INT);
    /** OP-panel targeting mode: distribute compatible Crystal attacks across several players. */
    private static final EntityDataAccessor<Boolean> CRYSTAL_MULTI_TARGET = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.BOOLEAN);
    /** OP-panel testing mode: manual attacks may interrupt each other and do not keep attack cooldown. */
    private static final EntityDataAccessor<Boolean> CRYSTAL_NO_DELAY = SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * R74: dedicated synchronized damage value for the Dragon control panel/combat.
     * This deliberately does not depend on the vanilla ATTACK_DAMAGE attribute's ranged sanitizer.
     */
    private static final EntityDataAccessor<Float> LIVE_ATTACK_DAMAGE =
        SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.FLOAT);
    /** Thunder attack animation phase: 0 none, 1 start, 2 hold, 3 stop, 4 projectile ground, 5 projectile fly. */
    private static final EntityDataAccessor<Integer> THUNDER_ACTION_PHASE =
        SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.INT);
    /** Manual Thunder ground mode: 0 normal/auto, 1 idle, 2 run-orbit. */
    private static final EntityDataAccessor<Integer> THUNDER_GROUND_MODE =
        SynchedEntityData.defineId(AbstractDragonBossEntity.class, EntityDataSerializers.INT);

    // R54 Crystal animation set authored by the user in betterdragon.animation.json.
    // These names are deliberately simple and map 1:1 to the new Blockbench animation list.
    private static final RawAnimation CRYSTAL_SLEEP = RawAnimation.begin().thenLoop("sleep_hold");
    private static final RawAnimation CRYSTAL_WAKE = RawAnimation.begin().thenPlayAndHold("sleep_up");
    private static final RawAnimation CRYSTAL_IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation CRYSTAL_WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation CRYSTAL_SPRINT = RawAnimation.begin().thenLoop("sprint");
    // R67: use the complete Blockbench fly_idle clip baked to deterministic 30 FPS numeric
    // keyframes. This avoids Molang evaluator differences between Blockbench/Bedrock and GeckoLib
    // while preserving all 36 authored fly bones and the exact sampled pose curve.
    private static final RawAnimation CRYSTAL_FLY = RawAnimation.begin().thenLoop("fly_idle");
    // R67: use the canonical Blockbench/Bedrock dive clip by its original namespace. Missing
    // helper-only channels are harmless; GeckoLib applies all tracks whose bones exist.
    private static final RawAnimation CRYSTAL_DIVE = RawAnimation.begin().thenLoop("dive_blockbench_compatible");
    private static final RawAnimation CRYSTAL_PROJECTILE_FLY = RawAnimation.begin().thenPlay("attack_projectile_fly");
    private static final RawAnimation CRYSTAL_DEATH = RawAnimation.begin().thenPlayAndHold("death");

    private static final RawAnimation THUNDER_SLEEP = RawAnimation.begin().thenLoop("sleep_hold");
    private static final RawAnimation THUNDER_WAKE = RawAnimation.begin().thenPlayAndHold("Sleep_up");
    private static final RawAnimation THUNDER_IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation THUNDER_RUN = RawAnimation.begin().thenLoop("run");
    private static final RawAnimation THUNDER_FLY = RawAnimation.begin().thenLoop("fly");
    private static final RawAnimation THUNDER_FLY_UP = RawAnimation.begin().thenLoop("fly_up_composite");
    private static final RawAnimation THUNDER_FLY_DOWN = RawAnimation.begin().thenLoop("fly_down_composite");
    private static final RawAnimation THUNDER_DIVE = RawAnimation.begin().thenLoop("dive_composite");
    private static final RawAnimation THUNDER_ATTACK_START = RawAnimation.begin().thenPlayAndHold("fly_attack_start");
    private static final RawAnimation THUNDER_ATTACK_HOLD = RawAnimation.begin().thenLoop("fly_attack_hold");
    private static final RawAnimation THUNDER_ATTACK_STOP = RawAnimation.begin().thenPlayAndHold("fly_attack_stop");
    private static final RawAnimation THUNDER_PROJECTILE_GROUND = RawAnimation.begin().thenPlay("projectile");
    private static final RawAnimation THUNDER_PROJECTILE_FLY = RawAnimation.begin().thenPlay("fly_projectile_fly");
    private static final RawAnimation THUNDER_DEATH = RawAnimation.begin().thenPlayAndHold("death");
    // Full-body rage sequence derived from the authored Blockbench death motion, but without the final zero-scale disappearance.
    private static final RawAnimation THUNDER_RAGE_FORWARD = RawAnimation.begin().thenPlayAndHold("rage_forward");
    private static final RawAnimation THUNDER_RAGE_HOLD = RawAnimation.begin().thenLoop("rage_hold");
    private static final RawAnimation THUNDER_RAGE_REVERSE = RawAnimation.begin().thenPlayAndHold("rage_reverse");

    private final DragonKind dragonKind;
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossEvent;

    private int stateTicks;
    private double takeoffOriginY;
    private Vec3 diveTarget = Vec3.ZERO;
    private int attackCooldown;

    // R91: one immutable-at-spawn tuning snapshot. Config reloads never mutate an active fight.
    private boolean serverSpawnConfigInitialized;
    private double configuredFlightSpeed;
    private double configuredFlightHeight;
    private double configuredOrbitRadius;
    private double configuredTargetRange;
    private int configuredMaxConcurrentAttacks;
    private boolean configuredPanelFeedback;
    private int actionAnimationTicks;
    private PendingAction pendingAction = PendingAction.NONE;
    private int pendingActionAge;
    private int pendingTargetId = -1;
    private int crystalTargetCursor;
    /**
     * R71 tracker selection does not disable autonomous AI. While this lock is active, AUTO IA
     * keeps running movement/attacks but preserves the operator-selected target until it becomes
     * invalid (dead, removed or outside the combat radius).
     */
    private boolean crystalTrackerTargetLocked;
    private UUID crystalRecentAggressorUuid;
    private long crystalRecentAggressorExpiresAt;
    private static final int CRYSTAL_TRACKER_AGGRESSOR_MEMORY_TICKS = 100;
    private int customDeathTicks;
    private boolean deathAnimationStarted;
    private boolean deathExplosionFired;
    private boolean pendingActionAirborne;
    private int crystalGroundPulseCooldown;
    private final List<GroundRepulsionWave> crystalGroundWaves = new ArrayList<>();

    // R56 Crystal "mass" tuning. These are intentionally centralized variables so the visual
    // violence can be rebalanced without touching the charge state machine. A footfall always
    // emits a small pressure flash; the probability below controls the additional Hydra-style
    // radial detonation. Sprint is deliberately much more explosive than walk.
    private static final int CRYSTAL_WALK_FOOTFALL_INTERVAL = 7;
    private static final int CRYSTAL_SPRINT_FOOTFALL_INTERVAL = 4;
    private static final double CRYSTAL_WALK_STOMP_CHANCE = 0.38;
    private static final double CRYSTAL_SPRINT_STOMP_CHANCE = 0.72;
    private static final double CRYSTAL_WALK_STOMP_RADIUS = 6.8;
    private static final double CRYSTAL_SPRINT_STOMP_RADIUS = 10.8;
    private static final double CRYSTAL_WALK_STOMP_PUSH = 0.92;
    private static final double CRYSTAL_SPRINT_STOMP_PUSH = 0.92;

    // R55 committed Crystal formation-breaker charge. Direction is locked after a short wind-up so
    // the boss runs THROUGH a player cluster instead of circling around a moving navigation target.
    private Vec3 crystalChargeDirection = Vec3.ZERO;
    private Vec3 crystalChargeDestination = Vec3.ZERO;
    private int crystalChargeAge;
    private int crystalChargeMaxTicks;
    private int crystalChargeWindupTicks;
    private boolean crystalChargeSprint;
    private boolean crystalChargeManual;
    private final Set<UUID> crystalChargeHitPlayers = new HashSet<>();
    private int crystalSprintFootfallCount;

    // R71 ledge protection. Crystal is too large to safely sprint across missing floor.
    // While charging, the boss samples a corridor across its hitbox and several blocks ahead.
    // Missing support converts the ground charge into TAKEOFF before the hitbox reaches the edge.
    private static final double CRYSTAL_CHARGE_LEDGE_LOOKAHEAD = 8.0;

    // R76: wider, faster and more player-directed Crystal attacks.
    private static final double CRYSTAL_ATTACK_RADIUS_SCALE = 1.25;
    private static final double CRYSTAL_STRIKE_DELAY_SCALE = 0.60;
    private static final double CRYSTAL_STRIKE_TARGET_SEARCH = 30.0;
    private static final double CRYSTAL_STRIKE_MAX_SNAP = 9.0;
    private static final double CRYSTAL_PROJECTILE_SPEED_SCALE = 1.25;

    // R77 simultaneous attack director. A primary body-animation/action may keep running while
    // independent projectile and arena-pressure layers overlap it. Secondary attacks never start
    // another animation controller, preventing multiple clips from fighting over the same bones.
    private static final int CRYSTAL_CONCURRENT_MIN_DELAY = 24;
    private static final int CRYSTAL_CONCURRENT_MAX_DELAY = 38;
    private static final int CRYSTAL_CONCURRENT_MAX_EVENTS_SMALL = 1;
    private static final int CRYSTAL_CONCURRENT_MAX_EVENTS_RAID = 2;
    private static final int CRYSTAL_CONCURRENT_MAX_LAYERS = 2;

    private static final double CRYSTAL_CHARGE_MAX_SAFE_DROP = 3.5;

    // R57 raid techniques. Barrage uses physical BossMystrix Crystal orbs with NoopRenderer +
    // client particle/Veil rendering, while meteor aftershocks are delayed expanding rings.
    private int crystalAftershockTicks;
    private int crystalAftershockStage;
    private Vec3 crystalAftershockOrigin = Vec3.ZERO;

    // R59 arena-control timeline. Each strike is telegraphed first and resolved server-side later.
    // The list is per-boss/action and is hard-capped to avoid pathological raid packet/entity spam.
    private final List<CrystalArenaStrike> crystalArenaStrikes = new ArrayList<>();
    private Vec3 crystalPatternCenter = Vec3.ZERO;
    private double crystalPatternAngle;
    private int crystalPatternVariant;
    private static final int MAX_CRYSTAL_ARENA_STRIKES = 160;
    private int crystalConstructVisualCounter;
    private int crystalConcurrentAttackCooldown;
    private int crystalConcurrentEventsThisAction;
    private int crystalConcurrentPatternSerial;

    // Thunder runtime: ground run/orbit rains meteors; queued impacts/projectiles are server-authoritative.
    private final List<ThunderMeteorStrike> thunderMeteorStrikes = new ArrayList<>();
    private final List<ThunderProjectileStrike> thunderProjectileStrikes = new ArrayList<>();
    private final List<ThunderRealityZone> thunderRealityZones = new ArrayList<>();
    private final List<ThunderDelayedBurst> thunderDelayedBursts = new ArrayList<>();
    private int thunderMeteorCooldown;
    private double thunderRunAngle;
    private Vec3 thunderLockedActionPosition = Vec3.ZERO;
    private int thunderVolleyCursor;
    // R83 Thunder Reality Cataclysm director. A primary technique can keep its Blockbench animation
    // while independent support layers (lances, glyphs, shards, webs) overlap without touching bones.
    private int thunderConcurrentCooldown;
    private int thunderConcurrentEventsThisAction;
    private int thunderScriptedTechnique;
    private Vec3 thunderDashDirection = Vec3.ZERO;

    // R87 Thunder audio fatigue guard. Attack layers can overlap heavily, so one boss may emit
    // only one non-vocal attack cue every few ticks. Roars/hurt/death voices bypass this limiter.
    private long lastThunderAttackSfxTick = Long.MIN_VALUE;

    // Client-only visual turn signal used to reproduce Bedrock's ground_cw/ground_ccw overlay.
    // It is intentionally not network data: entity yaw is already synchronized by vanilla.
    private float previousVisualYaw;
    private float visualTurnVelocity;
    private boolean visualYawInitialized;

    private void playThunderAttackSfx(ServerLevel level, double x, double y, double z,
                                      SoundEvent sound, float requestedVolume, float pitch) {
        if (dragonKind != DragonKind.THUNDER) return;
        long now = level.getGameTime();
        int minGap = sound == DragonBossSounds.THUNDER_PROJECTILE ? 3
            : sound == DragonBossSounds.THUNDER_CHARGE || sound == DragonBossSounds.THUNDER_BEAM_HOLD ? 4
            : 2;
        if (lastThunderAttackSfxTick != Long.MIN_VALUE && now - lastThunderAttackSfxTick < minGap) return;
        lastThunderAttackSfxTick = now;

        // R85 fixed-range events preserve long-distance hearing independently of this perceived volume.
        float cap = sound == DragonBossSounds.THUNDER_PROJECTILE ? 1.15f
            : sound == DragonBossSounds.THUNDER_CHARGE || sound == DragonBossSounds.THUNDER_BEAM_HOLD ? 1.20f
            : 1.35f;
        level.playSound(null, x, y, z, sound, SoundSource.HOSTILE, Math.min(requestedVolume, cap), pitch);
    }

    private enum PendingAction {
        NONE, BREATH, PROJECTILE, BITE, SPECIAL,
        CRYSTAL_BARRAGE, CRYSTAL_REPULSION, CRYSTAL_METEOR_STORM, CRYSTAL_CROSSFIRE,
        CRYSTAL_CARPET_BOMB, CRYSTAL_HUNTER_BURST, CRYSTAL_NOVA, CRYSTAL_SPIRAL_STORM,
        CRYSTAL_SKYFALL_BARRAGE, CRYSTAL_SAFE_ZONE_COLLAPSE, CRYSTAL_SECTOR_COLLAPSE,
        CRYSTAL_CLOSING_RING, CRYSTAL_FAULT_LINES, CRYSTAL_ROTATING_CROSS,
        CRYSTAL_MOVING_WALL, CRYSTAL_GRID_EXECUTION, CRYSTAL_MINES, CRYSTAL_CATACLYSM,
        THUNDER_MULTISHOT, THUNDER_RAGE_BARRAGE, THUNDER_REALITY_LIFT, THUNDER_SKY_RAIN, THUNDER_REALITY_CROWN,
        THUNDER_SCRIPTED
    }

    protected AbstractDragonBossEntity(EntityType<? extends Monster> type, Level level, DragonKind dragonKind) {
        super(type, level);
        this.dragonKind = dragonKind;
        this.setCustomName(dragonKind.displayComponent());
        this.setCustomNameVisible(false);
        this.entityData.set(LIVE_ATTACK_DAMAGE, (float) dragonKind.attackDamage());
        this.configuredFlightSpeed = dragonKind.flightSpeed();
        this.configuredFlightHeight = dragonKind == DragonKind.THUNDER ? 34.0 : 40.0;
        this.configuredOrbitRadius = dragonKind == DragonKind.THUNDER ? 23.0 : 31.0;
        this.configuredTargetRange = 160.0;
        this.configuredMaxConcurrentAttacks = dragonKind == DragonKind.THUNDER ? 3 : 2;
        this.configuredPanelFeedback = false;
        this.xpReward = 0;
        this.setPersistenceRequired();
        this.noCulling = true;
        this.bossEvent = new ServerBossEvent(dragonKind.displayComponent(), dragonKind.bossBarColor(), BossEvent.BossBarOverlay.PROGRESS);
        this.bossEvent.setVisible(false);
    }

    public static AttributeSupplier.Builder createAttributes(DragonKind kind) {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, kind.maxHealth())
            .add(Attributes.ATTACK_DAMAGE, kind.attackDamage())
            .add(Attributes.MOVEMENT_SPEED, kind == DragonKind.THUNDER ? 0.36 : 0.30)
            .add(Attributes.FOLLOW_RANGE, 96.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    public DragonKind dragonKind() { return dragonKind; }
    public DragonBossState bossState() { return DragonBossState.byId(entityData.get(BOSS_STATE)); }
    public boolean isSleepingBoss() { return bossState() == DragonBossState.SLEEPING; }
    public boolean isAutoAiEnabled() { return entityData.get(AUTO_AI); }
    public boolean isGroundSprinting() { return entityData.get(GROUND_SPRINTING); }
    public boolean isCrystalCharging() { return entityData.get(CRYSTAL_CHARGING); }
    public int crystalGroundTechnique() { return entityData.get(CRYSTAL_GROUND_TECHNIQUE); }
    public boolean isCrystalMultiTargetEnabled() { return entityData.get(CRYSTAL_MULTI_TARGET); }
    public boolean isCrystalNoDelayEnabled() { return entityData.get(CRYSTAL_NO_DELAY); }
    public boolean hasActiveAction() { return entityData.get(ACTION_ACTIVE); }
    public int bossStateId() { return bossState().id(); }
    public String bossStateLabel() { return bossState().label(); }
    public int thunderActionPhase() { return entityData.get(THUNDER_ACTION_PHASE); }
    public int thunderGroundMode() { return entityData.get(THUNDER_GROUND_MODE); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BOSS_STATE, DragonBossState.SLEEPING.id());
        builder.define(AUTO_AI, true);
        builder.define(ACTION_ACTIVE, false);
        builder.define(GROUND_SPRINTING, false);
        builder.define(CRYSTAL_CHARGING, false);
        builder.define(CRYSTAL_GROUND_TECHNIQUE, 0);
        builder.define(CRYSTAL_MULTI_TARGET, true);
        builder.define(CRYSTAL_NO_DELAY, false);
        builder.define(LIVE_ATTACK_DAMAGE, 0.0f);
        builder.define(THUNDER_ACTION_PHASE, 0);
        builder.define(THUNDER_GROUND_MODE, 0);
    }

    @Override
    protected void registerGoals() {
        // Deliberately manual: vanilla ground goals cannot safely own the same locomotion state as
        // our aerial state machine. Ground navigation is requested explicitly from serverAiStep().
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public boolean isPushable() {
        return !isSleepingBoss() && super.isPushable();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        // R100: giant animated bosses are intentionally visible from very far away.
        // Do not couple this to the physical 8.4x8 collision box: the x2 wing rig extends
        // tens of blocks beyond it and may be partially outside the camera frustum while
        // the visible model is still on screen. 128 chunks = 2048 blocks.
        double max = 128.0 * 16.0;
        return distance < max * max;
    }

    /**
     * R78: Crystal flight/dive/landing is scripted movement. It must never lose boss health from
     * vanilla fall-distance bookkeeping when descending to the floor or finishing a dive.
     */
    @Override
    public boolean causeFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        if (bossState().airborne() || bossState() == DragonBossState.DIVING) {
            resetFallDistance();
            return false;
        }
        return super.causeFallDamage(fallDistance, damageMultiplier, damageSource);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean result = super.hurt(source, amount);
        if (!result || dragonKind != DragonKind.CRYSTAL || level().isClientSide) return result;
        if (source.getEntity() instanceof ServerPlayer attacker
            && attacker.isAlive() && !attacker.isSpectator() && !attacker.getAbilities().instabuild) {
            crystalRecentAggressorUuid = attacker.getUUID();
            crystalRecentAggressorExpiresAt = level().getGameTime() + CRYSTAL_TRACKER_AGGRESSOR_MEMORY_TICKS;
            DragonBossState state = bossState();
            if (state != DragonBossState.SLEEPING && state != DragonBossState.WAKING) {
                crystalTrackerTargetLocked = true;
                setTarget(attacker);
            }
        }
        return result;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        DragonBossState state = bossState();
        if (state == DragonBossState.SLEEPING) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer && serverPlayer.hasPermissions(2)) {
            ServerPlayNetworking.send(serverPlayer, new DragonControlOpenPayload(getId()));
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && !serverSpawnConfigInitialized) {
            BossConfigManager.applyToDragon(this);
        }
        if (level().isClientSide) {
            updateClientTurnSignal();
            return;
        }
        bossEvent.setProgress(Mth.clamp(getHealth() / Math.max(1.0f, getMaxHealth()), 0.0f, 1.0f));
        bossEvent.setVisible(isAlive() && bossState() != DragonBossState.SLEEPING);
        if (!isAlive()) return;
        serverStateTick((ServerLevel) level());
    }

    private void updateClientTurnSignal() {
        float yaw = getYRot();
        if (!visualYawInitialized) {
            previousVisualYaw = yaw;
            visualYawInitialized = true;
            visualTurnVelocity = 0.0f;
            return;
        }
        float delta = Mth.wrapDegrees(yaw - previousVisualYaw);
        previousVisualYaw = yaw;
        visualTurnVelocity = Mth.lerp(0.28f, visualTurnVelocity, delta);
        if (Math.abs(visualTurnVelocity) < 0.08f) visualTurnVelocity = 0.0f;
    }

    private void serverStateTick(ServerLevel level) {
        stateTicks++;
        if (crystalGroundPulseCooldown > 0) crystalGroundPulseCooldown--;
        if (crystalConcurrentAttackCooldown > 0) crystalConcurrentAttackCooldown--;
        if (dragonKind == DragonKind.CRYSTAL) {
            if (bossState().airborne() || bossState() == DragonBossState.DIVING) resetFallDistance();
            tickCrystalGroundWaves(level);
            if (!crystalArenaStrikes.isEmpty()) tickQueuedCrystalArenaStrikes(level);
        }
        if (attackCooldown > 0) attackCooldown--;
        if (dragonKind == DragonKind.THUNDER) {
            if (thunderMeteorCooldown > 0) thunderMeteorCooldown--;
            if (!thunderMeteorStrikes.isEmpty()) tickThunderMeteorStrikes(level);
            if (!thunderProjectileStrikes.isEmpty()) tickThunderProjectileStrikes(level);
            if (!thunderRealityZones.isEmpty()) tickThunderRealityZones(level);
            if (!thunderDelayedBursts.isEmpty()) tickThunderDelayedBursts(level);
        }
        if (actionAnimationTicks > 0) {
            actionAnimationTicks--;
            pendingActionAge++;
            tickActionTimeline(level);
            if (actionAnimationTicks == 0) clearAction();
        }
        if (dragonKind == DragonKind.CRYSTAL && crystalAftershockTicks > 0) tickCrystalMeteorAftershocks(level);

        DragonBossState state = bossState();
        tickBedrockMovementAudio(level, state);

        if (state == DragonBossState.SLEEPING) {
            setNoGravity(false);
            getNavigation().stop();
            setTarget(null);
            setDeltaMovement(Vec3.ZERO);
            setXRot(0.0f);
            yHeadRot = yBodyRot;
            entityData.set(GROUND_SPRINTING, false);
            clearCrystalCharge(false);
            crystalGroundWaves.clear();
            crystalArenaStrikes.clear();
            crystalConcurrentAttackCooldown = 0;
            crystalConcurrentEventsThisAction = 0;
            if (dragonKind == DragonKind.THUNDER) {
                entityData.set(THUNDER_ACTION_PHASE, 0);
                entityData.set(THUNDER_GROUND_MODE, 0);
                thunderMeteorStrikes.clear();
                thunderProjectileStrikes.clear();
                restoreThunderRealityZones(level);
                thunderDelayedBursts.clear();
                thunderLockedActionPosition = Vec3.ZERO;
            }
            return;
        }

        if (state == DragonBossState.WAKING) {
            setNoGravity(false);
            getNavigation().stop();
            setDeltaMovement(Vec3.ZERO);
            setXRot(0.0f);
            yHeadRot = yBodyRot;
            if (stateTicks >= wakeTicks()) transitionTo(DragonBossState.GROUND);
            return;
        }

        LivingEntity target;
        if (isAutoAiEnabled()) {
            // R71: tracker and AUTO IA are independent. A tracker-selected player stays locked
            // while movement, flight and attack decisions continue autonomously.
            if (dragonKind == DragonKind.CRYSTAL && crystalTrackerTargetLocked && !validTarget(getTarget())) {
                crystalTrackerTargetLocked = false;
            }
            boolean keepTrackedTarget = dragonKind == DragonKind.CRYSTAL
                && crystalTrackerTargetLocked && validTarget(getTarget());
            boolean refreshCrowd = dragonKind == DragonKind.CRYSTAL
                && !crystalTrackerTargetLocked && (tickCount % 30) == 0;
            target = keepTrackedTarget
                ? getTarget()
                : ((!refreshCrowd && validTarget(getTarget())) ? getTarget() : chooseTarget(level));
            if (target != getTarget()) setTarget(target);
        } else {
            target = validTarget(getTarget()) ? getTarget() : null;
            // Manual Crystal WALK/SPRINT panel techniques still need a crowd target even with AUTO IA off.
            if (dragonKind == DragonKind.CRYSTAL && crystalGroundTechnique() >= 2 && target == null) {
                target = chooseTarget(level);
                if (target != null) setTarget(target);
            }
        }

        if (target != null) aimHeadAt(target);
        else relaxHead();

        if (!isAutoAiEnabled()) {
            if (dragonKind == DragonKind.THUNDER && state == DragonBossState.GROUND && thunderGroundMode() == 2) {
                LivingEntity runTarget = validTarget(target) ? target : chooseTarget(level);
                if (runTarget != null) setTarget(runTarget);
                tickThunderGroundRun(level, runTarget);
                return;
            }
            if (state == DragonBossState.GROUND) {
                if (dragonKind == DragonKind.CRYSTAL && crystalGroundTechnique() != 0) {
                    tickCrystalManualGround(level, target);
                } else {
                    getNavigation().stop();
                    entityData.set(GROUND_SPRINTING, false);
                    setDeltaMovement(getDeltaMovement().multiply(0.35, 1.0, 0.35));
                }
                return;
            }
            if (state == DragonBossState.FLYING) {
                getNavigation().stop();
                setNoGravity(true);
                setDeltaMovement(getDeltaMovement().scale(0.72).add(0.0, 0.012, 0.0));
                return;
            }
        }

        switch (state) {
            case GROUND -> tickGround(level, target);
            case TAKEOFF -> tickTakeoff(target);
            case FLYING -> tickFlying(level, target);
            case DIVING -> tickDive(level, target);
            case LANDING -> tickLanding(level);
            default -> { }
        }
    }

    /**
     * OP-panel manual Crystal techniques. They deliberately disable autonomous attacks while still
     * running the same crowd-separation movement and repulsion-wave mechanics as the real AI.
     */
    private void tickCrystalManualGround(ServerLevel level, LivingEntity target) {
        int technique = crystalGroundTechnique();
        setNoGravity(false);
        getNavigation().stop();

        if (technique == 1) {
            clearCrystalCharge(false);
            entityData.set(GROUND_SPRINTING, false);
            setDeltaMovement(getDeltaMovement().multiply(0.18, 1.0, 0.18));
            return;
        }

        boolean sprint = technique >= 2;
        if (!isCrystalCharging()) {
            LivingEntity chargeTarget = validTarget(target) ? target : chooseTarget(level);
            if (chargeTarget == null || !beginCrystalGroundCharge(level, chargeTarget, sprint, true)) {
                entityData.set(CRYSTAL_GROUND_TECHNIQUE, 1);
                return;
            }
        }
        tickCrystalGroundCharge(level);
    }

    private void tickGround(ServerLevel level, LivingEntity target) {
        setNoGravity(false);
        if (target == null) {
            getNavigation().stop();
            entityData.set(GROUND_SPRINTING, false);
            return;
        }

        double distance = distanceTo(target);
        if (dragonKind == DragonKind.CRYSTAL) {
            // Never hand Crystal ground movement to path navigation: a huge x2 hitbox trying to
            // continuously path to a moving player is what produced the endless turning.
            getNavigation().stop();
            if (!isCrystalCharging()) {
                if (attackCooldown > 0) {
                    entityData.set(GROUND_SPRINTING, false);
                    setDeltaMovement(getDeltaMovement().multiply(0.18, 1.0, 0.18));
                    face(target.position());
                    return;
                }
                int crowd = countPlayersNear(level, position(), 13.0);
                if (crowd >= 7 && random.nextFloat() < 0.40f) {
                    boolean started = random.nextBoolean() ? performCrystalRepulsion(level) : performCrystalNova(level);
                    if (started) return;
                }
                // R62: Crystal no longer uses the walk locomotion. Every committed ground
                // charge uses the authored sprint clip and the violent sprint physics/VFX.
                beginCrystalGroundCharge(level, target, true, false);
            }
            tickCrystalGroundCharge(level);
        } else {
            tickThunderGroundRun(level, target);
        }

        if (dragonKind == DragonKind.THUNDER) {
            tickThunderConcurrentAttackDirector(level);
            if (isAutoAiEnabled() && attackCooldown == 0 && canStartAction() && distance < 72.0) {
                // R83: exactly ten terrestrial techniques. The dragon keeps real RUN locomotion and
                // several techniques deliberately drive it through the middle of the player group.
                performThunderGroundTechnique(level, 1 + random.nextInt(10));
            }
        }
        // Thunder spends a meaningful land phase before reclaiming the sky; Crystal keeps its own timing.
        if (isAutoAiEnabled() && attackCooldown == 0 && !hasActiveAction()
            && stateTicks >= (dragonKind == DragonKind.THUNDER ? 210 : 165)) beginTakeoff();
    }

    /** Thunder ground locomotion: wide orbit around the player group, playable camera pressure and sky meteors. */
    private void tickThunderGroundRun(ServerLevel level, LivingEntity target) {
        if (dragonKind != DragonKind.THUNDER) return;
        setNoGravity(false);
        getNavigation().stop();
        entityData.set(GROUND_SPRINTING, true);
        if (target == null || !validTarget(target)) {
            setDeltaMovement(getDeltaMovement().multiply(0.35, 1.0, 0.35));
            return;
        }

        thunderRunAngle += 0.045;
        double orbitRadius = 17.0;
        Vec3 center = target.position();
        Vec3 desired = new Vec3(
            center.x + Math.cos(thunderRunAngle) * orbitRadius,
            getY(),
            center.z + Math.sin(thunderRunAngle) * orbitRadius);
        Vec3 delta = desired.subtract(position()).multiply(1.0, 0.0, 1.0);
        if (delta.lengthSqr() > 0.001) {
            Vec3 wanted = delta.normalize().scale(0.72);
            Vec3 current = getDeltaMovement();
            setDeltaMovement(current.x * 0.50 + wanted.x * 0.50, current.y, current.z * 0.50 + wanted.z * 0.50);
            face(position().add(wanted));
        }

        Vec3 forward = getDeltaMovement().multiply(1.0, 0.0, 1.0);
        if (forward.lengthSqr() > 1.0e-4) {
            forward = forward.normalize();
            Vec3 ahead = position().add(forward.scale(7.5));
            if (!hasThunderGroundSupport(level, ahead)) {
                beginTakeoff();
                return;
            }
        }

        if ((tickCount & 7) == 0) {
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_RUN_STEP, 7, 0.72f);
        }
        if (thunderMeteorCooldown <= 0) {
            queueThunderRunMeteors(level);
            thunderMeteorCooldown = 22 + random.nextInt(9);
        }
    }

    private boolean hasThunderGroundSupport(ServerLevel level, Vec3 point) {
        BlockPos base = BlockPos.containing(point.x, getY() - 0.15, point.z);
        for (int down = 1; down <= 4; down++) {
            BlockPos pos = base.below(down);
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }

    private void queueThunderRunMeteors(ServerLevel level) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        players.sort(Comparator.comparingDouble(this::distanceToSqr));
        int count = Math.min(players.size(), players.size() >= 12 ? 6 : players.size() >= 4 ? 4 : 3);
        long now = level.getGameTime();
        for (int i = 0; i < count; i++) {
            ServerPlayer player = players.get((i + random.nextInt(players.size())) % players.size());
            Vec3 predicted = player.position().add(player.getDeltaMovement().multiply(5.0, 0.0, 5.0));
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(predicted.x), Mth.floor(predicted.z));
            Vec3 ground = new Vec3(predicted.x, y + 0.10, predicted.z);
            int delay = 28 + i * 3;
            thunderMeteorStrikes.add(new ThunderMeteorStrike(ground, now + delay, 5.2));
            Vec3 sky = ground.add((random.nextDouble() - 0.5) * 8.0, 56.0 + random.nextDouble() * 22.0, (random.nextDouble() - 0.5) * 8.0);
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.METEOR_WARNING, sky, ground,
                delay, 1.15f, random.nextInt());
        }
    }

    private void tickThunderMeteorStrikes(ServerLevel level) {
        long now = level.getGameTime();
        for (int i = thunderMeteorStrikes.size() - 1; i >= 0; i--) {
            ThunderMeteorStrike strike = thunderMeteorStrikes.get(i);
            if (now < strike.impactGameTime) continue;
            resolveThunderMeteor(level, strike);
            thunderMeteorStrikes.remove(i);
        }
    }

    private void resolveThunderMeteor(ServerLevel level, ThunderMeteorStrike strike) {
        Vec3 c = strike.center;
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.METEOR_IMPACT, c, c, 20, 1.55f, random.nextInt());
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_METEOR, 12, 1.18f);
        playThunderAttackSfx(level, c.x, c.y, c.z, DragonBossSounds.THUNDER_ATTACK, 2.35f, 0.82f);
        AABB area = new AABB(c.x - strike.radius, c.y - 2.0, c.z - strike.radius,
            c.x + strike.radius, c.y + 5.0, c.z + strike.radius);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 flat = player.position().subtract(c).multiply(1.0, 0.0, 1.0);
            if (flat.lengthSqr() > strike.radius * strike.radius) continue;
            player.hurt(level.damageSources().mobAttack(this), (float)(liveAttackDamage() * 0.72));
            if (flat.lengthSqr() > 0.001) {
                Vec3 push = flat.normalize().scale(0.62);
                player.push(push.x, 0.16, push.z);
            }
        }
    }

    private void tickThunderProjectileStrikes(ServerLevel level) {
        long now = level.getGameTime();
        for (int i = thunderProjectileStrikes.size() - 1; i >= 0; i--) {
            ThunderProjectileStrike strike = thunderProjectileStrikes.get(i);
            if (now < strike.impactGameTime) continue;
            resolveThunderProjectile(level, strike);
            thunderProjectileStrikes.remove(i);
        }
    }

    private void resolveThunderProjectile(ServerLevel level, ThunderProjectileStrike strike) {
        Vec3 impact = strike.impact;
        DragonVfxDispatcher.thunder(this, strike.impactEffect,
            impact, impact, strike.impactEffect == ThunderRenderVfxPayload.REALITY_COLLAPSE ? 18 : 12,
            strike.impactEffect == ThunderRenderVfxPayload.REALITY_COLLAPSE ? 1.72f : 1.24f, random.nextInt());
        playThunderAttackSfx(level, impact.x, impact.y, impact.z, DragonBossSounds.THUNDER_ATTACK,
            strike.impactEffect == ThunderRenderVfxPayload.REALITY_COLLAPSE ? 2.15f : 1.75f,
            strike.impactEffect == ThunderRenderVfxPayload.REALITY_COLLAPSE ? 0.82f : 1.08f);

        double radius = strike.radius;
        AABB area = new AABB(impact.x - radius, impact.y - radius, impact.z - radius,
            impact.x + radius, impact.y + radius, impact.z + radius);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            if (player.position().add(0.0, player.getBbHeight() * 0.5, 0.0).distanceToSqr(impact) > radius * radius) continue;
            player.hurt(level.damageSources().mobAttack(this), (float)(liveAttackDamage() * strike.damageScale));
        }
    }


    private void tickThunderRealityZones(ServerLevel level) {
        for (int i = thunderRealityZones.size() - 1; i >= 0; i--) {
            ThunderRealityZone zone = thunderRealityZones.get(i);
            zone.age++;

            // Lift in visible one-block pulses so the floor itself rises rather than teleporting.
            if (zone.age <= 24 && zone.age % 4 == 0 && zone.currentOffset < zone.liftHeight) {
                moveThunderRealityZone(level, zone, 1);
            }
            // Hold the stolen floor in the air long enough for players to process the danger.
            if (zone.age == 28) {
                Vec3 top = zone.center.add(0.0, zone.liftHeight + 1.0, 0.0);
                DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_LIFT,
                    zone.center, top, 44, 1.85f, random.nextInt());
            }
            // Then drop it in deliberate steps. The final restoration is exact and world-safe.
            if (zone.age >= 58 && zone.age <= 86 && zone.age % 4 == 2 && zone.currentOffset > 0) {
                moveThunderRealityZone(level, zone, -1);
            }
            if (zone.age >= 90 || zone.currentOffset == 0 && zone.age >= 62) {
                restoreThunderRealityZone(level, zone);
                resolveThunderRealityDrop(level, zone.center, 9.0, 1.00f);
                thunderRealityZones.remove(i);
            }
        }
    }

    private void moveThunderRealityZone(ServerLevel level, ThunderRealityZone zone, int direction) {
        int nextOffset = Mth.clamp(zone.currentOffset + direction, 0, zone.liftHeight);
        if (nextOffset == zone.currentOffset) return;

        for (ThunderRealityBlock block : zone.blocks) {
            if (block.disabled) continue;
            BlockPos current = block.original.above(zone.currentOffset);
            BlockPos next = block.original.above(nextOffset);
            BlockState currentState = level.getBlockState(current);
            if (!currentState.equals(block.state)) {
                block.disabled = true;
                continue;
            }
            BlockState destination = level.getBlockState(next);
            if (!destination.isAir() && !next.equals(block.original)) {
                block.disabled = true;
                continue;
            }
            level.setBlock(current, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(next, block.state, 3);
        }

        // R83: the platform is real gameplay geometry. Players whose feet are on top of the moved
        // 5x5 section are carried by the exact same one-block delta instead of merely receiving a jump.
        // This also carries them back down if they remain standing on the returning platform.
        double platformTop = zone.center.y + zone.currentOffset;
        AABB carryArea = new AABB(zone.center.x - 3.15, platformTop - 2.0, zone.center.z - 3.15,
            zone.center.x + 3.15, platformTop + 3.25, zone.center.z + 3.15);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, carryArea,
            pl -> pl.isAlive() && !pl.isSpectator() && !pl.getAbilities().instabuild)) {
            // Use the exact column under the player's feet instead of the zone-average Y. This keeps
            // the rider attached even when the captured 5x5 floor was created on slightly uneven terrain.
            int px = Mth.floor(player.getX());
            int pz = Mth.floor(player.getZ());
            double surfaceY = Double.NaN;
            for (ThunderRealityBlock block : zone.blocks) {
                if (block.disabled || block.original.getX() != px || block.original.getZ() != pz) continue;
                surfaceY = block.original.getY() + zone.currentOffset + 1.0;
                break;
            }
            if (Double.isNaN(surfaceY)) continue;
            double feetDelta = player.getY() - surfaceY;
            if (feetDelta < -0.40 || feetDelta > 0.72) continue;
            player.setPos(player.getX(), player.getY() + direction, player.getZ());
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, direction > 0 ? Math.max(0.08, motion.y) : Math.min(0.0, motion.y), motion.z);
            player.fallDistance = 0.0f;
        }
        zone.currentOffset = nextOffset;
    }

    private void restoreThunderRealityZone(ServerLevel level, ThunderRealityZone zone) {
        for (ThunderRealityBlock block : zone.blocks) {
            for (int y = zone.liftHeight; y >= 1; y--) {
                BlockPos floating = block.original.above(y);
                if (level.getBlockState(floating).equals(block.state)) {
                    level.setBlock(floating, Blocks.AIR.defaultBlockState(), 3);
                    break;
                }
            }
            level.setBlock(block.original, block.state, 3);
        }
        zone.currentOffset = 0;
    }

    private void restoreThunderRealityZones(ServerLevel level) {
        for (ThunderRealityZone zone : thunderRealityZones) restoreThunderRealityZone(level, zone);
        thunderRealityZones.clear();
    }

    private void resolveThunderRealityDrop(ServerLevel level, Vec3 center, double radius, float damageScale) {
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_DROP,
            center, center.add(0.0, 0.1, 0.0), 34, 2.15f, random.nextInt());
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_REALITY, 18, 1.82f);
        playThunderAttackSfx(level, center.x, center.y, center.z, DragonBossSounds.THUNDER_ATTACK, 3.2f, 0.64f);
        AABB area = new AABB(center.x - radius, center.y - 3.0, center.z - radius,
            center.x + radius, center.y + 8.0, center.z + radius);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            pl -> pl.isAlive() && !pl.isSpectator() && !pl.getAbilities().instabuild)) {
            Vec3 flat = player.position().subtract(center).multiply(1.0, 0.0, 1.0);
            if (flat.lengthSqr() > radius * radius) continue;
            player.hurt(level.damageSources().mobAttack(this), (float)(liveAttackDamage() * damageScale));
            if (flat.lengthSqr() > 0.001) {
                Vec3 push = flat.normalize().scale(0.82);
                player.push(push.x, 0.24, push.z);
            }
        }
    }

    private boolean performThunderRealityLift(ServerLevel level) {
        if (dragonKind != DragonKind.THUNDER || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        List<ServerPlayer> targets = crystalCombatPlayers(level);
        if (targets.isEmpty()) return false;
        targets.sort(Comparator.comparingDouble(this::distanceToSqr));
        int zones = Math.min(targets.size(), targets.size() >= 12 ? 4 : targets.size() >= 5 ? 3 : 2);
        int created = 0;
        for (int i = 0; i < zones; i++) {
            ServerPlayer target = targets.get((i * 3 + thunderVolleyCursor) % targets.size());
            ThunderRealityZone zone = createThunderRealityZone(level, target.position(), 5 + random.nextInt(3));
            if (zone != null) {
                thunderRealityZones.add(zone);
                created++;
            }
        }
        thunderVolleyCursor++;
        if (created == 0) return false;
        beginAction(PendingAction.THUNDER_REALITY_LIFT, 112, targets.get(0));
        entityData.set(THUNDER_ACTION_PHASE, 1);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_REALITY, 112, 1.55f);
        playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_ATTACK, 2.8f, 0.58f);
        attackCooldown = Math.max(attackCooldown, 190);
        return true;
    }

    private ThunderRealityZone createThunderRealityZone(ServerLevel level, Vec3 around, int liftHeight) {
        int cx = Mth.floor(around.x);
        int cz = Mth.floor(around.z);
        List<ThunderRealityBlock> blocks = new ArrayList<>();
        double avgY = 0.0;
        int counted = 0;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx + dx, cz + dz) - 1;
                BlockPos pos = new BlockPos(cx + dx, top, cz + dz);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) continue;
                if (state.is(Blocks.BEDROCK) || state.getDestroySpeed(level, pos) < 0.0f) continue;
                boolean clear = true;
                for (int y = 1; y <= liftHeight; y++) {
                    if (!level.getBlockState(pos.above(y)).isAir()) { clear = false; break; }
                }
                if (!clear) continue;
                blocks.add(new ThunderRealityBlock(pos.immutable(), state));
                avgY += pos.getY() + 1.0;
                counted++;
            }
        }
        if (blocks.size() < 6) return null;
        Vec3 center = new Vec3(cx + 0.5, counted == 0 ? around.y : avgY / counted, cz + 0.5);
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_LIFT,
            center, center.add(0.0, liftHeight + 5.0, 0.0), 90, 1.45f, random.nextInt());
        return new ThunderRealityZone(center, liftHeight, blocks);
    }

    private void tickThunderDelayedBursts(ServerLevel level) {
        long now = level.getGameTime();
        for (int i = thunderDelayedBursts.size() - 1; i >= 0; i--) {
            ThunderDelayedBurst burst = thunderDelayedBursts.get(i);
            if (now < burst.detonateGameTime) continue;
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_COLLAPSE,
                burst.skyOrigin, burst.center, 26, 2.05f, random.nextInt());
            resolveThunderRealityDrop(level, burst.center, burst.radius, burst.damageScale);
            thunderDelayedBursts.remove(i);
        }
    }

    private boolean performThunderRealityCrown(ServerLevel level) {
        if (dragonKind != DragonKind.THUNDER || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return false;
        Vec3 center = averagePlayerGround(level, players);
        int pillars = players.size() >= 12 ? 12 : 8;
        long now = level.getGameTime();
        for (int i = 0; i < pillars; i++) {
            double angle = Math.PI * 2.0 * i / pillars + random.nextDouble() * 0.12;
            double radius = 15.0 + (i & 1) * 5.0;
            Vec3 p = groundPoint(level, center.add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius));
            Vec3 sky = p.add(0.0, 38.0 + random.nextDouble() * 10.0, 0.0);
            int delay = 28 + i * 2;
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_PILLAR,
                p, sky, delay, 1.55f, random.nextInt());
            thunderDelayedBursts.add(new ThunderDelayedBurst(p, sky, now + delay, 6.8, 0.82f));
        }
        beginAction(PendingAction.THUNDER_REALITY_CROWN, 92, players.get(0));
        entityData.set(THUNDER_ACTION_PHASE, 1);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_REALITY_CROWN, 92, 1.65f);
        playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_ATTACK, 2.9f, 0.72f);
        attackCooldown = Math.max(attackCooldown, 160);
        return true;
    }

    private Vec3 averagePlayerGround(ServerLevel level, List<ServerPlayer> players) {
        double x = 0.0, z = 0.0;
        for (ServerPlayer p : players) { x += p.getX(); z += p.getZ(); }
        x /= players.size(); z /= players.size();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        return new Vec3(x, y + 0.08, z);
    }

    private boolean performThunderSkyRain(ServerLevel level) {
        if (dragonKind != DragonKind.THUNDER || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return false;
        beginAction(PendingAction.THUNDER_SKY_RAIN, 86, players.get(0));
        entityData.set(THUNDER_ACTION_PHASE, 1);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_SKY_RAIN, 86, 1.60f);
        attackCooldown = Math.max(attackCooldown, 150);
        return true;
    }

    private void releaseThunderSkyRainWave(ServerLevel level, int wave) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        int count = Mth.clamp(players.size() / 2 + 5, 7, 16);
        long now = level.getGameTime();
        for (int i = 0; i < count; i++) {
            ServerPlayer player = players.get((i + wave * 3) % players.size());
            Vec3 predicted = player.position().add(player.getDeltaMovement().multiply(7.0 + wave, 0.0, 7.0 + wave));
            predicted = predicted.add((random.nextDouble() - 0.5) * 8.0, 0.0, (random.nextDouble() - 0.5) * 8.0);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(predicted.x), Mth.floor(predicted.z));
            Vec3 ground = new Vec3(predicted.x, y + 0.12, predicted.z);
            int delay = 30 + random.nextInt(15);
            Vec3 sky = ground.add((random.nextDouble() - 0.5) * 10.0, 58.0 + random.nextDouble() * 24.0,
                (random.nextDouble() - 0.5) * 10.0);
            thunderMeteorStrikes.add(new ThunderMeteorStrike(ground, now + delay, 6.2));
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.METEOR_WARNING,
                sky, ground, delay, 1.78f, random.nextInt());
        }
    }

    private boolean performThunderMultishot(ServerLevel level, LivingEntity target) {
        if (dragonKind != DragonKind.THUNDER || target == null || !canStartAction()) return false;
        DragonBossState state = bossState();
        if (state != DragonBossState.GROUND && state != DragonBossState.FLYING) return false;
        beginAction(PendingAction.THUNDER_MULTISHOT, 52, target);
        entityData.set(THUNDER_ACTION_PHASE, state == DragonBossState.FLYING ? 5 : 4);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_MULTISHOT, 52, 1.45f);
        attackCooldown = Math.max(attackCooldown, 92);
        return true;
    }

    private void releaseThunderMultishotWave(ServerLevel level, int wave) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        int shots = Mth.clamp(5 + players.size() / 3, 6, 12);
        Vec3 forward = getLookAngle().normalize();
        Vec3 from = position().add(0.0, getBbHeight() * 0.77, 0.0).add(forward.scale(2.0));
        for (int i = 0; i < shots; i++) {
            ServerPlayer target = players.get((i + wave * 2 + thunderVolleyCursor) % players.size());
            Vec3 predicted = target.getEyePosition().add(target.getDeltaMovement().scale(5.0 + wave));
            double spread = 1.6 + wave * 0.45;
            predicted = predicted.add((random.nextDouble() - 0.5) * spread, (random.nextDouble() - 0.5) * 1.2,
                (random.nextDouble() - 0.5) * spread);
            int travelTicks = 10 + random.nextInt(5);
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.PROJECTILE,
                from, predicted, travelTicks, 1.30f + wave * 0.08f, random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(predicted,
                level.getGameTime() + travelTicks, 0.58f, 3.8, ThunderRenderVfxPayload.PROJECTILE_IMPACT));
        }
        thunderVolleyCursor++;
        playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_PROJECTILE,
            2.4f, 1.05f + wave * 0.06f);
    }

    private boolean performThunderRageBarrage(ServerLevel level) {
        if (dragonKind != DragonKind.THUNDER || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return false;
        beginAction(PendingAction.THUNDER_RAGE_BARRAGE, 100, players.get(0));
        thunderLockedActionPosition = position();
        entityData.set(THUNDER_ACTION_PHASE, 6);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_RAGE, 100, 2.0f);
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.RAGE_CORE,
            thunderLockedActionPosition, thunderLockedActionPosition.add(0.0, getBbHeight() * 0.55, 0.0), 100, 2.25f, random.nextInt());
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.DEATH,
            SoundSource.HOSTILE, 3.1f, 0.74f);
        attackCooldown = Math.max(attackCooldown, 220);
        return true;
    }

    private void tickThunderRageBarrage(ServerLevel level) {
        if (!thunderLockedActionPosition.equals(Vec3.ZERO)) {
            setPos(thunderLockedActionPosition.x, thunderLockedActionPosition.y, thunderLockedActionPosition.z);
            setDeltaMovement(Vec3.ZERO);
            setNoGravity(true);
        }
        if (pendingActionAge == 22) entityData.set(THUNDER_ACTION_PHASE, 7);
        if (pendingActionAge == 78) {
            entityData.set(THUNDER_ACTION_PHASE, 8);
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.DEATH,
                SoundSource.HOSTILE, 2.2f, 1.12f);
        }
        if (pendingActionAge >= 24 && pendingActionAge <= 74 && (pendingActionAge & 1) == 0) {
            releaseThunderRageBurst(level, pendingActionAge / 2);
        }
        if (pendingActionAge >= 24 && pendingActionAge <= 78 && pendingActionAge % 10 == 0) {
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.RAGE_CORE,
                position(), position().add(0.0, getBbHeight() * 0.55, 0.0), 16, 1.86f, random.nextInt());
        }
        if (pendingActionAge == 24 || pendingActionAge == 44 || pendingActionAge == 64) {
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.DEATH,
                SoundSource.HOSTILE, 2.25f, 0.70f + pendingActionAge * 0.0018f);
        }
    }

    private void releaseThunderRageBurst(ServerLevel level, int burstIndex) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        Vec3 center = position().add(0.0, getBbHeight() * 0.58, 0.0);
        int count = players.size() >= 12 ? 8 : 6;
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2.0 * i / count + burstIndex * 0.42;
            double pitchWave = Math.sin(burstIndex * 0.65 + i * 1.7) * 0.28;
            Vec3 dir = new Vec3(Math.cos(angle), pitchWave, Math.sin(angle)).normalize();
            Vec3 end;
            if (!players.isEmpty() && i % 3 == 0) {
                ServerPlayer target = players.get((burstIndex + i) % players.size());
                end = target.getEyePosition().add(target.getDeltaMovement().scale(4.0));
            } else {
                double range = 38.0 + random.nextDouble() * 22.0;
                end = center.add(dir.scale(range)).add(0.0, -8.0 - random.nextDouble() * 10.0, 0.0);
            }
            int travelTicks = 9 + random.nextInt(6);
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.RAGE_PROJECTILE,
                center, end, travelTicks, 1.65f, random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(end,
                level.getGameTime() + travelTicks, 0.42f, 4.4, ThunderRenderVfxPayload.REALITY_COLLAPSE));
        }
        if ((burstIndex & 3) == 0) {
            playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_PROJECTILE,
                2.0f, 0.82f + random.nextFloat() * 0.25f);
        }
    }


    // =================================================================================================
    // R83 THUNDER REALITY CATACLYSM — 10 GROUND + 20 AIR TECHNIQUES
    // Original attack language inspired by high-energy anime/RPG raid spectacle, but with unique
    // BossMystrix mechanics: reality theft, purple/blue dimensional lightning and arena manipulation.
    // =================================================================================================

    private boolean performThunderGroundTechnique(ServerLevel level, int technique) {
        if (dragonKind != DragonKind.THUNDER || bossState() != DragonBossState.GROUND || !canStartAction()) return false;
        if (technique < 1 || technique > 10) return false;
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return false;
        thunderScriptedTechnique = technique;
        int duration = switch (technique) {
            case 1 -> 74;   // Rift Sprint
            case 2 -> 118;  // Reality Heave
            case 3 -> 96;   // Violet Cage
            case 4 -> 76;   // Chain Arc
            case 5 -> 92;   // Gravity Reversal
            case 6 -> 84;   // Shatter Rings
            case 7 -> 82;   // Maw Sweep
            case 8 -> 92;   // Thunder Mines
            case 9 -> 88;   // Rift Spears
            default -> 112; // Cataclysm Run
        };
        beginAction(PendingAction.THUNDER_SCRIPTED, duration, players.get(0));
        entityData.set(THUNDER_ACTION_PHASE, technique == 7 ? 4 : 0);
        Vec3 center = averagePlayerGround(level, players);
        Vec3 flat = center.subtract(position()).multiply(1.0, 0.0, 1.0);
        thunderDashDirection = flat.lengthSqr() > 0.001 ? flat.normalize() : getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
        DragonVfxDispatcher.thunder(this, technique == 5 ? ThunderRenderVfxPayload.GRAVITY_FIELD : ThunderRenderVfxPayload.GROUND_GLYPH,
            center, center, Math.min(duration, 80), 1.55f + technique * 0.035f, random.nextInt());
        playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_ATTACK,
            technique == 10 ? 3.2f : 2.45f, technique == 10 ? 0.58f : 0.78f + technique * 0.018f);
        attackCooldown = Math.max(attackCooldown, technique == 10 ? 150 : 92 + technique * 3);
        return true;
    }

    private boolean performThunderAirTechnique(ServerLevel level, int technique, LivingEntity target) {
        if (dragonKind != DragonKind.THUNDER || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        if (technique < 11 || technique > 30) return false;
        // Preserve the polished signature attacks as six entries of the twenty-technique air kit.
        return switch (technique) {
            case 11 -> performThunderMultishot(level, target != null ? target : chooseTarget(level));
            case 12 -> performThunderRageBarrage(level);
            case 13 -> performBreath(level, target != null ? target : chooseTarget(level));
            case 14 -> performThunderSkyRain(level);
            case 15 -> performThunderRealityCrown(level);
            case 16 -> performThunderRealityLift(level);
            default -> beginThunderScriptedAirTechnique(level, technique, target);
        };
    }

    private boolean beginThunderScriptedAirTechnique(ServerLevel level, int technique, LivingEntity target) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return false;
        thunderScriptedTechnique = technique;
        int duration = switch (technique) {
            case 17 -> 116; case 18 -> 96; case 19 -> 92; case 20 -> 108;
            case 21 -> 104; case 22 -> 94; case 23 -> 110; case 24 -> 100;
            case 25 -> 86; case 26 -> 104; case 27 -> 112; case 28 -> 92;
            case 29 -> 118; default -> 156;
        };
        beginAction(PendingAction.THUNDER_SCRIPTED, duration, target != null ? target : players.get(0));
        entityData.set(THUNDER_ACTION_PHASE, 1); // fly_attack_start composite: wings keep Blockbench flight.
        Vec3 center = averagePlayerGround(level, players);
        int introFx = switch (technique) {
            case 17 -> ThunderRenderVfxPayload.ENERGY_TORNADO;
            case 18 -> ThunderRenderVfxPayload.ARC_LANCE;
            case 19 -> ThunderRenderVfxPayload.THUNDER_WEB;
            case 20 -> ThunderRenderVfxPayload.GRAVITY_FIELD;
            case 21 -> ThunderRenderVfxPayload.VOID_WALL;
            case 22 -> ThunderRenderVfxPayload.PRISM_CROSS;
            case 23 -> ThunderRenderVfxPayload.ORBITAL_HALO;
            case 24 -> ThunderRenderVfxPayload.ORBITAL_HALO;
            case 25 -> ThunderRenderVfxPayload.DIMENSION_SHARD;
            case 26 -> ThunderRenderVfxPayload.PRISM_CROSS;
            case 27 -> ThunderRenderVfxPayload.SKY_PRISON;
            case 28 -> ThunderRenderVfxPayload.NOVA_SPHERE;
            case 29 -> ThunderRenderVfxPayload.REALITY_WAVE;
            default -> ThunderRenderVfxPayload.CATACLYSM_CORE;
        };
        DragonVfxDispatcher.thunder(this, introFx, position().add(0, getBbHeight() * 0.55, 0), center,
            Math.min(duration, 100), technique == 30 ? 2.65f : 1.75f, random.nextInt());
        playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_ATTACK,
            technique == 30 ? 3.6f : 2.8f, technique == 30 ? 0.52f : 0.70f);
        attackCooldown = Math.max(attackCooldown, technique == 30 ? 220 : 118 + (technique - 17) * 3);
        return true;
    }

    private void tickThunderScriptedTechnique(ServerLevel level) {
        int id = thunderScriptedTechnique;
        if (id <= 0) return;
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        Vec3 center = averagePlayerGround(level, players);

        // Air techniques use the mouth casting composite only during the middle of the cast.
        if (id >= 17) {
            if (pendingActionAge == 12) entityData.set(THUNDER_ACTION_PHASE, 2);
            if (actionAnimationTicks == 18) entityData.set(THUNDER_ACTION_PHASE, 3);
        }

        switch (id) {
            // ----- TEN TERRESTRIAL TECHNIQUES -----
            case 1 -> { // RIFT SPRINT — sprint through the group's middle, opening delayed rifts behind it.
                if (pendingActionAge >= 8 && pendingActionAge <= 54) {
                    setDeltaMovement(thunderDashDirection.x * 1.18, getDeltaMovement().y, thunderDashDirection.z * 1.18);
                    face(position().add(thunderDashDirection));
                    if (pendingActionAge % 7 == 0) queueThunderRiftAt(level, position().subtract(thunderDashDirection.scale(2.5)), 14, 4.8, 0.52f);
                }
            }
            case 2 -> { // REALITY HEAVE — actual 5x5 floors + standing players rise and return.
                if (pendingActionAge == 10) createThunderRealityZonesForPlayers(level, players, 3, 7);
                if (pendingActionAge == 24 || pendingActionAge == 48) queueThunderSkyLances(level, players, 2, 22, 0.48f);
            }
            case 3 -> { // VIOLET CAGE
                if (pendingActionAge == 10) emitThunderCage(level, center, 12.0, 10, 70);
                if (pendingActionAge == 42) queueThunderGlyphBurst(level, center, 8, 11.0, 18, 0.56f);
            }
            case 4 -> { // CHAIN ARC
                if (pendingActionAge == 12 || pendingActionAge == 28 || pendingActionAge == 44) emitThunderWebChain(level, players, true);
            }
            case 5 -> { // GRAVITY REVERSAL — players visibly float, then are slammed.
                if (pendingActionAge == 8) DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.GRAVITY_FIELD, center, center, 70, 2.05f, random.nextInt());
                if (pendingActionAge >= 14 && pendingActionAge <= 48) {
                    for (ServerPlayer pl : players) {
                        if (pl.position().distanceToSqr(center) <= 15.0 * 15.0) {
                            Vec3 m = pl.getDeltaMovement();
                            pl.setDeltaMovement(m.x * 0.92, Math.max(m.y, 0.18), m.z * 0.92);
                            pl.fallDistance = 0.0f;
                        }
                    }
                }
                if (pendingActionAge == 54) {
                    for (ServerPlayer pl : players) if (pl.position().distanceToSqr(center) <= 16.0 * 16.0)
                        pl.setDeltaMovement(pl.getDeltaMovement().x, -1.35, pl.getDeltaMovement().z);
                    queueThunderGlyphBurst(level, center, 6, 12.0, 18, 0.66f);
                }
            }
            case 6 -> { // SHATTER RINGS
                if (pendingActionAge == 12 || pendingActionAge == 28 || pendingActionAge == 44)
                    queueThunderGlyphBurst(level, center, 10, 7.0 + pendingActionAge * 0.12, 16, 0.52f);
            }
            case 7 -> { // MAW SWEEP — ground mouth cast, multiple purple/blue rays.
                if (pendingActionAge == 10 || pendingActionAge == 22 || pendingActionAge == 34 || pendingActionAge == 46)
                    emitThunderMawSweep(level, players, pendingActionAge);
            }
            case 8 -> { // THUNDER MINES
                if (pendingActionAge == 8 || pendingActionAge == 24 || pendingActionAge == 40)
                    queueThunderMineField(level, players, 6, 26, 0.48f);
            }
            case 9 -> { // RIFT SPEARS
                if (pendingActionAge == 12 || pendingActionAge == 30 || pendingActionAge == 48)
                    queueThunderSkyLances(level, players, Math.min(6, players.size() + 2), 24, 0.62f);
            }
            case 10 -> { // CATACLYSM RUN — sprint + meteor rain + rifts + chain lightning simultaneously.
                if (pendingActionAge >= 8 && pendingActionAge <= 76) {
                    setDeltaMovement(thunderDashDirection.x * 1.36, getDeltaMovement().y, thunderDashDirection.z * 1.36);
                    face(position().add(thunderDashDirection));
                    if (pendingActionAge % 6 == 0) queueThunderRiftAt(level, position(), 12, 5.6, 0.58f);
                    if (pendingActionAge % 18 == 0) queueThunderSkyLances(level, players, 4, 22, 0.54f);
                    if (pendingActionAge % 24 == 0) emitThunderWebChain(level, players, false);
                }
                if (pendingActionAge == 22 || pendingActionAge == 48) queueThunderRunMeteors(level);
            }

            // ----- FOURTEEN NEW AERIAL TECHNIQUES (17..30); 11..16 are R82 signature attacks. -----
            case 17 -> { // ORBITAL SPIRAL
                if (pendingActionAge % 12 == 8 && pendingActionAge <= 82) {
                    DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.ENERGY_TORNADO, center, center, 44, 1.9f, random.nextInt());
                    queueThunderSpiralShards(level, center, 10, pendingActionAge * 0.10);
                }
            }
            case 18 -> { // CELESTIAL LANCES
                if (pendingActionAge == 14 || pendingActionAge == 34 || pendingActionAge == 54)
                    queueThunderSkyLances(level, players, Math.min(10, 4 + players.size()), 28, 0.68f);
            }
            case 19 -> { // THUNDER WEB
                if (pendingActionAge == 14 || pendingActionAge == 32 || pendingActionAge == 50 || pendingActionAge == 68)
                    emitThunderWebChain(level, players, pendingActionAge >= 32);
            }
            case 20 -> { // GRAVITY INVERSION
                if (pendingActionAge == 12) DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.GRAVITY_FIELD, center, center, 78, 2.2f, random.nextInt());
                if (pendingActionAge >= 18 && pendingActionAge <= 58 && pendingActionAge % 2 == 0) {
                    for (ServerPlayer pl : players) if (pl.position().distanceToSqr(center) < 20.0 * 20.0) {
                        Vec3 m=pl.getDeltaMovement(); pl.setDeltaMovement(m.x*0.94, Math.max(m.y,0.15), m.z*0.94); pl.fallDistance=0;
                    }
                }
                if (pendingActionAge == 66) { for (ServerPlayer pl:players) pl.setDeltaMovement(pl.getDeltaMovement().x,-1.55,pl.getDeltaMovement().z); queueThunderGlyphBurst(level,center,10,18,18,0.72f); }
            }
            case 21 -> { // VOID CORRIDOR
                if (pendingActionAge == 14 || pendingActionAge == 42 || pendingActionAge == 70) emitThunderVoidCorridor(level, center, pendingActionAge * 0.04);
            }
            case 22 -> { // PRISM CROSS
                if (pendingActionAge == 14 || pendingActionAge == 32 || pendingActionAge == 50 || pendingActionAge == 68)
                    emitThunderPrismCross(level, center, pendingActionAge * 0.08);
            }
            case 23 -> { // STARFALL CARPET
                if (pendingActionAge == 12 || pendingActionAge == 30 || pendingActionAge == 48 || pendingActionAge == 66)
                    queueThunderStarfallCarpet(level, center, 12, 30, pendingActionAge * 0.07);
            }
            case 24 -> { // HALO COLLAPSE
                if (pendingActionAge == 12) DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.ORBITAL_HALO, center.add(0,22,0), center, 62, 2.1f, random.nextInt());
                if (pendingActionAge == 54) { DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.NOVA_SPHERE, center, center, 30, 2.15f, random.nextInt()); damageThunderRadius(level,center,15.0,0.76f,0.72); }
            }
            case 25 -> { // DIMENSION SHARDS
                if (pendingActionAge == 12 || pendingActionAge == 24 || pendingActionAge == 36 || pendingActionAge == 48 || pendingActionAge == 60)
                    queueThunderDimensionShards(level, players, 10, pendingActionAge);
            }
            case 26 -> { // TWIN SWEEP
                if (pendingActionAge == 16 || pendingActionAge == 36 || pendingActionAge == 56) emitThunderTwinSweep(level, center, pendingActionAge * 0.06);
            }
            case 27 -> { // SKY PRISON
                if (pendingActionAge == 12) DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.SKY_PRISON, center, center, 82, 2.15f, random.nextInt());
                if (pendingActionAge == 26 || pendingActionAge == 48 || pendingActionAge == 70) queueThunderSkyLances(level, players, 6, 24, 0.58f);
                if (pendingActionAge == 76) queueThunderGlyphBurst(level, center, 12, 13.0, 16, 0.64f);
            }
            case 28 -> { // THUNDER NOVA
                if (pendingActionAge == 20) DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.NOVA_SPHERE, position().add(0,getBbHeight()*0.55,0), center, 42, 2.4f, random.nextInt());
                if (pendingActionAge == 46) { damageThunderRadius(level, center, 17.0, 0.82f, 0.82); queueThunderGlyphBurst(level, center, 12, 16, 18, 0.48f); }
            }
            case 29 -> { // REALITY WAVE — several expanding wave fronts plus lifted floor zones.
                if (pendingActionAge == 10) createThunderRealityZonesForPlayers(level, players, 2, 6);
                if (pendingActionAge == 24 || pendingActionAge == 50 || pendingActionAge == 76) {
                    DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_WAVE, center, center, 40, 2.25f, random.nextInt());
                    queueThunderGlyphBurst(level, center, 10, 18.0, 22, 0.58f);
                }
            }
            case 30 -> { // FINAL CALAMITY — staged composite, still telegraphed and avoidable.
                if (pendingActionAge == 8) DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.CATACLYSM_CORE, position(), center, 120, 2.85f, random.nextInt());
                if (pendingActionAge == 18) createThunderRealityZonesForPlayers(level, players, Math.min(4, players.size()), 7);
                if (pendingActionAge == 32 || pendingActionAge == 58 || pendingActionAge == 84) queueThunderSkyLances(level, players, 10, 28, 0.62f);
                if (pendingActionAge == 42 || pendingActionAge == 70 || pendingActionAge == 98) queueThunderDimensionShards(level, players, 14, pendingActionAge);
                if (pendingActionAge == 52 || pendingActionAge == 88) emitThunderWebChain(level, players, true);
                if (pendingActionAge == 112) { DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.NOVA_SPHERE, center, center, 40, 2.7f, random.nextInt()); damageThunderRadius(level, center, 18.0, 0.88f, 0.85); }
            }
            default -> { }
        }
    }

    /** Independent secondary layers create true simultaneous attacks without starting another animation. */
    private void tickThunderConcurrentAttackDirector(ServerLevel level) {
        if (dragonKind != DragonKind.THUNDER || !isAutoAiEnabled() || !hasActiveAction()) return;
        if (pendingAction == PendingAction.THUNDER_RAGE_BARRAGE) return; // its 5-second lock is intentionally pure.
        if (thunderConcurrentCooldown > 0) { thunderConcurrentCooldown--; return; }
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        int adaptiveMax = players.size() >= 10 ? 3 : players.size() >= 4 ? 2 : 1;
        int max = Math.min(configuredMaxConcurrentAttacks, adaptiveMax);
        if (thunderConcurrentEventsThisAction >= max) return;
        Vec3 center = averagePlayerGround(level, players);
        switch (random.nextInt(5)) {
            case 0 -> queueThunderSkyLances(level, players, Math.min(4, players.size()+1), 24, 0.42f);
            case 1 -> queueThunderMineField(level, players, 4, 24, 0.38f);
            case 2 -> emitThunderWebChain(level, players, false);
            case 3 -> queueThunderDimensionShards(level, players, 6, pendingActionAge);
            default -> { DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_WAVE, center, center, 30, 1.45f, random.nextInt()); queueThunderGlyphBurst(level, center, 6, 12.0, 18, 0.36f); }
        }
        thunderConcurrentEventsThisAction++;
        thunderConcurrentCooldown = 26 + random.nextInt(15);
    }

    private void createThunderRealityZonesForPlayers(ServerLevel level, List<ServerPlayer> players, int maxZones, int height) {
        int created=0;
        for (int i=0;i<players.size() && created<maxZones;i++) {
            ServerPlayer target=players.get((i*3+thunderVolleyCursor)%players.size());
            ThunderRealityZone zone=createThunderRealityZone(level,target.position(),height);
            if(zone!=null){ thunderRealityZones.add(zone); created++; }
        }
        thunderVolleyCursor++;
    }

    private void queueThunderSkyLances(ServerLevel level, List<ServerPlayer> players, int count, int delay, float damageScale) {
        long now=level.getGameTime();
        for(int i=0;i<count;i++){
            ServerPlayer target=players.get((i+thunderVolleyCursor)%players.size());
            Vec3 predicted=target.position().add(target.getDeltaMovement().multiply(6.0,0.0,6.0));
            Vec3 ground=groundPoint(level,predicted);
            Vec3 sky=ground.add((random.nextDouble()-0.5)*5.0,56.0+random.nextDouble()*28.0,(random.nextDouble()-0.5)*5.0);
            int d=delay+i*2;
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.ARC_LANCE,sky,ground,d,1.65f,random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(ground,now+d,damageScale,4.6,ThunderRenderVfxPayload.REALITY_COLLAPSE));
        }
        thunderVolleyCursor++;
    }

    private void queueThunderGlyphBurst(ServerLevel level, Vec3 center, int count, double spread, int delay, float damageScale) {
        long now=level.getGameTime();
        for(int i=0;i<count;i++){
            double a=Math.PI*2.0*i/Math.max(1,count)+random.nextDouble()*0.18;
            double r=spread*(0.30+0.70*random.nextDouble());
            Vec3 p=groundPoint(level,center.add(Math.cos(a)*r,0,Math.sin(a)*r));
            int d=delay+(i%4)*3;
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.GROUND_GLYPH,p,p,d,1.35f,random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(p,now+d,damageScale,4.2,ThunderRenderVfxPayload.PROJECTILE_IMPACT));
        }
    }

    private void queueThunderRiftAt(ServerLevel level, Vec3 center, int delay, double radius, float damageScale) {
        Vec3 dir=thunderDashDirection.lengthSqr()>0.001?thunderDashDirection:new Vec3(1,0,0);
        Vec3 side=new Vec3(-dir.z,0,dir.x);
        Vec3 a=groundPoint(level,center.add(side.scale(-radius)));
        Vec3 b=groundPoint(level,center.add(side.scale(radius)));
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.REALITY_RIFT,a,b,delay,1.7f,random.nextInt());
        thunderProjectileStrikes.add(new ThunderProjectileStrike(center,level.getGameTime()+delay,damageScale,radius*0.58,ThunderRenderVfxPayload.REALITY_COLLAPSE));
    }

    private void emitThunderCage(ServerLevel level, Vec3 center, double radius, int pillars, int duration) {
        for(int i=0;i<pillars;i++){
            double a=Math.PI*2.0*i/pillars;
            Vec3 p=groundPoint(level,center.add(Math.cos(a)*radius,0,Math.sin(a)*radius));
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.REALITY_PILLAR,p,p.add(0,24,0),duration,1.75f,random.nextInt());
        }
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.SKY_PRISON,center,center,duration,1.85f,random.nextInt());
    }

    private void emitThunderWebChain(ServerLevel level, List<ServerPlayer> players, boolean damage) {
        if(players.size()<2){ queueThunderSkyLances(level,players,1,18,damage?0.48f:0.28f); return; }
        List<ServerPlayer> sorted=new ArrayList<>(players);
        sorted.sort(Comparator.comparingDouble(this::distanceToSqr));
        int links=Math.min(sorted.size(),8);
        for(int i=0;i<links;i++){
            ServerPlayer a=sorted.get(i), b=sorted.get((i+1)%links);
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.THUNDER_WEB,a.getEyePosition(),b.getEyePosition(),12,1.45f,random.nextInt());
            if(damage && (i&1)==0){ a.hurt(level.damageSources().mobAttack(this),(float)(liveAttackDamage()*0.28)); b.hurt(level.damageSources().mobAttack(this),(float)(liveAttackDamage()*0.28)); }
        }
    }

    private void emitThunderMawSweep(ServerLevel level, List<ServerPlayer> players, int phase) {
        Vec3 start=position().add(0,getBbHeight()*0.72,0).add(getLookAngle().normalize().scale(2.5));
        int beams=Math.min(8,Math.max(4,players.size()));
        for(int i=0;i<beams;i++){
            ServerPlayer pl=players.get((i+phase)%players.size());
            Vec3 end=pl.getEyePosition().add(pl.getDeltaMovement().scale(2.5));
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.BEAM,start,end,8,1.75f,random.nextInt());
            if((phase+i)%2==0) pl.hurt(level.damageSources().mobAttack(this),(float)(liveAttackDamage()*0.24));
        }
    }

    private void queueThunderMineField(ServerLevel level, List<ServerPlayer> players, int perWave, int delay, float damageScale) {
        long now=level.getGameTime();
        for(int i=0;i<perWave;i++){
            ServerPlayer pl=players.get((i+thunderVolleyCursor)%players.size());
            Vec3 p=groundPoint(level,pl.position().add((random.nextDouble()-0.5)*12,0,(random.nextDouble()-0.5)*12));
            int d=delay+i*3;
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.GROUND_GLYPH,p,p,d,1.55f,random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(p,now+d,damageScale,4.8,ThunderRenderVfxPayload.REALITY_COLLAPSE));
        }
        thunderVolleyCursor++;
    }

    private void queueThunderSpiralShards(ServerLevel level, Vec3 center, int count, double phase) {
        Vec3 from=position().add(0,getBbHeight()*0.55,0);
        for(int i=0;i<count;i++){
            double a=Math.PI*2*i/count+phase;
            Vec3 end=groundPoint(level,center.add(Math.cos(a)*(8+i*0.8),0,Math.sin(a)*(8+i*0.8)));
            int travel=12+(i%4)*2;
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.DIMENSION_SHARD,from,end,travel,1.55f,random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(end,level.getGameTime()+travel,0.42f,3.8,ThunderRenderVfxPayload.PROJECTILE_IMPACT));
        }
    }

    private void emitThunderVoidCorridor(ServerLevel level, Vec3 center, double angle) {
        Vec3 dir=new Vec3(Math.cos(angle),0,Math.sin(angle));
        Vec3 side=new Vec3(-dir.z,0,dir.x);
        Vec3 a=groundPoint(level,center.add(side.scale(-20)));
        Vec3 b=groundPoint(level,center.add(side.scale(20)));
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.VOID_WALL,a,b,34,2.0f,random.nextInt());
        for(int i=-4;i<=4;i++){
            Vec3 p=groundPoint(level,center.add(side.scale(i*4.5)));
            thunderProjectileStrikes.add(new ThunderProjectileStrike(p,level.getGameTime()+30,0.54f,3.8,ThunderRenderVfxPayload.REALITY_COLLAPSE));
        }
    }

    private void emitThunderPrismCross(ServerLevel level, Vec3 center, double angle) {
        Vec3 dir=new Vec3(Math.cos(angle),0,Math.sin(angle));
        Vec3 side=new Vec3(-dir.z,0,dir.x);
        Vec3 a=center.add(dir.scale(-24)).add(0,2,0), b=center.add(dir.scale(24)).add(0,2,0);
        Vec3 c=center.add(side.scale(-24)).add(0,2,0), d=center.add(side.scale(24)).add(0,2,0);
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.PRISM_CROSS,a,b,24,1.95f,random.nextInt());
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.PRISM_CROSS,c,d,24,1.95f,random.nextInt());
        queueThunderGlyphBurst(level,center,8,16.0,22,0.52f);
    }

    private void queueThunderStarfallCarpet(ServerLevel level, Vec3 center, int count, int delay, double angle) {
        Vec3 dir=new Vec3(Math.cos(angle),0,Math.sin(angle));
        Vec3 side=new Vec3(-dir.z,0,dir.x);
        long now=level.getGameTime();
        for(int i=0;i<count;i++){
            double along=(i-count/2.0)*3.2;
            double across=((i%3)-1)*5.0;
            Vec3 ground=groundPoint(level,center.add(dir.scale(along)).add(side.scale(across)));
            Vec3 sky=ground.add((random.nextDouble()-0.5)*5,62+random.nextDouble()*24,(random.nextDouble()-0.5)*5);
            int d=delay+(i%4)*2;
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.METEOR_WARNING,sky,ground,d,1.55f,random.nextInt());
            thunderMeteorStrikes.add(new ThunderMeteorStrike(ground,now+d,5.4));
        }
    }

    private void queueThunderDimensionShards(ServerLevel level, List<ServerPlayer> players, int count, int phase) {
        Vec3 from=position().add(0,getBbHeight()*0.60,0);
        for(int i=0;i<count;i++){
            ServerPlayer pl=players.get((i+phase/6)%players.size());
            Vec3 predicted=pl.getEyePosition().add(pl.getDeltaMovement().scale(4.0));
            predicted=predicted.add((random.nextDouble()-0.5)*5,(random.nextDouble()-0.5)*3,(random.nextDouble()-0.5)*5);
            int travel=9+random.nextInt(7);
            DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.DIMENSION_SHARD,from,predicted,travel,1.65f,random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(predicted,level.getGameTime()+travel,0.40f,3.6,ThunderRenderVfxPayload.PROJECTILE_IMPACT));
        }
    }

    private void emitThunderTwinSweep(ServerLevel level, Vec3 center, double angle) {
        double radius=28.0;
        Vec3 dir=new Vec3(Math.cos(angle),0,Math.sin(angle));
        Vec3 side=new Vec3(-dir.z,0,dir.x);
        Vec3 high=position().add(0,getBbHeight()*0.55,0);
        Vec3 e1=center.add(dir.scale(radius)).add(0,1.2,0);
        Vec3 e2=center.add(dir.scale(-radius)).add(0,1.2,0);
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.BEAM,high,e1,14,2.05f,random.nextInt());
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.BEAM,high,e2,14,2.05f,random.nextInt());
        Vec3 w1=center.add(side.scale(radius)).add(0,1.2,0), w2=center.add(side.scale(-radius)).add(0,1.2,0);
        DragonVfxDispatcher.thunder(this,ThunderRenderVfxPayload.PRISM_CROSS,w1,w2,14,1.75f,random.nextInt());
        queueThunderGlyphBurst(level,center,8,18.0,14,0.48f);
    }

    private void damageThunderRadius(ServerLevel level, Vec3 center, double radius, float damageScale, double pushScale) {
        AABB area=new AABB(center.x-radius,center.y-4,center.z-radius,center.x+radius,center.y+12,center.z+radius);
        for(Player pl:level.getEntitiesOfClass(Player.class,area,p->p.isAlive()&&!p.isSpectator()&&!p.getAbilities().instabuild)){
            Vec3 flat=pl.position().subtract(center).multiply(1,0,1);
            if(flat.lengthSqr()>radius*radius) continue;
            pl.hurt(level.damageSources().mobAttack(this),(float)(liveAttackDamage()*damageScale));
            if(flat.lengthSqr()>0.001){ Vec3 n=flat.normalize().scale(pushScale); pl.push(n.x,0.20,n.z); }
        }
    }

    private boolean setThunderGroundMode(int mode) {
        if (dragonKind != DragonKind.THUNDER || bossState() != DragonBossState.GROUND || mode < 1 || mode > 2) return false;
        entityData.set(AUTO_AI, false);
        entityData.set(THUNDER_GROUND_MODE, mode);
        clearAction();
        if (mode == 1) {
            setTarget(null);
            getNavigation().stop();
            setDeltaMovement(Vec3.ZERO);
            entityData.set(GROUND_SPRINTING, false);
        } else if (level() instanceof ServerLevel serverLevel) {
            LivingEntity target = chooseTarget(serverLevel);
            if (target != null) setTarget(target);
        }
        return true;
    }

    private boolean beginThunderFlyUp() {
        if (dragonKind != DragonKind.THUNDER || !isAlive()) return false;
        if (bossState() == DragonBossState.GROUND) return beginTakeoff();
        if (bossState() != DragonBossState.FLYING) return false;
        takeoffOriginY = getY();
        transitionTo(DragonBossState.TAKEOFF);
        setNoGravity(true);
        return true;
    }

    private boolean beginThunderFlyDown() {
        if (dragonKind != DragonKind.THUNDER || !isAlive()) return false;
        return beginLanding();
    }

    /** Multi-target sustained lightning while attack_hold keeps the jaw open. */
    private void renderThunderMultiBeam(ServerLevel level, boolean damageFrame) {
        if (dragonKind != DragonKind.THUNDER) return;
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        players.sort(Comparator.comparingDouble(this::distanceToSqr));
        int maxTargets = Math.min(players.size(), players.size() >= 16 ? 8 : players.size() >= 6 ? 6 : 4);
        Vec3 forward = getLookAngle().normalize();
        Vec3 start = position().add(0.0, getBbHeight() * 0.73, 0.0).add(forward.scale(2.6));
        for (int i = 0; i < maxTargets; i++) {
            ServerPlayer player = players.get(i);
            Vec3 end = player.getEyePosition().add(player.getDeltaMovement().scale(2.0));
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.BEAM, start, end, 5, 1.55f, random.nextInt());
            if (damageFrame) {
                player.hurt(level.damageSources().mobAttack(this), (float)(liveAttackDamage() * 0.36));
            }
        }
        if (damageFrame) {
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_BEAM, 9, 1.28f);
            playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_ATTACK,
                2.15f, 0.92f + random.nextFloat() * 0.08f);
        }
    }

    private void thunderLandingImpact(ServerLevel level) {
        Vec3 c = new Vec3(getX(), getY() + 0.08, getZ());
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.LANDING_IMPACT, c, c, 28, 2.20f, random.nextInt());
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_LANDING, 18, 1.75f);
        playThunderAttackSfx(level, c.x, c.y, c.z, DragonBossSounds.THUNDER_ATTACK, 3.0f, 0.70f);
        double radius = 12.0;
        AABB area = new AABB(c.x - radius, c.y - 2.0, c.z - radius, c.x + radius, c.y + 6.0, c.z + radius);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 flat = player.position().subtract(c).multiply(1.0, 0.0, 1.0);
            double d = flat.length();
            if (d > radius) continue;
            double falloff = Math.max(0.28, 1.0 - d / radius);
            player.hurt(level.damageSources().mobAttack(this), (float)(liveAttackDamage() * (0.85 + 0.45 * falloff)));
            if (d > 0.01) {
                Vec3 push = flat.scale(1.0 / d).scale(0.92 * falloff);
                player.push(push.x, 0.18, push.z);
            }
        }
    }

    private void tickTakeoff(LivingEntity target) {
        entityData.set(GROUND_SPRINTING, false);
        getNavigation().stop();
        setNoGravity(true);
        if (target != null) face(target.position());
        Vec3 current = getDeltaMovement();
        double minimumLift = dragonKind == DragonKind.CRYSTAL ? 0.56 : 0.48;
        double liftBlend = dragonKind == DragonKind.CRYSTAL ? 0.29 : 0.25;
        setDeltaMovement(current.x * 0.75, Math.max(minimumLift, current.y * 0.6 + liftBlend), current.z * 0.75);
        double takeoffHeight = Math.max(12.0, configuredFlightHeight - 6.0);
        int takeoffLimit = dragonKind == DragonKind.CRYSTAL ? 62 : 52;
        if (getY() >= takeoffOriginY + takeoffHeight || stateTicks >= takeoffLimit) transitionTo(DragonBossState.FLYING);
    }

    private void tickFlying(ServerLevel level, LivingEntity target) {
        entityData.set(GROUND_SPRINTING, false);
        getNavigation().stop();
        setNoGravity(true);
        if (dragonKind == DragonKind.THUNDER && pendingAction == PendingAction.THUNDER_RAGE_BARRAGE) {
            if (!thunderLockedActionPosition.equals(Vec3.ZERO)) {
                setPos(thunderLockedActionPosition.x, thunderLockedActionPosition.y, thunderLockedActionPosition.z);
                setDeltaMovement(Vec3.ZERO);
            }
            return;
        }
        if (target == null) {
            setDeltaMovement(getDeltaMovement().scale(0.88).add(0.0, 0.015, 0.0));
            if (stateTicks > 80) beginLanding();
            return;
        }

        double angle = tickCount * (dragonKind == DragonKind.THUNDER ? 0.055 : 0.032);
        double radius = configuredOrbitRadius;
        // R65: Crystal owns the sky. Normal combat orbit stays roughly 22-28 blocks above the
        // target/floor instead of hovering just over player heads. Only DIVE intentionally leaves this band.
        double height = configuredFlightHeight;
        double bob = dragonKind == DragonKind.THUNDER ? 4.5 : 4.5;
        Vec3 desired = target.position().add(Math.cos(angle) * radius, height + Math.sin(angle * 0.55) * bob, Math.sin(angle) * radius);
        steerToward(desired, configuredFlightSpeed);

        if (dragonKind == DragonKind.CRYSTAL) {
            tickCrystalConcurrentAttackDirector(level, target);
        }

        if (isAutoAiEnabled() && attackCooldown == 0) {
            if (dragonKind == DragonKind.CRYSTAL) {
                // R60 raid director: air combat controls both the dragon and the floor below it.
                // One selection every 16 ticks at most; each technique immediately owns a long cooldown,
                // so the large 20-attack kit remains readable rather than turning into random-per-tick spam.
                if (stateTicks > 52 && stateTicks % 16 == 0) {
                    int raidPlayers = countCombatPlayers(level);
                    int choices = raidPlayers >= 32 ? 16 : 14;
                    int roll = random.nextInt(choices);
                    switch (roll) {
                        case 0 -> performCrystalBarrage(level);
                        case 1 -> performCrystalMeteorStorm(level);
                        case 2 -> performCrystalCrossfire(level);
                        case 3 -> performCrystalCarpetBomb(level);
                        case 4 -> performCrystalSpiralStorm(level);
                        case 5 -> performCrystalHunterBurst(level);
                        case 6 -> performCrystalSkyfallBarrage(level);
                        case 7 -> performCrystalSafeZoneCollapse(level);
                        case 8 -> performCrystalSectorCollapse(level);
                        case 9 -> performCrystalClosingRing(level);
                        case 10 -> performCrystalFaultLines(level);
                        case 11 -> performCrystalRotatingCross(level);
                        case 12 -> performCrystalMovingWall(level);
                        case 13 -> performCrystalGridExecution(level);
                        case 14 -> performCrystalMines(level);
                        case 15 -> {
                            // Cataclysm is deliberately reserved for large raids and later flight time.
                            if (stateTicks > 150) performCrystalCataclysm(level); else performCrystalSkyfallBarrage(level);
                        }
                        default -> performProjectile(level, target);
                    }
                }
            } else {
                // R83: exactly twenty aerial techniques. The first six preserve the polished R82
                // signature mechanics, fourteen new reality/lightning attacks extend the raid kit.
                performThunderAirTechnique(level, 11 + random.nextInt(20), target);
            }
        }
        if (dragonKind == DragonKind.THUNDER) tickThunderConcurrentAttackDirector(level);
        if (isAutoAiEnabled() && attackCooldown == 0 && stateTicks > 95 && random.nextInt(140) == 0) beginDive(target);
        else if (isAutoAiEnabled() && attackCooldown == 0 && stateTicks > (dragonKind == DragonKind.THUNDER ? 300 : 360)) beginLanding();
    }

    /**
     * R77 simultaneous attack director.
     *
     * Primary action/animation stays authoritative, but the boss can layer independent:
     * - targeted orb volley,
     * - predicted detonation burst,
     * - crossfire floor pressure,
     * - skyfall orbs.
     *
     * Small fights get one concurrent event per primary action. Raids (8+ players) can get two.
     * Each event can contain two different support layers at 16+ players.
     */
    private void tickCrystalConcurrentAttackDirector(ServerLevel level, LivingEntity trackedTarget) {
        if (!isAutoAiEnabled() || dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.FLYING
            || !hasActiveAction() || pendingActionAge < 14 || actionAnimationTicks < 16
            || crystalConcurrentAttackCooldown > 0) return;

        int raidPlayers = countCombatPlayers(level);
        if (raidPlayers <= 0) return;

        int adaptiveMaxEvents = raidPlayers >= 8
            ? CRYSTAL_CONCURRENT_MAX_EVENTS_RAID
            : CRYSTAL_CONCURRENT_MAX_EVENTS_SMALL;
        int maxEvents = Math.min(configuredMaxConcurrentAttacks, adaptiveMaxEvents);
        if (crystalConcurrentEventsThisAction >= maxEvents) return;

        int layers = raidPlayers >= 16 ? CRYSTAL_CONCURRENT_MAX_LAYERS : 1;
        if (pendingAction == PendingAction.CRYSTAL_CATACLYSM) layers = 1;

        for (int i = 0; i < layers; i++) {
            int variant = Math.floorMod(crystalConcurrentPatternSerial++, 4);
            launchCrystalConcurrentLayer(level, trackedTarget, variant);
        }

        crystalConcurrentEventsThisAction++;
        int range = CRYSTAL_CONCURRENT_MAX_DELAY - CRYSTAL_CONCURRENT_MIN_DELAY + 1;
        crystalConcurrentAttackCooldown = CRYSTAL_CONCURRENT_MIN_DELAY + random.nextInt(Math.max(1, range));
    }

    private void launchCrystalConcurrentLayer(ServerLevel level, LivingEntity trackedTarget, int variant) {
        switch (variant) {
            case 0 -> launchCrystalConcurrentOrbVolley(level, trackedTarget);
            case 1 -> launchCrystalConcurrentDetonations(level, DragonAttackVfxPayload.CRYSTAL_MINES);
            case 2 -> launchCrystalConcurrentCrossfire(level);
            default -> launchCrystalConcurrentSkyfall(level);
        }
    }

    private void launchCrystalConcurrentOrbVolley(ServerLevel level, LivingEntity trackedTarget) {
        List<ServerPlayer> targets = crystalSelectedTargets(level, countCombatPlayers(level) >= 16 ? 4 : 2);
        if (targets.isEmpty() && trackedTarget instanceof ServerPlayer player) targets = List.of(player);
        if (targets.isEmpty()) return;

        Vec3 forward = getLookAngle().multiply(1.0, 0.0, 1.0);
        if (forward.lengthSqr() < 1.0e-6) forward = new Vec3(0.0, 0.0, 1.0);
        forward = forward.normalize();
        Vec3 side = new Vec3(-forward.z, 0.0, forward.x);

        int shotsPerTarget = targets.size() >= 4 ? 1 : 2;
        for (ServerPlayer player : targets) {
            Vec3 predicted = predictCrystalTarget(player, 5.5).add(0.0, 1.0, 0.0);
            for (int shot = 0; shot < shotsPerTarget; shot++) {
                double sideOffset = shotsPerTarget == 1 ? 0.0 : (shot == 0 ? -2.6 : 2.6);
                Vec3 spawn = position().add(side.scale(sideOffset)).add(0.0, 2.6 + shot * 0.6, 0.0);
                spawnCrystalOrb(level, spawn, predicted, CrystalBarrageOrbEntity.HEAVY, 1.62);
            }
        }
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.BARRAGE_VOLLEY, 12, 1.32f);
    }

    private void launchCrystalConcurrentDetonations(ServerLevel level, int effect) {
        List<ServerPlayer> targets = crystalSelectedTargets(level, countCombatPlayers(level) >= 16 ? 5 : 3);
        if (targets.isEmpty()) return;

        int index = 0;
        for (ServerPlayer player : targets) {
            Vec3 center = groundPoint(level, predictCrystalTarget(player, 4.0 + index * 0.6));
            queueCrystalStrike(level, effect, center,
                index == 0 ? 5.0 : 4.2,
                14 + (index % 3) * 3,
                index == 0 ? CrystalArenaVfxPayload.STYLE_OVERCHARGED : CrystalArenaVfxPayload.STYLE_MINE,
                index == 0 ? 6.8f : 5.0f,
                index == 0 ? 1.25f : 0.90f);
            index++;
        }
        DragonVfxDispatcher.attack(this, effect, 14, 1.28f);
    }

    private void launchCrystalConcurrentCrossfire(ServerLevel level) {
        List<ServerPlayer> targets = crystalSelectedTargets(level, countCombatPlayers(level) >= 20 ? 3 : 2);
        if (targets.isEmpty()) return;

        for (ServerPlayer player : targets) {
            Vec3 center = groundPoint(level, predictCrystalTarget(player, 4.5));
            Vec3[] offsets = {
                new Vec3(5.5, 0.0, 0.0), new Vec3(-5.5, 0.0, 0.0),
                new Vec3(0.0, 0.0, 5.5), new Vec3(0.0, 0.0, -5.5)
            };
            for (int i = 0; i < offsets.length; i++) {
                queueCrystalStrike(level, DragonAttackVfxPayload.CROSSFIRE,
                    groundPoint(level, center.add(offsets[i])),
                    3.4, 12 + i * 2,
                    CrystalArenaVfxPayload.STYLE_LINE, 4.8f, 0.82f);
            }
        }
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CROSSFIRE, 16, 1.30f);
    }

    private void launchCrystalConcurrentSkyfall(ServerLevel level) {
        List<ServerPlayer> targets = crystalSelectedTargets(level, countCombatPlayers(level) >= 16 ? 4 : 2);
        if (targets.isEmpty()) return;

        int i = 0;
        for (ServerPlayer player : targets) {
            Vec3 predicted = predictCrystalTarget(player, 5.0 + i);
            Vec3 spawn = predicted.add((random.nextDouble() - 0.5) * 5.0,
                20.0 + random.nextDouble() * 7.0,
                (random.nextDouble() - 0.5) * 5.0);
            spawnCrystalOrb(level, spawn, predicted.add(0.0, 0.35, 0.0),
                i == 0 ? CrystalBarrageOrbEntity.OVERCHARGED : CrystalBarrageOrbEntity.HEAVY,
                i == 0 ? 1.82 : 1.68);
            i++;
        }
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SKYFALL_BARRAGE, 16, 1.38f);
    }

    /**
     * With SIN DELAY enabled, compatible panel attacks can be injected as secondary layers instead
     * of cancelling the current primary action. Movement-only actions (DIVE/SPRINT) still own the
     * body's state machine and therefore do not overlap this way.
     */
    private boolean tryLaunchCrystalConcurrentManual(ServerLevel level, DragonControlAction action) {
        if (dragonKind != DragonKind.CRYSTAL || !hasActiveAction()) return false;

        switch (action) {
            case PROJECTILE, CRYSTAL_BARRAGE, CRYSTAL_HUNTER_BURST -> {
                launchCrystalConcurrentOrbVolley(level, getTarget());
            }
            case CRYSTAL_METEOR_STORM, CRYSTAL_CARPET_BOMB, CRYSTAL_SKYFALL_BARRAGE -> {
                launchCrystalConcurrentSkyfall(level);
            }
            case CRYSTAL_CROSSFIRE, CRYSTAL_FAULT_LINES, CRYSTAL_ROTATING_CROSS,
                 CRYSTAL_MOVING_WALL, CRYSTAL_GRID_EXECUTION -> {
                launchCrystalConcurrentCrossfire(level);
            }
            case CRYSTAL_REPULSION, CRYSTAL_NOVA, CRYSTAL_SPIRAL_STORM,
                 CRYSTAL_SAFE_ZONE_COLLAPSE, CRYSTAL_SECTOR_COLLAPSE, CRYSTAL_CLOSING_RING,
                 CRYSTAL_MINES -> {
                launchCrystalConcurrentDetonations(level, DragonAttackVfxPayload.CRYSTAL_MINES);
            }
            case CRYSTAL_CATACLYSM -> {
                launchCrystalConcurrentSkyfall(level);
                launchCrystalConcurrentDetonations(level, DragonAttackVfxPayload.CATACLYSM);
            }
            default -> {
                return false;
            }
        }

        crystalConcurrentAttackCooldown = Math.max(crystalConcurrentAttackCooldown, 10);
        return true;
    }

    private void tickDive(ServerLevel level, LivingEntity currentTarget) {
        getNavigation().stop();
        setNoGravity(true);
        if (diveTarget == Vec3.ZERO && currentTarget != null) diveTarget = currentTarget.position();
        Vec3 aim = diveTarget.add(0.0, 0.55, 0.0);
        steerToward(aim, dragonKind == DragonKind.THUNDER ? 1.75 : 2.45);
        double horizontalSq = (getX() - aim.x) * (getX() - aim.x) + (getZ() - aim.z) * (getZ() - aim.z);
        double impactThreshold = dragonKind == DragonKind.CRYSTAL ? 7.0 : 4.5;
        if ((horizontalSq <= impactThreshold * impactThreshold && getY() <= aim.y + (dragonKind == DragonKind.CRYSTAL ? 4.5 : 2.5))
            || onGround() || stateTicks >= (dragonKind == DragonKind.CRYSTAL ? 30 : 38)) {
            diveImpact(level);
            transitionTo(DragonBossState.TAKEOFF);
            takeoffOriginY = getY();
        }
    }

    private void tickLanding(ServerLevel level) {
        getNavigation().stop();
        setNoGravity(true);
        // R99: do not trust the vanilla heightmap here. Event arenas can exist above/below the
        // normal dimension build Y, and heightmaps may not describe those extended structures.
        // A collision ray from the dragon downward finds the actual platform the boss is over.
        double targetY = resolveExtendedSurfaceY(level, getX(), getZ(), getY(), 384.0) + 0.15;
        Vec3 vel = getDeltaMovement();
        setDeltaMovement(vel.x * 0.82, -0.36, vel.z * 0.82);
        if (getY() <= targetY + 0.85 || onGround() || stateTicks >= 90) {
            setPos(getX(), Math.max(getY(), targetY), getZ());
            setNoGravity(false);
            setDeltaMovement(Vec3.ZERO);
            if (dragonKind == DragonKind.THUNDER) thunderLandingImpact(level);
            transitionTo(DragonBossState.GROUND);
        }
    }

    private void steerToward(Vec3 desired, double speed) {
        Vec3 delta = desired.subtract(position());
        if (delta.lengthSqr() < 0.001) return;
        Vec3 wanted = delta.normalize().scale(speed);
        Vec3 velocity = getDeltaMovement().scale(0.72).add(wanted.scale(0.28));
        setDeltaMovement(velocity);
        face(position().add(velocity));
    }

    private void face(Vec3 point) {
        Vec3 d = point.subtract(position());
        if (d.lengthSqr() < 0.0001) return;
        float desiredYaw = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0f;
        float maxTurn = bossState().airborne()
            ? (dragonKind == DragonKind.THUNDER ? 9.0f : 6.5f)
            : (dragonKind == DragonKind.THUNDER ? 13.0f : 10.0f);
        float delta = Mth.wrapDegrees(desiredYaw - getYRot());
        float yaw = getYRot() + Mth.clamp(delta, -maxTurn, maxTurn);
        setYRot(yaw);
        yBodyRot = yaw;
    }

    /**
     * Bedrock's look_at_target animation is a head/neck overlay, not a body rotation. Keep the
     * vanilla head yaw/pitch channels pointed at the target so GeckoLib's query.head_* values can
     * drive the imported neck0/neck1/head0 animation while the flight loop keeps flapping.
     */
    private void aimHeadAt(LivingEntity target) {
        Vec3 from = getEyePosition();
        Vec3 d = target.getEyePosition().subtract(from);
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        if (horizontal < 0.0001 && Math.abs(d.y) < 0.0001) return;

        float desiredYaw = (float) (Mth.atan2(d.z, d.x) * (180.0 / Math.PI)) - 90.0f;
        float relativeYaw = Mth.clamp(Mth.wrapDegrees(desiredYaw - yBodyRot), -68.0f, 68.0f);
        yHeadRot = yBodyRot + relativeYaw;

        float desiredPitch = (float) (-(Mth.atan2(d.y, Math.max(0.001, horizontal)) * (180.0 / Math.PI)));
        setXRot(Mth.clamp(desiredPitch, -42.0f, 48.0f));
    }

    private void relaxHead() {
        float delta = Mth.wrapDegrees(yBodyRot - yHeadRot);
        yHeadRot += Mth.clamp(delta, -6.0f, 6.0f);
        setXRot(getXRot() * 0.82f);
    }

    /** Recreates the authored Dragon 3 walk/fly sound keyframes on the authoritative server. */
    private void tickBedrockMovementAudio(ServerLevel level, DragonBossState state) {
        float pitch = dragonKind == DragonKind.THUNDER ? 1.02f : 0.92f;
        if (state == DragonBossState.GROUND && horizontalSpeedSqr() > 0.004) {
            if (dragonKind == DragonKind.CRYSTAL && isGroundSprinting()) {
                int phase = tickCount % 20;
                if (phase == 3 || phase == 9 || phase == 14 || phase == 18) {
                    level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.STEP, SoundSource.HOSTILE, 2.20f, 0.82f);
                }
            } else {
                int phase = tickCount % 40;
                if (phase == 8 || phase == 14 || phase == 28 || phase == 34) {
                    level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.STEP, SoundSource.HOSTILE, 1.55f, pitch);
                }
            }
            return;
        }
        if (state.airborne() && state != DragonBossState.DIVING) {
            int phase = tickCount % 40;
            // R65 audio mix: keep the proven Bedrock flap pair as the primary sound. The user's
            // long dragonflap sample is only a quiet texture layer every two cycles, never a replacement.
            if (phase == 0) {
                level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.WING_FLAP_DOWN,
                    SoundSource.HOSTILE, 2.35f, pitch);
                if (dragonKind == DragonKind.CRYSTAL && tickCount % 80 == 0) {
                    level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.CRYSTAL_WING_FLAP,
                        SoundSource.HOSTILE, 0.62f, 0.94f + random.nextFloat() * 0.05f);
                }
            } else if (phase == 17) {
                level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.WING_FLAP_UP,
                    SoundSource.HOSTILE, 2.1f, pitch);
            }
        }
    }

    private LivingEntity chooseTarget(ServerLevel level) {
        AABB area = getBoundingBox().inflate(Math.min(configuredTargetRange, 256.0), Math.max(64.0, configuredTargetRange * 0.50), Math.min(configuredTargetRange, 256.0));
        List<Player> players = level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild);
        if (players.isEmpty()) return null;

        if (dragonKind == DragonKind.CRYSTAL) {
            // Crystal is a formation-breaker: target a player inside the densest local cluster, not
            // simply the closest body. 80 players is only 6,400 comparisons every 30 ticks.
            Player best = null;
            double bestScore = -Double.MAX_VALUE;
            for (Player candidate : players) {
                int neighbours = 0;
                for (Player other : players) {
                    if (other != candidate && other.distanceToSqr(candidate) <= 14.0 * 14.0) neighbours++;
                }
                double score = neighbours * 24.0 - Math.sqrt(distanceToSqr(candidate)) * 0.30;
                if (score > bestScore) {
                    bestScore = score;
                    best = candidate;
                }
            }
            return best;
        }

        return players.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
    }

    private int countCombatPlayers(ServerLevel level) {
        int count = 0;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.getAbilities().instabuild) continue;
            if (player.distanceToSqr(this) <= configuredTargetRange * configuredTargetRange) count++;
        }
        return count;
    }

    private int countPlayersNear(ServerLevel level, Vec3 center, double radius) {
        double radiusSq = radius * radius;
        int count = 0;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.getAbilities().instabuild) continue;
            if (player.position().distanceToSqr(center) <= radiusSq) count++;
        }
        return count;
    }

    private List<ServerPlayer> crystalCombatPlayers(ServerLevel level) {
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.getAbilities().instabuild) continue;
            if (player.distanceToSqr(this) <= configuredTargetRange * configuredTargetRange) players.add(player);
        }
        return players;
    }

    /** Hunter Burst prefers the player with the fewest nearby allies, so isolation is dangerous. */
    private ServerPlayer chooseIsolatedTarget(ServerLevel level) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return null;
        ServerPlayer best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (ServerPlayer candidate : players) {
            int neighbours = 0;
            for (ServerPlayer other : players) {
                if (other == candidate) continue;
                if (other.distanceToSqr(candidate) <= 14.0 * 14.0) neighbours++;
            }
            double score = neighbours * 100.0 + Math.sqrt(distanceToSqr(candidate));
            if (score < bestScore) { bestScore = score; best = candidate; }
        }
        return best;
    }

    private Vec3 predictCrystalTarget(LivingEntity target, double leadTicks) {
        if (target == null) return position();
        Vec3 velocity = target.getDeltaMovement().multiply(1.0, 0.0, 1.0);
        double horizontalSpeed = velocity.length();
        if (horizontalSpeed > 0.95) velocity = velocity.scale(0.95 / horizontalSpeed);
        return target.position().add(velocity.scale(Mth.clamp(leadTicks, 0.0, 12.0)));
    }

    /**
     * R76 arena steering: retain the authored pattern but pull each detonation a limited amount
     * toward the nearest player's predicted position. This prevents attacks from wasting themselves
     * on empty floor while still leaving visible dodge space.
     */
    private Vec3 directCrystalStrikeTowardPlayers(ServerLevel level, Vec3 requested, int delayTicks) {
        if (requested == null) return null;

        ServerPlayer closest = null;
        double bestDistance = CRYSTAL_STRIKE_TARGET_SEARCH * CRYSTAL_STRIKE_TARGET_SEARCH;
        for (ServerPlayer player : crystalCombatPlayers(level)) {
            double distance = player.position().distanceToSqr(requested);
            if (distance < bestDistance) {
                bestDistance = distance;
                closest = player;
            }
        }

        if (closest == null && getTarget() instanceof ServerPlayer tracked && validTarget(tracked)) {
            closest = tracked;
        }
        if (closest == null) return requested;

        double leadTicks = Math.min(10.0, Math.max(2.0, delayTicks * 0.30));
        Vec3 predicted = predictCrystalTarget(closest, leadTicks);
        Vec3 delta = predicted.subtract(requested).multiply(1.0, 0.0, 1.0);
        double distance = delta.length();
        if (distance < 1.0e-5) return requested;
        if (distance > CRYSTAL_STRIKE_MAX_SNAP) {
            delta = delta.scale(CRYSTAL_STRIKE_MAX_SNAP / distance);
        }
        return groundPoint(level, requested.add(delta));
    }

    private void spawnCrystalOrb(ServerLevel level, Vec3 spawn, Vec3 target, int variant, double speed) {
        Vec3 direction = target.subtract(spawn);
        if (direction.lengthSqr() < 1.0e-6) return;
        CrystalBarrageOrbEntity orb = new CrystalBarrageOrbEntity(
            level, this, direction, variant, speed * CRYSTAL_PROJECTILE_SPEED_SCALE);
        orb.setPos(spawn.x, spawn.y, spawn.z);
        level.addFreshEntity(orb);
    }

    private boolean validTarget(LivingEntity entity) {
        return entity != null && entity.isAlive() && !entity.isRemoved() && entity.distanceToSqr(this) <= configuredTargetRange * configuredTargetRange
            && (!(entity instanceof Player p) || (!p.isSpectator() && !p.getAbilities().instabuild));
    }

    public boolean handleAdminAction(ServerPlayer operator, DragonControlAction action) {
        // R77 SIN DELAY also acts as the manual simultaneous-attack mode.
        // Compatible projectile/arena attacks are injected as secondary layers while the current
        // primary animation keeps running. Movement-only actions still replace the primary state.
        boolean manualAttack = dragonKind == DragonKind.CRYSTAL && isCrystalManualAttackAction(action);
        if (manualAttack && isCrystalNoDelayEnabled()) {
            attackCooldown = 0;
            if (hasActiveAction() && tryLaunchCrystalConcurrentManual(operator.serverLevel(), action)) {
                if (configuredPanelFeedback) {
                    operator.displayClientMessage(Component.literal("[Dragon Panel] " + dragonKind.displayName()
                        + " | " + action.name() + " SIMULTANEO OK"), true);
                }
                return true;
            }
            if (hasActiveAction()) clearAction();
            if (isCrystalCharging() && action != DragonControlAction.CRYSTAL_SPRINT) clearCrystalCharge(false);
        }

        boolean success = switch (action) {
            case WAKE -> wakeBoss();
            case SLEEP -> sleepBoss();
            case TAKEOFF -> beginTakeoff();
            case LAND -> beginLanding();
            case DIVE -> beginDive(validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case BREATH -> dragonKind == DragonKind.CRYSTAL ? false : performBreath(operator.serverLevel(), validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case PROJECTILE -> performProjectile(operator.serverLevel(), validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case BITE, SPECIAL -> false; // R81 Thunder kit only uses authored run/fly/dive/beam/projectile clips.
            case THUNDER_IDLE -> setThunderGroundMode(1);
            case THUNDER_RUN -> setThunderGroundMode(2);
            case THUNDER_FLY_UP -> beginThunderFlyUp();
            case THUNDER_FLY_DOWN -> beginThunderFlyDown();
            case THUNDER_BEAM -> dragonKind == DragonKind.THUNDER && performBreath(operator.serverLevel(), validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_MULTISHOT -> dragonKind == DragonKind.THUNDER && performThunderMultishot(operator.serverLevel(), validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_RAGE_BARRAGE -> dragonKind == DragonKind.THUNDER && performThunderRageBarrage(operator.serverLevel());
            case THUNDER_REALITY_LIFT -> dragonKind == DragonKind.THUNDER && performThunderRealityLift(operator.serverLevel());
            case THUNDER_SKY_RAIN -> dragonKind == DragonKind.THUNDER && performThunderSkyRain(operator.serverLevel());
            case THUNDER_REALITY_CROWN -> dragonKind == DragonKind.THUNDER && performThunderRealityCrown(operator.serverLevel());
            case THUNDER_GROUND_RIFT_SPRINT -> performThunderGroundTechnique(operator.serverLevel(), 1);
            case THUNDER_GROUND_REALITY_HEAVE -> performThunderGroundTechnique(operator.serverLevel(), 2);
            case THUNDER_GROUND_VIOLET_CAGE -> performThunderGroundTechnique(operator.serverLevel(), 3);
            case THUNDER_GROUND_CHAIN_ARC -> performThunderGroundTechnique(operator.serverLevel(), 4);
            case THUNDER_GROUND_GRAVITY_REVERSAL -> performThunderGroundTechnique(operator.serverLevel(), 5);
            case THUNDER_GROUND_SHATTER_RINGS -> performThunderGroundTechnique(operator.serverLevel(), 6);
            case THUNDER_GROUND_MAW_SWEEP -> performThunderGroundTechnique(operator.serverLevel(), 7);
            case THUNDER_GROUND_THUNDER_MINES -> performThunderGroundTechnique(operator.serverLevel(), 8);
            case THUNDER_GROUND_RIFT_SPEARS -> performThunderGroundTechnique(operator.serverLevel(), 9);
            case THUNDER_GROUND_CATACLYSM_RUN -> performThunderGroundTechnique(operator.serverLevel(), 10);
            case THUNDER_AIR_MULTISHOT_FURY -> performThunderAirTechnique(operator.serverLevel(), 11, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_RAGE_360 -> performThunderAirTechnique(operator.serverLevel(), 12, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_MULTI_BEAM -> performThunderAirTechnique(operator.serverLevel(), 13, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_SKY_RAIN -> performThunderAirTechnique(operator.serverLevel(), 14, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_REALITY_CROWN -> performThunderAirTechnique(operator.serverLevel(), 15, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_REALITY_LIFT -> performThunderAirTechnique(operator.serverLevel(), 16, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_ORBITAL_SPIRAL -> performThunderAirTechnique(operator.serverLevel(), 17, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_CELESTIAL_LANCES -> performThunderAirTechnique(operator.serverLevel(), 18, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_THUNDER_WEB -> performThunderAirTechnique(operator.serverLevel(), 19, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_GRAVITY_INVERSION -> performThunderAirTechnique(operator.serverLevel(), 20, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_VOID_CORRIDOR -> performThunderAirTechnique(operator.serverLevel(), 21, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_PRISM_CROSS -> performThunderAirTechnique(operator.serverLevel(), 22, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_STARFALL_CARPET -> performThunderAirTechnique(operator.serverLevel(), 23, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_HALO_COLLAPSE -> performThunderAirTechnique(operator.serverLevel(), 24, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_DIMENSION_SHARDS -> performThunderAirTechnique(operator.serverLevel(), 25, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_TWIN_SWEEP -> performThunderAirTechnique(operator.serverLevel(), 26, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_SKY_PRISON -> performThunderAirTechnique(operator.serverLevel(), 27, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_THUNDER_NOVA -> performThunderAirTechnique(operator.serverLevel(), 28, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_REALITY_WAVE -> performThunderAirTechnique(operator.serverLevel(), 29, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case THUNDER_AIR_FINAL_CALAMITY -> performThunderAirTechnique(operator.serverLevel(), 30, validTarget(getTarget()) ? getTarget() : chooseTarget(operator.serverLevel()));
            case CRYSTAL_IDLE -> setCrystalGroundTechnique(operator.serverLevel(), 1);
            case CRYSTAL_WALK -> setCrystalGroundTechnique(operator.serverLevel(), 3); // legacy alias
            case CRYSTAL_SPRINT -> setCrystalGroundTechnique(operator.serverLevel(), 3);
            case CRYSTAL_BARRAGE -> performCrystalBarrage(operator.serverLevel());
            case CRYSTAL_REPULSION -> performCrystalRepulsion(operator.serverLevel());
            case CRYSTAL_METEOR_STORM -> performCrystalMeteorStorm(operator.serverLevel());
            case CRYSTAL_CROSSFIRE -> performCrystalCrossfire(operator.serverLevel());
            case CRYSTAL_CARPET_BOMB -> performCrystalCarpetBomb(operator.serverLevel());
            case CRYSTAL_HUNTER_BURST -> performCrystalHunterBurst(operator.serverLevel());
            case CRYSTAL_NOVA -> performCrystalNova(operator.serverLevel());
            case CRYSTAL_SPIRAL_STORM -> performCrystalSpiralStorm(operator.serverLevel());
            case CRYSTAL_SKYFALL_BARRAGE -> performCrystalSkyfallBarrage(operator.serverLevel());
            case CRYSTAL_SAFE_ZONE_COLLAPSE -> performCrystalSafeZoneCollapse(operator.serverLevel());
            case CRYSTAL_SECTOR_COLLAPSE -> performCrystalSectorCollapse(operator.serverLevel());
            case CRYSTAL_CLOSING_RING -> performCrystalClosingRing(operator.serverLevel());
            case CRYSTAL_FAULT_LINES -> performCrystalFaultLines(operator.serverLevel());
            case CRYSTAL_ROTATING_CROSS -> performCrystalRotatingCross(operator.serverLevel());
            case CRYSTAL_MOVING_WALL -> performCrystalMovingWall(operator.serverLevel());
            case CRYSTAL_GRID_EXECUTION -> performCrystalGridExecution(operator.serverLevel());
            case CRYSTAL_MINES -> performCrystalMines(operator.serverLevel());
            case CRYSTAL_CATACLYSM -> performCrystalCataclysm(operator.serverLevel());
            case CRYSTAL_CHANGE_TARGET -> cycleCrystalTarget(operator);
            case CRYSTAL_TOGGLE_MULTI_TARGET -> {
                if (dragonKind != DragonKind.CRYSTAL) yield false;
                entityData.set(CRYSTAL_MULTI_TARGET, !isCrystalMultiTargetEnabled());
                yield true;
            }
            case CRYSTAL_TOGGLE_NO_DELAY -> {
                if (dragonKind != DragonKind.CRYSTAL) yield false;
                boolean enabled = !isCrystalNoDelayEnabled();
                entityData.set(CRYSTAL_NO_DELAY, enabled);
                if (enabled) attackCooldown = 0;
                yield true;
            }
            case TOGGLE_AUTO_AI -> {
                boolean enabled = !isAutoAiEnabled();
                entityData.set(AUTO_AI, enabled);
                if (enabled) {
                    entityData.set(CRYSTAL_GROUND_TECHNIQUE, 0);
                    entityData.set(THUNDER_GROUND_MODE, 0);
                }
                yield true;
            }
        };

        if (success && manualAttack && isCrystalNoDelayEnabled()) attackCooldown = 0;
        if (configuredPanelFeedback) {
            operator.displayClientMessage(Component.literal("[Dragon Panel] " + dragonKind.displayName() + " | " + action.name() + (success ? " OK" : " NO DISPONIBLE")), true);
        }
        return success;
    }

    private boolean isCrystalManualAttackAction(DragonControlAction action) {
        return switch (action) {
            case DIVE, PROJECTILE, CRYSTAL_SPRINT, CRYSTAL_BARRAGE, CRYSTAL_REPULSION,
                 CRYSTAL_METEOR_STORM, CRYSTAL_CROSSFIRE, CRYSTAL_CARPET_BOMB,
                 CRYSTAL_HUNTER_BURST, CRYSTAL_NOVA, CRYSTAL_SPIRAL_STORM,
                 CRYSTAL_SKYFALL_BARRAGE, CRYSTAL_SAFE_ZONE_COLLAPSE, CRYSTAL_SECTOR_COLLAPSE,
                 CRYSTAL_CLOSING_RING, CRYSTAL_FAULT_LINES, CRYSTAL_ROTATING_CROSS,
                 CRYSTAL_MOVING_WALL, CRYSTAL_GRID_EXECUTION, CRYSTAL_MINES, CRYSTAL_CATACLYSM -> true;
            default -> false;
        };
    }

    /**
     * Manual target tracker. Selecting another player never changes AUTO IA; it only locks the
     * autonomous boss onto that target until the target becomes invalid or another player is selected.
     */
    private boolean cycleCrystalTarget(ServerPlayer operator) {
        if (dragonKind != DragonKind.CRYSTAL) return false;
        ServerLevel level = operator.serverLevel();
        ServerPlayer aggressor = crystalRecentAggressor(level);
        ServerPlayer next = aggressor != null ? aggressor : crystalNearestTrackerTarget(level);
        if (next == null) {
            crystalTrackerTargetLocked = false;
            return false;
        }
        crystalTrackerTargetLocked = true;
        setTarget(next);
        face(next.position());
        if (configuredPanelFeedback) {
            operator.displayClientMessage(Component.literal("[Dragon Panel] TRACKER -> "
                + next.getGameProfile().getName()
                + " | " + (aggressor != null ? "AGRESOR" : "MÁS CERCANO")
                + " | AUTO IA: " + (isAutoAiEnabled() ? "ON" : "OFF")), false);
        }
        return true;
    }

    private ServerPlayer crystalRecentAggressor(ServerLevel level) {
        if (crystalRecentAggressorUuid == null || level.getGameTime() > crystalRecentAggressorExpiresAt) {
            crystalRecentAggressorUuid = null;
            return null;
        }
        for (ServerPlayer player : crystalCombatPlayers(level)) {
            if (player.getUUID().equals(crystalRecentAggressorUuid)) return player;
        }
        return null;
    }

    private ServerPlayer crystalNearestTrackerTarget(ServerLevel level) {
        return crystalCombatPlayers(level).stream()
            .min(Comparator.comparingDouble(this::distanceToSqr))
            .orElse(null);
    }

    /**
     * Returns a stable rotating target set for compatible attacks. MULTITARGET OFF intentionally
     * collapses to the manually selected/current target so operators can test single-player pressure.
     */
    private List<ServerPlayer> crystalSelectedTargets(ServerLevel level, int requestedMax) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return List.of();
        players.sort(Comparator.comparingInt(Entity::getId));

        if (!isCrystalMultiTargetEnabled()) {
            if (getTarget() instanceof ServerPlayer current && players.contains(current)) return List.of(current);
            LivingEntity picked = chooseTarget(level);
            return picked instanceof ServerPlayer player ? List.of(player) : List.of(players.get(0));
        }

        int count = Math.max(1, Math.min(requestedMax, players.size()));
        int start = Math.floorMod(crystalTargetCursor, players.size());
        List<ServerPlayer> selected = new ArrayList<>(count);
        for (int i = 0; i < count; i++) selected.add(players.get((start + i) % players.size()));
        crystalTargetCursor = (start + count) % players.size();
        return selected;
    }

    private boolean setCrystalGroundTechnique(ServerLevel level, int technique) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.GROUND || technique < 1 || technique > 3) return false;
        entityData.set(AUTO_AI, false);
        clearCrystalCharge(false);

        if (technique == 1) {
            entityData.set(CRYSTAL_GROUND_TECHNIQUE, 1);
            entityData.set(GROUND_SPRINTING, false);
            setTarget(null);
            getNavigation().stop();
            setDeltaMovement(Vec3.ZERO);
            return true;
        }

        LivingEntity crowdTarget = chooseTarget(level);
        if (crowdTarget == null) return false;
        int normalizedTechnique = technique >= 2 ? 3 : technique;
        entityData.set(CRYSTAL_GROUND_TECHNIQUE, normalizedTechnique);
        setTarget(crowdTarget);
        return beginCrystalGroundCharge(level, crowdTarget, true, true);
    }

    /**
     * R73 live operator stats. The panel has no practical gameplay ceiling. Values are only
     * constrained to Float.MAX_VALUE / 32 so Minecraft's float-based health/damage pipeline
     * keeps headroom for attack multipliers, explosions and derived damage calculations.
     */
    private static final double LIVE_STAT_ENGINE_MAX = (double) Float.MAX_VALUE / 32.0;

    public double liveAttackDamage() {
        float synced = entityData.get(LIVE_ATTACK_DAMAGE);
        return synced > 0.0f || dragonKind.attackDamage() == 0.0
            ? synced
            : dragonKind.attackDamage();
    }

    /**
     * R75: fixed Crystal technique damage values were originally balanced around base damage 13.
     * Scale those legacy values with the live panel damage so every Crystal technique responds
     * to DANO, not only bite/projectile/dive.
     */
    private float crystalScaledLegacyDamage(double legacyDamage) {
        double reference = 13.0;
        double scale = Math.max(0.0, liveAttackDamage()) / reference;
        return (float)Math.min(LIVE_STAT_ENGINE_MAX, Math.max(0.0, legacyDamage * scale));
    }

    /**
     * R78 anti-airtime rule. Crystal attacks can still shove horizontally, but repeated simultaneous
     * hits cannot stack the player's upward velocity into a long airborne state.
     */
    private void capCrystalPlayerLift(Player player, double maxUpwardVelocity) {
        Vec3 velocity = player.getDeltaMovement();
        if (velocity.y > maxUpwardVelocity) {
            player.setDeltaMovement(velocity.x, maxUpwardVelocity, velocity.z);
        }
        player.hurtMarked = true;
    }

    // R99 live flight tuning for the OP panel. These values are relative to the tracked target,
    // so they remain valid in arenas at arbitrary absolute Y coordinates.
    public double liveFlightHeight() { return configuredFlightHeight; }
    public double liveFlightSpeed() { return configuredFlightSpeed; }
    public double liveOrbitRadius() { return configuredOrbitRadius; }

    public void setLiveFlightHeight(double requested) {
        if (!Double.isFinite(requested)) return;
        configuredFlightHeight = Mth.clamp(requested, 4.0, 512.0);
    }

    public void setLiveFlightSpeed(double requested) {
        if (!Double.isFinite(requested)) return;
        configuredFlightSpeed = Mth.clamp(requested, 0.05, 5.0);
    }

    public void setLiveOrbitRadius(double requested) {
        if (!Double.isFinite(requested)) return;
        configuredOrbitRadius = Mth.clamp(requested, 4.0, 256.0);
    }

    /** R91 applies a validated config snapshot exactly once to a fresh/legacy-unconfigured boss. */
    public void applyServerSpawnConfig(double maxHealth, double attackDamage, double movementSpeed,
                                       double followRange, double targetRange, double flightSpeed,
                                       double flightHeight, double orbitRadius, boolean autoAi,
                                       boolean multiTarget, int maxConcurrentAttacks, boolean panelFeedback) {
        if (serverSpawnConfigInitialized) return;
        setLiveMaxHealth(maxHealth);
        setHealth(getMaxHealth());
        setLiveAttackDamage(attackDamage);
        var movement = getAttribute(Attributes.MOVEMENT_SPEED);
        if (movement != null) movement.setBaseValue(movementSpeed);
        var follow = getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null) follow.setBaseValue(followRange);
        configuredTargetRange = Mth.clamp(targetRange, 16.0, 512.0);
        configuredFlightSpeed = Mth.clamp(flightSpeed, 0.05, 5.0);
        configuredFlightHeight = Mth.clamp(flightHeight, 4.0, 512.0);
        configuredOrbitRadius = Mth.clamp(orbitRadius, 4.0, 256.0);
        configuredMaxConcurrentAttacks = Mth.clamp(maxConcurrentAttacks, 0, 8);
        configuredPanelFeedback = panelFeedback;
        entityData.set(AUTO_AI, autoAi);
        if (dragonKind == DragonKind.CRYSTAL) entityData.set(CRYSTAL_MULTI_TARGET, multiTarget);
        serverSpawnConfigInitialized = true;
    }

    public void setLiveMaxHealth(double requested) {
        if (!Double.isFinite(requested)) return;
        double safe = Math.max(1.0, Math.min(LIVE_STAT_ENGINE_MAX, requested));
        float oldMax = Math.max(1.0f, getMaxHealth());
        float ratio = Mth.clamp(getHealth() / oldMax, 0.0f, 1.0f);
        var attribute = getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null) return;
        attribute.setBaseValue(safe);
        float newMax = getMaxHealth();
        setHealth(Math.max(1.0f, newMax * ratio));
    }

    public void setLiveCurrentHealth(double requested) {
        if (!Double.isFinite(requested) || !isAlive()) return;
        double safe = Math.max(0.5, Math.min((double) getMaxHealth(), requested));
        setHealth((float) safe);
    }

    public void setLiveAttackDamage(double requested) {
        if (!Double.isFinite(requested)) return;
        double safe = Math.max(0.0, Math.min(LIVE_STAT_ENGINE_MAX, requested));
        float synced = (float) safe;

        // R74 source of truth: synchronized custom value. This is what the panel reads and
        // what all Crystal/Dragon attacks use, so values such as 14, 20, 100, etc. are not
        // snapped back to the DragonKind default of 13.
        entityData.set(LIVE_ATTACK_DAMAGE, synced);

        // Keep vanilla ATTACK_DAMAGE mirrored for compatibility with external mods/debug tools.
        // Even if another mod or vanilla range sanitizer clamps it, BossMystrix combat uses
        // LIVE_ATTACK_DAMAGE and therefore remains correct.
        var attribute = getAttribute(Attributes.ATTACK_DAMAGE);
        if (attribute != null) attribute.setBaseValue(safe);
    }

    public boolean wakeBoss() {
        if (!isAlive() || bossState() != DragonBossState.SLEEPING) return false;
        transitionTo(DragonBossState.WAKING);
        entityData.set(CRYSTAL_GROUND_TECHNIQUE, 0);
        entityData.set(THUNDER_GROUND_MODE, 0);
        level().playSound(null, getX(), getY(), getZ(), DragonBossSounds.IDLE, SoundSource.HOSTILE, 3.2f, dragonKind == DragonKind.THUNDER ? 1.02f : 0.90f);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.WAKE, 28, 0.90f);
        return true;
    }

    public boolean sleepBoss() {
        if (!isAlive() || bossState() == DragonBossState.SLEEPING) return false;
        transitionTo(DragonBossState.SLEEPING);
        entityData.set(CRYSTAL_GROUND_TECHNIQUE, 0);
        entityData.set(THUNDER_GROUND_MODE, 0);
        entityData.set(THUNDER_ACTION_PHASE, 0);
        thunderMeteorStrikes.clear();
        thunderProjectileStrikes.clear();
        if (level() instanceof ServerLevel serverLevel) restoreThunderRealityZones(serverLevel);
        thunderDelayedBursts.clear();
        thunderLockedActionPosition = Vec3.ZERO;
        setTarget(null);
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        entityData.set(GROUND_SPRINTING, false);
        entityData.set(CRYSTAL_GROUND_TECHNIQUE, 0);
        crystalGroundWaves.clear();
        crystalAftershockTicks = 0;
        crystalAftershockStage = 0;
        crystalAftershockOrigin = Vec3.ZERO;
        clearCrystalCharge(false);
        clearAction();
        return true;
    }

    public boolean beginTakeoff() {
        DragonBossState state = bossState();
        if (!isAlive() || state != DragonBossState.GROUND) return false;
        takeoffOriginY = getY();
        clearCrystalCharge(false);
        entityData.set(CRYSTAL_GROUND_TECHNIQUE, 0);
        transitionTo(DragonBossState.TAKEOFF);
        setNoGravity(true);
        level().playSound(null, getX(), getY(), getZ(), DragonBossSounds.WING_FLAP_DOWN,
            SoundSource.HOSTILE, 2.7f, dragonKind == DragonKind.THUNDER ? 1.06f : 0.92f);
        if (dragonKind == DragonKind.CRYSTAL) {
            level().playSound(null, getX(), getY(), getZ(), DragonBossSounds.CRYSTAL_WING_FLAP,
                SoundSource.HOSTILE, 0.78f, 0.96f);
        }
        return true;
    }

    public boolean beginLanding() {
        if (!bossState().airborne() || bossState() == DragonBossState.LANDING) return false;
        transitionTo(DragonBossState.LANDING);
        return true;
    }

    public boolean beginDive(LivingEntity target) {
        if (bossState() != DragonBossState.FLYING || target == null || hasActiveAction()) return false;
        diveTarget = target.position();
        transitionTo(DragonBossState.DIVING);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.DIVE, 40, 1.15f);
        if (dragonKind == DragonKind.CRYSTAL && level() instanceof ServerLevel serverLevel) {
            // Additional SFX layer only; base dive/VFX audio remains authoritative.
            serverLevel.playSound(null, getX(), getY(), getZ(), DragonBossSounds.CRYSTAL_ROAR,
                SoundSource.HOSTILE, 0.95f, 0.82f);
            serverLevel.playSound(null, getX(), getY(), getZ(), DragonBossSounds.CRYSTAL_SKY_WARNING,
                SoundSource.HOSTILE, 0.68f, 1.06f);
        }
        return true;
    }

    private boolean canStartAction() {
        return !entityData.get(ACTION_ACTIVE);
    }

    private void beginAction(PendingAction action, int ticks, LivingEntity target) {
        actionAnimationTicks = Math.max(1, ticks);
        pendingAction = action;
        pendingActionAge = 0;
        pendingTargetId = target == null ? -1 : target.getId();
        pendingActionAirborne = bossState().airborne();
        crystalConcurrentEventsThisAction = 0;
        crystalConcurrentAttackCooldown = 16;
        crystalPatternCenter = Vec3.ZERO;
        crystalPatternAngle = 0.0;
        crystalPatternVariant = 0;
        entityData.set(ACTION_ACTIVE, true);
        if (dragonKind == DragonKind.THUNDER) {
            thunderConcurrentEventsThisAction = 0;
            thunderConcurrentCooldown = 18;
            entityData.set(THUNDER_ACTION_PHASE, action == PendingAction.BREATH ? 1 :
                action == PendingAction.PROJECTILE ? (pendingActionAirborne ? 5 : 4) : 0);
        }
        if (dragonKind == DragonKind.CRYSTAL && level() instanceof ServerLevel serverLevel) {
            playCrystalAttackStartAudio(serverLevel, action);
        }
    }

    /**
     * R63 attack sound director. Every Crystal raid technique gets a short, spatial cue before
     * damage starts. Similar mechanics intentionally share a timbre so players can learn them:
     * sky attacks = wind, arena telegraphs = warning/echo, physical pressure = roar/charge.
     */
    private void playCrystalAttackStartAudio(ServerLevel level, PendingAction action) {
        // R65: user SFX are an additive cue layer. Existing Bedrock attack/projectile/step audio
        // stays untouched and louder; these cues are deliberately capped around volume 1.2.
        SoundEvent cue;
        float volume;
        float pitch;
        switch (action) {
            case CRYSTAL_BARRAGE -> { cue = DragonBossSounds.CRYSTAL_ROAR; volume = 1.00f; pitch = 0.86f; }
            case CRYSTAL_REPULSION -> { cue = DragonBossSounds.CRYSTAL_ROAR; volume = 0.92f; pitch = 0.72f; }
            case CRYSTAL_METEOR_STORM -> { cue = DragonBossSounds.CRYSTAL_SKY_WARNING; volume = 0.86f; pitch = 0.84f; }
            case CRYSTAL_CROSSFIRE -> { cue = DragonBossSounds.CRYSTAL_ECHO; volume = 0.62f; pitch = 0.96f; }
            case CRYSTAL_CARPET_BOMB -> { cue = DragonBossSounds.CRYSTAL_SKY_WARNING; volume = 0.72f; pitch = 0.92f; }
            case CRYSTAL_HUNTER_BURST -> { cue = DragonBossSounds.CRYSTAL_ROAR; volume = 0.78f; pitch = 1.02f; }
            case CRYSTAL_NOVA -> { cue = DragonBossSounds.CRYSTAL_CHARGE; volume = 0.82f; pitch = 0.82f; }
            case CRYSTAL_SPIRAL_STORM -> { cue = DragonBossSounds.CRYSTAL_ECHO; volume = 0.66f; pitch = 0.86f; }
            case CRYSTAL_SKYFALL_BARRAGE -> { cue = DragonBossSounds.CRYSTAL_SKY_WARNING; volume = 0.92f; pitch = 0.78f; }
            case CRYSTAL_SAFE_ZONE_COLLAPSE -> { cue = DragonBossSounds.CRYSTAL_WARNING; volume = 0.72f; pitch = 1.06f; }
            case CRYSTAL_SECTOR_COLLAPSE -> { cue = DragonBossSounds.CRYSTAL_WARNING; volume = 0.68f; pitch = 0.96f; }
            case CRYSTAL_CLOSING_RING -> { cue = DragonBossSounds.CRYSTAL_CHARGE; volume = 0.72f; pitch = 0.88f; }
            case CRYSTAL_FAULT_LINES -> { cue = DragonBossSounds.CRYSTAL_ECHO; volume = 0.68f; pitch = 0.76f; }
            case CRYSTAL_ROTATING_CROSS -> { cue = DragonBossSounds.CRYSTAL_WARNING; volume = 0.66f; pitch = 1.00f; }
            case CRYSTAL_MOVING_WALL -> { cue = DragonBossSounds.CRYSTAL_SKY_WARNING; volume = 0.64f; pitch = 0.96f; }
            case CRYSTAL_GRID_EXECUTION -> { cue = DragonBossSounds.CRYSTAL_ECHO; volume = 0.68f; pitch = 0.90f; }
            case CRYSTAL_MINES -> { cue = DragonBossSounds.CRYSTAL_WARNING; volume = 0.62f; pitch = 1.10f; }
            case CRYSTAL_CATACLYSM -> { cue = DragonBossSounds.CRYSTAL_ROAR; volume = 1.18f; pitch = 0.62f; }
            case PROJECTILE -> { cue = DragonBossSounds.CRYSTAL_ECHO; volume = 0.55f; pitch = 1.02f; }
            case BREATH -> { cue = DragonBossSounds.CRYSTAL_CHARGE; volume = 0.62f; pitch = 0.94f; }
            case BITE, SPECIAL -> { cue = DragonBossSounds.CRYSTAL_ROAR; volume = 0.64f; pitch = 0.96f; }
            case NONE -> { return; }
            default -> { return; }
        }
        level.playSound(null, getX(), getY(), getZ(), cue, SoundSource.HOSTILE, volume, pitch);
        if (action == PendingAction.CRYSTAL_CATACLYSM) {
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.CRYSTAL_CHARGE,
                SoundSource.HOSTILE, 0.74f, 0.68f);
        }
    }

    private void clearAction() {
        actionAnimationTicks = 0;
        pendingAction = PendingAction.NONE;
        pendingActionAge = 0;
        pendingTargetId = -1;
        pendingActionAirborne = false;
        // R77: already-telegraphed concurrent strikes are independent hazards and are allowed
        // to resolve after the primary animation finishes.
        crystalPatternCenter = Vec3.ZERO;
        entityData.set(ACTION_ACTIVE, false);
        if (dragonKind == DragonKind.THUNDER) {
            entityData.set(THUNDER_ACTION_PHASE, 0);
            thunderLockedActionPosition = Vec3.ZERO;
            thunderScriptedTechnique = 0;
            thunderDashDirection = Vec3.ZERO;
            thunderConcurrentEventsThisAction = 0;
        }
    }

    private LivingEntity pendingTarget(ServerLevel level) {
        if (pendingTargetId < 0) return null;
        Entity entity = level.getEntity(pendingTargetId);
        return entity instanceof LivingEntity living && validTarget(living) ? living : null;
    }

    /**
     * Server-side timeline matching the authored keyframe timing. Animation triggers are cosmetic;
     * hit/VFX release is delayed to the mouth/tail motion instead of happening on frame zero.
     */
    private void tickActionTimeline(ServerLevel level) {
        LivingEntity target = pendingTarget(level);
        switch (pendingAction) {
            case BREATH -> {
                if (pendingActionAge == 26) {
                    if (dragonKind == DragonKind.THUNDER) {
                        playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_BEAM_HOLD, 2.15f, 1.03f);
                    } else {
                        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_HOLD,
                            SoundSource.HOSTILE, 2.15f, 0.93f);
                    }
                    if (dragonKind == DragonKind.THUNDER) entityData.set(THUNDER_ACTION_PHASE, 2);
                }
                if (dragonKind == DragonKind.THUNDER && pendingActionAge == 147) entityData.set(THUNDER_ACTION_PHASE, 3);
                if (pendingActionAge >= 26 && pendingActionAge <= 146 && pendingActionAge % (dragonKind == DragonKind.THUNDER ? 3 : 4) == 2) {
                    if (dragonKind == DragonKind.THUNDER) renderThunderMultiBeam(level, pendingActionAge % 12 == 2);
                    else if (target != null) renderBreathBeam(level, target, pendingActionAge == 30);
                }
            }
            case PROJECTILE -> {
                if (dragonKind == DragonKind.CRYSTAL && pendingActionAirborne) {
                    // R54: a single 0.9583s authored cast. fly_idle remains the base animation;
                    // attack_projectile_fly owns the valid neck0/head0/jaw channels for one shot.
                    if (pendingActionAge == 10 && target != null) releaseProjectileAttack(level, target);
                } else if (pendingActionAge == 10 && target != null) {
                    releaseProjectileAttack(level, target);
                }
            }
            case BITE -> {
                if (pendingActionAge == 13 && target != null) releaseBite(level, target);
            }
            case SPECIAL -> {
                int impactTick = dragonKind == DragonKind.THUNDER ? 15 : 10;
                if (pendingActionAge == impactTick) releaseSpecial(level);
            }
            case THUNDER_MULTISHOT -> {
                if (pendingActionAge == 9 || pendingActionAge == 20 || pendingActionAge == 31) {
                    releaseThunderMultishotWave(level, pendingActionAge / 10);
                }
            }
            case THUNDER_RAGE_BARRAGE -> tickThunderRageBarrage(level);
            case THUNDER_REALITY_LIFT -> {
                if (pendingActionAge == 16) entityData.set(THUNDER_ACTION_PHASE, 2);
                if (pendingActionAge == 94) entityData.set(THUNDER_ACTION_PHASE, 3);
            }
            case THUNDER_SKY_RAIN -> {
                if (pendingActionAge == 14) entityData.set(THUNDER_ACTION_PHASE, 2);
                if (pendingActionAge == 18 || pendingActionAge == 38 || pendingActionAge == 58) {
                    releaseThunderSkyRainWave(level, pendingActionAge / 20);
                }
                if (pendingActionAge == 72) entityData.set(THUNDER_ACTION_PHASE, 3);
            }
            case THUNDER_REALITY_CROWN -> {
                if (pendingActionAge == 14) entityData.set(THUNDER_ACTION_PHASE, 2);
                if (pendingActionAge == 74) entityData.set(THUNDER_ACTION_PHASE, 3);
            }
            case THUNDER_SCRIPTED -> tickThunderScriptedTechnique(level);
            case CRYSTAL_BARRAGE -> tickCrystalBarrageTimeline(level);
            case CRYSTAL_REPULSION -> {
                if (pendingActionAge == 20) releaseCrystalRepulsion(level);
            }
            case CRYSTAL_METEOR_STORM -> tickCrystalMeteorStormTimeline(level);
            case CRYSTAL_CROSSFIRE -> tickCrystalCrossfireTimeline(level);
            case CRYSTAL_CARPET_BOMB -> tickCrystalCarpetBombTimeline(level);
            case CRYSTAL_HUNTER_BURST -> tickCrystalHunterBurstTimeline(level, target);
            case CRYSTAL_NOVA -> tickCrystalNovaTimeline(level);
            case CRYSTAL_SPIRAL_STORM -> tickCrystalSpiralStormTimeline(level);
            case CRYSTAL_SKYFALL_BARRAGE -> tickCrystalSkyfallBarrageTimeline(level);
            case CRYSTAL_SAFE_ZONE_COLLAPSE -> tickCrystalSafeZoneCollapseTimeline(level);
            case CRYSTAL_SECTOR_COLLAPSE -> tickCrystalSectorCollapseTimeline(level);
            case CRYSTAL_CLOSING_RING -> tickCrystalClosingRingTimeline(level);
            case CRYSTAL_FAULT_LINES -> tickCrystalFaultLinesTimeline(level);
            case CRYSTAL_ROTATING_CROSS -> tickCrystalRotatingCrossTimeline(level);
            case CRYSTAL_MOVING_WALL -> tickCrystalMovingWallTimeline(level);
            case CRYSTAL_GRID_EXECUTION -> tickCrystalGridExecutionTimeline(level);
            case CRYSTAL_MINES -> tickCrystalMinesTimeline(level);
            case CRYSTAL_CATACLYSM -> tickCrystalCataclysmTimeline(level);
            case NONE -> { }
        }
    }

    /**
     * Breath is an upper-body/head overlay. The authored flight/walk controller keeps running, so
     * the wings continue flapping while neck0/neck1/head0/jaw perform the Bedrock attack.
     */
    private boolean performBreath(ServerLevel level, LivingEntity target) {
        DragonBossState state = bossState();
        if (state == DragonBossState.SLEEPING || state == DragonBossState.WAKING || target == null || !canStartAction()) return false;
        if (dragonKind == DragonKind.THUNDER && state != DragonBossState.FLYING) return false;
        setTarget(target);
        beginAction(PendingAction.BREATH, 172, target); // ~8.6s: start + 6s hold + stop.
        if (dragonKind != DragonKind.THUNDER) triggerAnim("action", "breath");
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.BREATH, 172, 1.05f);
        face(target.position());
        if (dragonKind == DragonKind.THUNDER) {
            playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_CHARGE, 2.45f, 1.04f);
        } else {
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_START, SoundSource.HOSTILE, 2.45f, 0.94f);
        }
        attackCooldown = Math.max(attackCooldown, 190);
        return true;
    }

    /** Visual beam follows the living target during the authored hold. Gameplay damage occurs once. */
    private void renderBreathBeam(ServerLevel level, LivingEntity target, boolean damageFrame) {
        Vec3 start = position().add(0.0, getBbHeight() * 0.75, 0.0);
        Vec3 direction = target.getEyePosition().subtract(start).normalize();
        for (int i = 2; i <= 24; i++) {
            Vec3 p = start.add(direction.scale(i));
            if (dragonKind == DragonKind.CRYSTAL) {
                // Custom BossMystrix particles only: no vanilla End Rod/Dragon Breath leakage.
                if ((i & 1) == 0) sendEncodedParticle(level, ModParticles.HYDRA_SPARK, p.x, p.y, p.z, 0.30, 0.0, 0.0);
                if (i % 5 == 0) sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, p.x, p.y, p.z, 0.38, 0.0, 0.0);
            }
        }
        if (!damageFrame) return;

        AABB cone = new AABB(start, start.add(direction.scale(26.0))).inflate(3.0);
        for (Player player : level.getEntitiesOfClass(Player.class, cone,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 to = player.getEyePosition().subtract(start);
            if (to.lengthSqr() <= 26.0 * 26.0 && to.normalize().dot(direction) > 0.90) {
                player.hurt(level.damageSources().mobAttack(this), (float) (liveAttackDamage() * 0.72));
            }
        }
    }

    private boolean performProjectile(ServerLevel level, LivingEntity target) {
        DragonBossState state = bossState();
        if (state == DragonBossState.SLEEPING || state == DragonBossState.WAKING || target == null || !canStartAction()) return false;
        // Crystal projectile is intentionally aerial-only. Thunder has authored variants only for
        // stable ground and stable flight, so do not start it during takeoff/landing/dive.
        if (dragonKind == DragonKind.CRYSTAL && state != DragonBossState.FLYING) return false;
        if (dragonKind == DragonKind.THUNDER && state != DragonBossState.GROUND && state != DragonBossState.FLYING) return false;
        setTarget(target);
        boolean crystalAirProjectile = dragonKind == DragonKind.CRYSTAL;
        beginAction(PendingAction.PROJECTILE, crystalAirProjectile ? 20 : 22, target);
        if (dragonKind == DragonKind.CRYSTAL) triggerAnim("action", "projectile_fly");
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.PROJECTILE, crystalAirProjectile ? 20 : 22, 0.92f);
        face(target.position());
        attackCooldown = Math.max(attackCooldown, dragonKind == DragonKind.THUNDER ? 58 : 72);
        return true;
    }

    private void releaseProjectileAttack(ServerLevel level, LivingEntity target) {
        if (dragonKind == DragonKind.THUNDER) {
            playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_PROJECTILE, 2.2f, 1.06f);
        } else {
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.PROJECTILE, SoundSource.HOSTILE, 2.2f, 0.94f);
        }

        if (dragonKind == DragonKind.CRYSTAL && isCrystalMultiTargetEnabled()) {
            int maxTargets = Mth.clamp(3 + countCombatPlayers(level) / 12, 3, 9);
            List<ServerPlayer> targets = crystalSelectedTargets(level, maxTargets);
            if (targets.isEmpty() && target != null) releaseProjectileBeam(level, target, 1.0f);
            else for (ServerPlayer selected : targets) releaseProjectileBeam(level, selected, targets.size() > 1 ? 0.78f : 1.0f);
            return;
        }
        if (dragonKind == DragonKind.THUNDER) {
            List<ServerPlayer> targets = crystalSelectedTargets(level, Math.min(5, Math.max(3, countCombatPlayers(level))));
            if (targets.isEmpty()) {
                releaseProjectileBeam(level, target, 1.0f);
            } else {
                int index = 0;
                for (ServerPlayer selected : targets) {
                    releaseProjectileBeam(level, selected, index++ == 0 ? 0.82f : 0.64f);
                }
            }
            return;
        }
        releaseProjectileBeam(level, target, 1.0f);
    }

    private void releaseProjectileBeam(ServerLevel level, LivingEntity target, float damageScale) {
        if (target == null || !validTarget(target)) return;
        Vec3 from = position().add(0.0, getBbHeight() * 0.8, 0.0);
        Vec3 to = target.getEyePosition();
        Vec3 delta = to.subtract(from);
        int steps = Math.max(6, (int) Math.ceil(delta.length() * 1.5));
        for (int i = 0; i <= steps; i++) {
            Vec3 p = from.add(delta.scale(i / (double) steps));
            if (dragonKind == DragonKind.CRYSTAL) {
                if ((i & 1) == 0) sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, p.x, p.y, p.z, 0.52, 0.0, 0.0);
                if (i % 3 == 0) sendEncodedParticle(level, ModParticles.HYDRA_SPARK, p.x, p.y, p.z, 0.34, 0.0, 0.0);
            } else {
                // Thunder is rendered client-side as a shader-lit ribbon; no particle sprites.
            }
        }
        if (dragonKind == DragonKind.THUNDER) {
            // Render a real travelling energy projectile and resolve damage when the visual reaches
            // the predicted endpoint. This keeps gameplay timing aligned with projectile_fly.
            Vec3 predicted = to.add(target.getDeltaMovement().scale(4.0));
            int travelTicks = 8;
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.PROJECTILE, from, predicted,
                travelTicks, 1.20f, random.nextInt());
            thunderProjectileStrikes.add(new ThunderProjectileStrike(
                predicted, level.getGameTime() + travelTicks, 0.88f * damageScale));
            return;
        }

        target.hurt(level.damageSources().mobAttack(this),
            (float) (liveAttackDamage() * 0.88 * damageScale));
    }

    /** Signature raid attack: several physical projectile waves, scaled by nearby players. */
    private boolean performCrystalBarrage(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        if (countCombatPlayers(level) <= 0) return false;
        beginAction(PendingAction.CRYSTAL_BARRAGE, 176, chooseTarget(level));
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.BARRAGE_CHARGE, 32, 1.65f);
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_START,
            SoundSource.HOSTILE, 3.4f, 0.68f);
        attackCooldown = Math.max(attackCooldown, 300);
        return true;
    }

    private void tickCrystalBarrageTimeline(ServerLevel level) {
        // Six readable volleys. The final one is intentionally oversized.
        int[] volleyTicks = {30, 54, 78, 102, 126, 150};
        for (int i = 0; i < volleyTicks.length; i++) {
            if (pendingActionAge != volleyTicks[i]) continue;
            boolean finale = i == volleyTicks.length - 1;
            triggerAnim("action", "projectile_fly");
            spawnCrystalBarrageVolley(level, i, finale);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.BARRAGE_VOLLEY,
                finale ? 18 : 12, finale ? 2.30f : 1.62f);
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.PROJECTILE,
                SoundSource.HOSTILE, finale ? 3.6f : 2.8f, finale ? 0.62f : 0.78f);
            break;
        }
    }

    private void spawnCrystalBarrageVolley(ServerLevel level, int volleyIndex, boolean finale) {
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.getAbilities().instabuild) continue;
            if (player.distanceToSqr(this) <= configuredTargetRange * configuredTargetRange) players.add(player);
        }
        if (players.isEmpty()) return;

        int playerCount = players.size();
        int count = Mth.clamp(10 + (int)Math.ceil(playerCount * 0.28), 12, 34);
        if (finale) count = Math.min(46, count + 12);
        Vec3 mouth = position().add(0.0, getBbHeight() * 0.76, 0.0)
            .add(getLookAngle().normalize().scale(2.2));

        for (int i = 0; i < count; i++) {
            ServerPlayer target;
            if (isCrystalMultiTargetEnabled()) {
                target = players.get((i * 7 + volleyIndex * 11 + random.nextInt(players.size())) % players.size());
            } else if (getTarget() instanceof ServerPlayer locked && players.contains(locked)) {
                target = locked;
            } else {
                target = players.get(0);
            }
            double roll = random.nextDouble();
            int variant = roll < (finale ? 0.10 : 0.05) ? CrystalBarrageOrbEntity.OVERCHARGED
                : roll < (finale ? 0.42 : 0.30) ? CrystalBarrageOrbEntity.HEAVY
                : CrystalBarrageOrbEntity.NORMAL;

            Vec3 predicted = target.position().add(target.getDeltaMovement().scale(7.0 + random.nextDouble() * 8.0));
            predicted = predicted.add((random.nextDouble() - 0.5) * 4.8, 0.8 + random.nextDouble() * 1.0,
                (random.nextDouble() - 0.5) * 4.8);

            boolean skyfall = (i % 5) < 2; // 40% falls from above: reads as a true projectile rain.
            Vec3 spawn;
            if (skyfall) {
                spawn = predicted.add((random.nextDouble() - 0.5) * 13.0,
                    24.0 + random.nextDouble() * 15.0,
                    (random.nextDouble() - 0.5) * 13.0);
            } else {
                spawn = mouth.add((random.nextDouble() - 0.5) * 4.2,
                    (random.nextDouble() - 0.5) * 2.4,
                    (random.nextDouble() - 0.5) * 4.2);
            }
            Vec3 direction = predicted.subtract(spawn);
            if (direction.lengthSqr() < 1.0e-5) continue;
            double speed = variant == CrystalBarrageOrbEntity.OVERCHARGED ? 1.32
                : variant == CrystalBarrageOrbEntity.HEAVY ? 1.48 : 1.68;
            CrystalBarrageOrbEntity orb = new CrystalBarrageOrbEntity(level, this, direction, variant, speed);
            orb.setPos(spawn.x, spawn.y, spawn.z);
            level.addFreshEntity(orb);
        }
    }

    /** R58: sky-only raid storm. All projectiles fall from above instead of being mouth-fired. */
    private boolean performCrystalMeteorStorm(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        if (countCombatPlayers(level) <= 0) return false;
        beginAction(PendingAction.CRYSTAL_METEOR_STORM, 148, chooseTarget(level));
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.METEOR_STORM, 34, 1.82f);
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_START, SoundSource.HOSTILE, 3.6f, 0.58f);
        attackCooldown = Math.max(attackCooldown, 260);
        return true;
    }

    private void tickCrystalMeteorStormTimeline(ServerLevel level) {
        int[] ticks = {24, 44, 64, 84, 104, 124};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge != ticks[i]) continue;
            boolean finale = i == ticks.length - 1;
            triggerAnim("action", "projectile_fly");
            spawnCrystalMeteorWave(level, i, finale);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.METEOR_STORM, finale ? 20 : 13, finale ? 2.35f : 1.62f);
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.PROJECTILE,
                SoundSource.HOSTILE, finale ? 3.8f : 2.7f, finale ? 0.54f : 0.70f);
            break;
        }
    }

    private void spawnCrystalMeteorWave(ServerLevel level, int wave, boolean finale) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        int count = Mth.clamp(8 + (int)Math.ceil(players.size() * 0.22), 10, 27);
        if (finale) count = Math.min(38, count + 11);
        for (int i = 0; i < count; i++) {
            ServerPlayer target = players.get((i * 5 + wave * 7 + random.nextInt(players.size())) % players.size());
            Vec3 predicted = target.position().add(target.getDeltaMovement().scale(8.0 + random.nextDouble() * 10.0));
            predicted = predicted.add((random.nextDouble() - 0.5) * 6.5, 0.35,
                (random.nextDouble() - 0.5) * 6.5);
            Vec3 spawn = predicted.add((random.nextDouble() - 0.5) * 9.0,
                29.0 + random.nextDouble() * 18.0,
                (random.nextDouble() - 0.5) * 9.0);
            double roll = random.nextDouble();
            int variant = roll < (finale ? 0.14 : 0.06) ? CrystalBarrageOrbEntity.OVERCHARGED
                : roll < (finale ? 0.48 : 0.34) ? CrystalBarrageOrbEntity.HEAVY
                : CrystalBarrageOrbEntity.NORMAL;
            spawnCrystalOrb(level, spawn, predicted, variant,
                variant == CrystalBarrageOrbEntity.OVERCHARGED ? 1.46 : variant == CrystalBarrageOrbEntity.HEAVY ? 1.66 : 1.88);
        }
    }

    /** R58: converging cardinal/diagonal volleys force the raid to read more than one direction. */
    private boolean performCrystalCrossfire(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        LivingEntity target = chooseTarget(level);
        if (target == null) return false;
        beginAction(PendingAction.CRYSTAL_CROSSFIRE, 112, target);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CROSSFIRE, 28, 1.68f);
        attackCooldown = Math.max(attackCooldown, 220);
        return true;
    }

    private void tickCrystalCrossfireTimeline(ServerLevel level) {
        int[] ticks = {24, 46, 68, 90};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge != ticks[i]) continue;
            triggerAnim("action", "projectile_fly");
            spawnCrystalCrossfire(level, i, i == ticks.length - 1);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CROSSFIRE, 14, i == ticks.length - 1 ? 2.15f : 1.58f);
            break;
        }
    }

    private void spawnCrystalCrossfire(ServerLevel level, int pulse, boolean finale) {
        LivingEntity target = pendingTarget(level);
        if (target == null) target = chooseTarget(level);
        if (target == null) return;
        Vec3 center = target.position().add(target.getDeltaMovement().scale(7.0));
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(center.x), Mth.floor(center.z));
        center = new Vec3(center.x, groundY + 1.0, center.z);
        int arms = finale ? 8 : 4;
        for (int arm = 0; arm < arms; arm++) {
            double angle = Math.PI * 2.0 * arm / arms + pulse * 0.20;
            Vec3 dir = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
            Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
            for (int lane = -1; lane <= 1; lane++) {
                Vec3 impact = center.add(side.scale(lane * 4.2));
                Vec3 spawn = center.add(dir.scale(27.0 + random.nextDouble() * 5.0))
                    .add(side.scale(lane * 4.2)).add(0.0, 9.0 + random.nextDouble() * 5.0, 0.0);
                int variant = finale && lane == 0 && (arm & 1) == 0
                    ? CrystalBarrageOrbEntity.HEAVY : CrystalBarrageOrbEntity.NORMAL;
                spawnCrystalOrb(level, spawn, impact, variant, variant == CrystalBarrageOrbEntity.HEAVY ? 1.62 : 1.86);
            }
        }
    }

    /** R58: repeated parallel strips across the densest group; the line follows player motion. */
    private boolean performCrystalCarpetBomb(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        LivingEntity target = chooseTarget(level);
        if (target == null) return false;
        beginAction(PendingAction.CRYSTAL_CARPET_BOMB, 126, target);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CARPET_BOMB, 30, 1.58f);
        attackCooldown = Math.max(attackCooldown, 230);
        return true;
    }

    private void tickCrystalCarpetBombTimeline(ServerLevel level) {
        int[] ticks = {24, 38, 52, 66, 80, 94, 108};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge != ticks[i]) continue;
            if ((i & 1) == 0) triggerAnim("action", "projectile_fly");
            spawnCrystalCarpetStrip(level, i, i == ticks.length - 1);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CARPET_BOMB, 11, i == ticks.length - 1 ? 2.05f : 1.40f);
            break;
        }
    }

    private void spawnCrystalCarpetStrip(ServerLevel level, int pulse, boolean finale) {
        LivingEntity target = pendingTarget(level);
        if (target == null) target = chooseTarget(level);
        if (target == null) return;
        Vec3 move = target.getDeltaMovement().multiply(1.0, 0.0, 1.0);
        Vec3 dir = move.lengthSqr() > 0.015 ? move.normalize() : getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
        if (dir.lengthSqr() < 1.0e-5) dir = new Vec3(0.0, 0.0, 1.0);
        Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
        Vec3 center = target.position().add(move.scale(10.0)).add(side.scale((pulse - 3) * 1.8));
        int bombs = finale ? 9 : 7;
        for (int i = 0; i < bombs; i++) {
            double along = (i - (bombs - 1) * 0.5) * 5.2;
            Vec3 impact = center.add(dir.scale(along)).add(side.scale((random.nextDouble() - 0.5) * 4.0));
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(impact.x), Mth.floor(impact.z));
            impact = new Vec3(impact.x, groundY + 0.4, impact.z);
            Vec3 spawn = impact.add((random.nextDouble() - 0.5) * 4.0, 25.0 + random.nextDouble() * 11.0,
                (random.nextDouble() - 0.5) * 4.0);
            int variant = finale && i % 4 == 0 ? CrystalBarrageOrbEntity.HEAVY
                : (i + pulse) % 5 == 0 ? CrystalBarrageOrbEntity.HEAVY : CrystalBarrageOrbEntity.NORMAL;
            spawnCrystalOrb(level, spawn, impact, variant, variant == CrystalBarrageOrbEntity.HEAVY ? 1.58 : 1.82);
        }
    }

    /** R58: punishes isolated players with a short predictive heavy burst. */
    private boolean performCrystalHunterBurst(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        ServerPlayer target = chooseIsolatedTarget(level);
        if (target == null) return false;
        setTarget(target);
        beginAction(PendingAction.CRYSTAL_HUNTER_BURST, 84, target);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.HUNTER_BURST, 24, 1.52f);
        attackCooldown = Math.max(attackCooldown, 185);
        return true;
    }

    private void tickCrystalHunterBurstTimeline(ServerLevel level, LivingEntity target) {
        int[] ticks = {16, 26, 36, 46, 56, 66};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge != ticks[i] || target == null) continue;
            if (i % 2 == 0) triggerAnim("action", "projectile_fly");
            spawnCrystalHunterShot(level, target, i, i == ticks.length - 1);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.HUNTER_BURST, 9, i == ticks.length - 1 ? 2.12f : 1.48f);
            break;
        }
    }

    private void spawnCrystalHunterShot(ServerLevel level, LivingEntity target, int shot, boolean finale) {
        List<? extends LivingEntity> targets;
        if (isCrystalMultiTargetEnabled()) {
            List<ServerPlayer> selected = crystalSelectedTargets(level, finale ? 5 : 3);
            targets = selected.isEmpty() ? List.of(target) : selected;
        } else {
            targets = List.of(target);
        }
        Vec3 mouth = position().add(0.0, getBbHeight() * 0.76, 0.0).add(getLookAngle().normalize().scale(2.2));
        int targetIndex = 0;
        for (LivingEntity selectedTarget : targets) {
            if (selectedTarget == null || !validTarget(selectedTarget)) continue;
            Vec3 predicted = selectedTarget.position().add(selectedTarget.getDeltaMovement().scale(10.0 + shot * 1.4)).add(0.0, 1.0, 0.0);
            int projectiles = isCrystalMultiTargetEnabled() ? (finale ? 2 : 1) : (finale ? 3 : 2);
            for (int i = 0; i < projectiles; i++) {
                Vec3 spawn = mouth.add((random.nextDouble() - 0.5) * 2.8,
                    (random.nextDouble() - 0.5) * 1.6, (random.nextDouble() - 0.5) * 2.8);
                Vec3 aim = predicted.add((random.nextDouble() - 0.5) * 1.35, (random.nextDouble() - 0.5) * 1.0,
                    (random.nextDouble() - 0.5) * 1.35);
                int variant = finale && i == 0 && targetIndex == 0 ? CrystalBarrageOrbEntity.OVERCHARGED : CrystalBarrageOrbEntity.HEAVY;
                spawnCrystalOrb(level, spawn, aim, variant, variant == CrystalBarrageOrbEntity.OVERCHARGED ? 1.52 : 1.78);
            }
            targetIndex++;
        }
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.PROJECTILE, SoundSource.HOSTILE, 2.8f, finale ? 0.58f : 0.74f);
    }

    /** R58: expanding annular shockwaves. Standing still at one radius is unsafe. */
    private boolean performCrystalNova(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.GROUND || !canStartAction()) return false;
        clearCrystalCharge(false);
        entityData.set(CRYSTAL_GROUND_TECHNIQUE, 1);
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        beginAction(PendingAction.CRYSTAL_NOVA, 86, null);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CRYSTAL_NOVA, 30, 1.86f);
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_START, SoundSource.HOSTILE, 3.5f, 0.60f);
        attackCooldown = Math.max(attackCooldown, 190);
        return true;
    }

    private void tickCrystalNovaTimeline(ServerLevel level) {
        int[] ticks = {28, 36, 44, 52, 60, 68};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge != ticks[i]) continue;
            releaseCrystalNovaRing(level, i);
            break;
        }
    }

    private void releaseCrystalNovaRing(ServerLevel level, int ring) {
        double radius = 5.5 + ring * 4.0;
        if (ring == 0) spawnCrystalConstruct(level, position(), CrystalArenaConstructEntity.CLUSTER, 34);
        double y = getY() + 0.12;
        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, getX(), y, getZ(), radius * 1.10, 0.0, 0.0);
        int samples = 24 + ring * 4;
        for (int i = 0; i < samples; i++) {
            double a = Math.PI * 2.0 * i / samples;
            if ((i + ring) % 2 == 0) sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                getX() + Math.cos(a) * radius, y + 0.35, getZ() + Math.sin(a) * radius, 0.55 + ring * 0.05, 0.0, 0.0);
        }
        double inner = Math.max(0.0, radius - 2.4);
        double outer = radius + 2.4;
        AABB area = getBoundingBox().inflate(outer + 1.0, 4.0, outer + 1.0);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 flat = player.position().subtract(position()).multiply(1.0, 0.0, 1.0);
            double d = flat.length();
            if (d < inner || d > outer) continue;
            Vec3 away = d < 1.0e-4 ? new Vec3(0.0, 0.0, 1.0) : flat.scale(1.0 / d);
            player.hurt(level.damageSources().mobAttack(this), crystalScaledLegacyDamage(2.4 + ring * 0.35));
            double push = 1.05 + ring * 0.16;
            player.push(away.x * push, 0.12 + ring * 0.012, away.z * push);
            capCrystalPlayerLift(player, 0.18);
            player.hurtMarked = true;
        }
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CRYSTAL_NOVA, 10, 1.35f + ring * 0.14f);
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.STEP, SoundSource.HOSTILE, 2.8f + ring * 0.15f, 0.76f - ring * 0.035f);
    }

    /** R58: rotating radial projectile fan. It attacks space, not only current player positions. */
    private boolean performCrystalSpiralStorm(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.FLYING || !canStartAction()) return false;
        if (countCombatPlayers(level) <= 0) return false;
        beginAction(PendingAction.CRYSTAL_SPIRAL_STORM, 118, chooseTarget(level));
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SPIRAL_STORM, 28, 1.66f);
        attackCooldown = Math.max(attackCooldown, 215);
        return true;
    }

    private void tickCrystalSpiralStormTimeline(ServerLevel level) {
        int[] ticks = {24, 34, 44, 54, 64, 74, 84, 94};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge != ticks[i]) continue;
            if (i % 2 == 0) triggerAnim("action", "projectile_fly");
            spawnCrystalSpiralPulse(level, i, i == ticks.length - 1);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SPIRAL_STORM, 10, i == ticks.length - 1 ? 2.10f : 1.42f);
            break;
        }
    }

    private void spawnCrystalSpiralPulse(ServerLevel level, int pulse, boolean finale) {
        LivingEntity target = pendingTarget(level);
        Vec3 center = target != null ? target.position() : position().add(getLookAngle().scale(18.0));
        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(center.x), Mth.floor(center.z));
        center = new Vec3(center.x, groundY + 0.5, center.z);
        int rays = finale ? 12 : 8;
        Vec3 mouth = position().add(0.0, getBbHeight() * 0.70, 0.0);
        for (int i = 0; i < rays; i++) {
            double angle = pulse * 0.48 + Math.PI * 2.0 * i / rays;
            double radius = 12.0 + ((i + pulse) % 4) * 6.0;
            Vec3 impact = center.add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
            Vec3 spawn = mouth.add(Math.cos(angle + Math.PI * 0.5) * 4.2,
                (random.nextDouble() - 0.5) * 2.0,
                Math.sin(angle + Math.PI * 0.5) * 4.2);
            int variant = finale && i % 4 == 0 ? CrystalBarrageOrbEntity.HEAVY : CrystalBarrageOrbEntity.NORMAL;
            spawnCrystalOrb(level, spawn, impact, variant, variant == CrystalBarrageOrbEntity.HEAVY ? 1.60 : 1.90);
        }
    }

    /** Anti-stack burst: low raw damage, huge readable 360-degree separation. */
    private boolean performCrystalRepulsion(ServerLevel level) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.GROUND || !canStartAction()) return false;
        if (countPlayersNear(level, position(), 18.0) <= 0) return false;
        clearCrystalCharge(false);
        entityData.set(CRYSTAL_GROUND_TECHNIQUE, 1);
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        beginAction(PendingAction.CRYSTAL_REPULSION, 42, null);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.REPULSION, 28, 1.78f);
        attackCooldown = Math.max(attackCooldown, 130);
        return true;
    }

    private void releaseCrystalRepulsion(ServerLevel level) {
        double y = getY() + 0.15;
        spawnCrystalConstruct(level, new Vec3(getX(), getY(), getZ()), CrystalArenaConstructEntity.OVERCHARGED_CORE, 24);
        for (int ring = 0; ring < 3; ring++) {
            double scale = 7.0 + ring * 5.0;
            sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, getX(), y, getZ(), scale, 0.0, 0.0);
        }
        sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, getX(), y + 1.2, getZ(), 8.0, 0.0, 0.0);
        for (int i = 0; i < 42; i++) {
            double a = Math.PI * 2.0 * i / 42.0;
            sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                getX() + Math.cos(a) * (3.0 + random.nextDouble() * 6.0),
                y + 0.35 + random.nextDouble() * 2.0,
                getZ() + Math.sin(a) * (3.0 + random.nextDouble() * 6.0),
                0.72, 0.0, 0.0);
        }
        AABB area = getBoundingBox().inflate(20.0, 5.0, 20.0);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 away = player.position().subtract(position()).multiply(1.0, 0.0, 1.0);
            if (away.lengthSqr() < 1.0e-5) away = new Vec3(0.0, 0.0, 1.0);
            away = away.normalize();
            player.hurt(level.damageSources().mobAttack(this), crystalScaledLegacyDamage(3.0));
            player.push(away.x * 3.1, 0.16, away.z * 3.1);
            capCrystalPlayerLift(player, 0.20);
            player.hurtMarked = true;
        }
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.REPULSION, 18, 2.28f);
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.STEP, SoundSource.HOSTILE, 4.2f, 0.52f);
    }


    // ---------------------------------------------------------------------
    // R59 CRYSTAL ARENA DIRECTOR — 10 additional attacks (20 total kit)
    // ---------------------------------------------------------------------

    /** 11/20: combined mouth barrage + clearly telegraphed skyfall impacts. */
    private boolean performCrystalSkyfallBarrage(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_SKYFALL_BARRAGE, 146, chooseTarget(level));
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SKYFALL_BARRAGE, 34, 1.92f);
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_START, SoundSource.HOSTILE, 3.7f, 0.57f);
        attackCooldown = Math.max(attackCooldown, 275);
        return true;
    }

    private void tickCrystalSkyfallBarrageTimeline(ServerLevel level) {
        int[] ticks = {18, 38, 58, 78, 98, 118};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge != ticks[i]) continue;
            boolean finale = i == ticks.length - 1;
            triggerAnim("action", "projectile_fly");
            spawnTelegraphedSkyfallWave(level, DragonAttackVfxPayload.SKYFALL_BARRAGE, i, finale, true);
            // Mouth-fired pressure remains active while players read the floor.
            if ((i & 1) == 0) spawnCrystalBarrageVolley(level, i, finale);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SKYFALL_BARRAGE, finale ? 22 : 13, finale ? 2.45f : 1.68f);
            break;
        }
    }

    /** 12/20: almost the whole local arena is lethal except one unmistakable cyan safe circle. */
    private boolean performCrystalSafeZoneCollapse(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_SAFE_ZONE_COLLAPSE, 104, chooseTarget(level));
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE, 42, 1.72f);
        attackCooldown = Math.max(attackCooldown, 225);
        return true;
    }

    private void tickCrystalSafeZoneCollapseTimeline(ServerLevel level) {
        if (pendingActionAge == 14) {
            LivingEntity target = pendingTarget(level);
            Vec3 base = target != null ? target.position() : position();
            Vec3 lateral = new Vec3(-getLookAngle().z, 0.0, getLookAngle().x);
            if (lateral.lengthSqr() < 1.0e-5) lateral = new Vec3(1.0, 0.0, 0.0); else lateral = lateral.normalize();
            crystalPatternCenter = groundPoint(level, base.add(lateral.scale((random.nextDouble() - 0.5) * 14.0)));
            DragonVfxDispatcher.arena(this, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                CrystalArenaVfxPayload.SAFE, CrystalArenaVfxPayload.STYLE_SAFE,
                crystalPatternCenter, 11.5, 46, 1.45f);
            DragonVfxDispatcher.arena(this, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                CrystalArenaVfxPayload.WARNING, CrystalArenaVfxPayload.STYLE_OVERCHARGED,
                crystalPatternCenter, 44.0, 46, 0.72f);
            spawnCrystalConstruct(level, crystalPatternCenter, CrystalArenaConstructEntity.SAFE_BEACON, 50);
        }
        if (pendingActionAge == 60 && crystalPatternCenter != Vec3.ZERO) {
            resolveSafeZoneCollapse(level, crystalPatternCenter, 11.5, 48.0, 7.5f);
        }
    }

    /** 13/20: six large sectors around the raid collapse, then the pattern rotates. */
    private boolean performCrystalSectorCollapse(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_SECTOR_COLLAPSE, 122, chooseTarget(level));
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SECTOR_COLLAPSE, 32, 1.78f);
        attackCooldown = Math.max(attackCooldown, 235);
        return true;
    }

    private void tickCrystalSectorCollapseTimeline(ServerLevel level) {
        if (pendingActionAge == 14 || pendingActionAge == 66) {
            LivingEntity target = pendingTarget(level);
            if (crystalPatternCenter == Vec3.ZERO) crystalPatternCenter = groundPoint(level, target != null ? target.position() : position());
            double offset = pendingActionAge == 14 ? 0.0 : Math.PI / 6.0;
            for (int i = 0; i < 6; i++) {
                double a = offset + i * Math.PI / 3.0;
                Vec3 c = groundPoint(level, crystalPatternCenter.add(Math.cos(a) * 20.0, 0.0, Math.sin(a) * 20.0));
                queueCrystalStrike(level, DragonAttackVfxPayload.SECTOR_COLLAPSE, c, 8.2,
                    30, CrystalArenaVfxPayload.STYLE_DANGER, 6.2f, 1.35f);
            }
        }
    }

    /** 14/20: annular executions close from the arena edge toward the center. */
    private boolean performCrystalClosingRing(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_CLOSING_RING, 112, chooseTarget(level));
        crystalPatternCenter = groundPoint(level, chooseTarget(level) != null ? chooseTarget(level).position() : position());
        double[] rings = {34.0, 26.0, 18.0, 10.0};
        for (int i = 0; i < rings.length; i++) {
            DragonVfxDispatcher.arena(this, DragonAttackVfxPayload.CLOSING_RING,
                CrystalArenaVfxPayload.WARNING, CrystalArenaVfxPayload.STYLE_DANGER,
                crystalPatternCenter, rings[i], 36 + i * 16, 1.0f + i * 0.10f);
            // Four readable 3D anchors show which annulus is closing without filling the arena with entities.
            for (int marker = 0; marker < 4; marker++) {
                double a = marker * Math.PI / 2.0 + i * 0.22;
                Vec3 m = groundPoint(level, crystalPatternCenter.add(Math.cos(a) * rings[i], 0.0, Math.sin(a) * rings[i]));
                spawnCrystalConstruct(level, m, CrystalArenaConstructEntity.CLUSTER, 40 + i * 16);
            }
        }
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CLOSING_RING, 40, 1.86f);
        attackCooldown = Math.max(attackCooldown, 230);
        return true;
    }

    private void tickCrystalClosingRingTimeline(ServerLevel level) {
        int[] ticks = {36, 52, 68, 84};
        double[] radii = {34.0, 26.0, 18.0, 10.0};
        for (int i = 0; i < ticks.length; i++) {
            if (pendingActionAge == ticks[i] && crystalPatternCenter != Vec3.ZERO) {
                resolveCrystalAnnulus(level, DragonAttackVfxPayload.CLOSING_RING,
                    crystalPatternCenter, radii[i], 3.1, 4.5f + i * 0.55f, 1.0 + i * 0.16);
                return;
            }
        }
    }

    /** 15/20: two long telegraphed fault lines cut across the arena and erupt together. */
    private boolean performCrystalFaultLines(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_FAULT_LINES, 104, chooseTarget(level));
        crystalPatternCenter = groundPoint(level, chooseTarget(level) != null ? chooseTarget(level).position() : position());
        crystalPatternAngle = random.nextDouble() * Math.PI;
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.FAULT_LINES, 34, 1.78f);
        attackCooldown = Math.max(attackCooldown, 210);
        return true;
    }

    private void tickCrystalFaultLinesTimeline(ServerLevel level) {
        if (pendingActionAge != 14 || crystalPatternCenter == Vec3.ZERO) return;
        for (int line = 0; line < 2; line++) {
            double a = crystalPatternAngle + line * Math.PI / 2.0;
            Vec3 dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            for (int step = -7; step <= 7; step++) {
                Vec3 c = groundPoint(level, crystalPatternCenter.add(dir.scale(step * 5.0)));
                queueCrystalStrike(level, DragonAttackVfxPayload.FAULT_LINES, c, 3.25,
                    34, CrystalArenaVfxPayload.STYLE_LINE, 5.5f, 1.18f);
            }
        }
    }

    /** 16/20: a cross explodes, rotates 45 degrees, then explodes again. */
    private boolean performCrystalRotatingCross(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_ROTATING_CROSS, 126, chooseTarget(level));
        crystalPatternCenter = groundPoint(level, chooseTarget(level) != null ? chooseTarget(level).position() : position());
        crystalPatternAngle = random.nextDouble() * Math.PI * 0.25;
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.ROTATING_CROSS, 36, 1.84f);
        attackCooldown = Math.max(attackCooldown, 235);
        return true;
    }

    private void tickCrystalRotatingCrossTimeline(ServerLevel level) {
        if (pendingActionAge == 14) queueCrystalCrossPattern(level, crystalPatternCenter, crystalPatternAngle, 32);
        if (pendingActionAge == 68) queueCrystalCrossPattern(level, crystalPatternCenter, crystalPatternAngle + Math.PI / 4.0, 28);
    }

    /** 17/20: a telegraphed energy wall sweeps across the raid instead of targeting one player. */
    private boolean performCrystalMovingWall(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_MOVING_WALL, 132, chooseTarget(level));
        crystalPatternCenter = groundPoint(level, chooseTarget(level) != null ? chooseTarget(level).position() : position());
        crystalPatternAngle = random.nextDouble() * Math.PI;
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.MOVING_WALL, 42, 1.82f);
        attackCooldown = Math.max(attackCooldown, 235);
        return true;
    }

    private void tickCrystalMovingWallTimeline(ServerLevel level) {
        if (pendingActionAge < 14 || pendingActionAge > 94 || (pendingActionAge - 14) % 10 != 0) return;
        int phase = (pendingActionAge - 14) / 10;
        Vec3 normal = new Vec3(Math.cos(crystalPatternAngle), 0.0, Math.sin(crystalPatternAngle));
        Vec3 side = new Vec3(-normal.z, 0.0, normal.x);
        double offset = -28.0 + phase * 7.0;
        for (int lane = -5; lane <= 5; lane++) {
            Vec3 c = groundPoint(level, crystalPatternCenter.add(normal.scale(offset)).add(side.scale(lane * 5.0)));
            queueCrystalStrike(level, DragonAttackVfxPayload.MOVING_WALL, c, 3.25,
                16, CrystalArenaVfxPayload.STYLE_LINE, 4.4f, 1.05f);
        }
    }

    /** 18/20: checkerboard execution — one half flashes/explodes, then the inverse. */
    private boolean performCrystalGridExecution(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_GRID_EXECUTION, 126, chooseTarget(level));
        crystalPatternCenter = groundPoint(level, chooseTarget(level) != null ? chooseTarget(level).position() : position());
        crystalPatternVariant = random.nextBoolean() ? 0 : 1;
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.GRID_EXECUTION, 38, 1.90f);
        attackCooldown = Math.max(attackCooldown, 245);
        return true;
    }

    private void tickCrystalGridExecutionTimeline(ServerLevel level) {
        if (pendingActionAge == 14) queueCrystalGrid(level, crystalPatternCenter, crystalPatternVariant, 34);
        if (pendingActionAge == 66) queueCrystalGrid(level, crystalPatternCenter, 1 - crystalPatternVariant, 30);
    }

    /** 19/20: persistent-looking mines are readable rings with staggered detonation times. */
    private boolean performCrystalMines(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_MINES, 142, chooseTarget(level));
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CRYSTAL_MINES, 34, 1.70f);
        attackCooldown = Math.max(attackCooldown, 220);
        return true;
    }

    private void tickCrystalMinesTimeline(ServerLevel level) {
        if (pendingActionAge != 12) return;
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        int count = Mth.clamp(10 + players.size() / 5, 12, 26);
        for (int i = 0; i < count; i++) {
            ServerPlayer p = players.get((i * 7 + random.nextInt(players.size())) % players.size());
            Vec3 c = groundPoint(level, p.position().add((random.nextDouble() - 0.5) * 18.0, 0.0, (random.nextDouble() - 0.5) * 18.0));
            int delay = 30 + (i % 5) * 12 + random.nextInt(8);
            queueCrystalStrike(level, DragonAttackVfxPayload.CRYSTAL_MINES, c,
                (i % 7 == 0) ? 5.6 : 3.8, delay,
                i % 7 == 0 ? CrystalArenaVfxPayload.STYLE_OVERCHARGED : CrystalArenaVfxPayload.STYLE_MINE,
                i % 7 == 0 ? 7.2f : 4.8f, i % 7 == 0 ? 1.65f : 1.12f);
        }
    }

    /** 20/20: long-cooldown ultimate combining skyfall, zone reading, crossfire and final nova. */
    private boolean performCrystalCataclysm(ServerLevel level) {
        if (!canStartCrystalAirAttack(level)) return false;
        beginAction(PendingAction.CRYSTAL_CATACLYSM, 214, chooseTarget(level));
        LivingEntity target = pendingTarget(level);
        crystalPatternCenter = groundPoint(level, target != null ? target.position() : position());
        crystalPatternAngle = random.nextDouble() * Math.PI;
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CATACLYSM, 80, 2.40f);
        DragonVfxDispatcher.arena(this, DragonAttackVfxPayload.CATACLYSM,
            CrystalArenaVfxPayload.WARNING, CrystalArenaVfxPayload.STYLE_OVERCHARGED,
            crystalPatternCenter, 42.0, 80, 2.2f);
        spawnCrystalConstruct(level, crystalPatternCenter, CrystalArenaConstructEntity.OVERCHARGED_CORE, 86);
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_START, SoundSource.HOSTILE, 4.6f, 0.44f);
        attackCooldown = Math.max(attackCooldown, 420);
        return true;
    }

    private void tickCrystalCataclysmTimeline(ServerLevel level) {
        if (pendingActionAge == 22 || pendingActionAge == 48 || pendingActionAge == 76) {
            int wave = pendingActionAge / 22;
            triggerAnim("action", "projectile_fly");
            spawnTelegraphedSkyfallWave(level, DragonAttackVfxPayload.CATACLYSM, wave, pendingActionAge == 76, true);
        }
        if (pendingActionAge == 92) queueCrystalCrossPattern(level, crystalPatternCenter, crystalPatternAngle, 26);
        if (pendingActionAge == 118) queueCrystalGrid(level, crystalPatternCenter, random.nextBoolean() ? 0 : 1, 28);
        if (pendingActionAge == 150) {
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                Vec3 c = groundPoint(level, crystalPatternCenter.add(Math.cos(a) * 18.0, 0.0, Math.sin(a) * 18.0));
                queueCrystalStrike(level, DragonAttackVfxPayload.CATACLYSM, c, 7.0,
                    24, CrystalArenaVfxPayload.STYLE_OVERCHARGED, 8.5f, 1.90f);
            }
        }
        if (pendingActionAge == 184 && crystalPatternCenter != Vec3.ZERO) {
            resolveCrystalZone(level, DragonAttackVfxPayload.CATACLYSM, crystalPatternCenter,
                22.5, CrystalArenaVfxPayload.STYLE_OVERCHARGED, 10.0f, 2.35f);
            resolveCrystalAnnulus(level, DragonAttackVfxPayload.CATACLYSM, crystalPatternCenter,
                28.0, 4.0, 7.5f, 1.8);
        }
    }

    private boolean canStartCrystalAirAttack(ServerLevel level) {
        return dragonKind == DragonKind.CRYSTAL && bossState() == DragonBossState.FLYING
            && canStartAction() && countCombatPlayers(level) > 0;
    }

    private Vec3 groundPoint(ServerLevel level, Vec3 point) {
        // R99 extended-Y arenas: resolve the local floor relative to the requested point instead of
        // projecting every technique onto the vanilla heightmap. This keeps telegraphs/impacts on
        // platforms built above or below the ordinary world limits.
        double y = resolveExtendedSurfaceY(level, point.x, point.z, point.y + 2.0, 384.0);
        return new Vec3(point.x, y + 0.08, point.z);
    }

    /**
     * Finds a real collision surface under an arbitrary Y coordinate. The ray is intentionally
     * independent from min/max build height; modded/event worlds can provide blocks outside the
     * vanilla heightmap range. Heightmap is only a safe fallback when no local surface is hit.
     */
    private double resolveExtendedSurfaceY(ServerLevel level, double x, double z, double referenceY, double maxDrop) {
        double startY = referenceY + 2.0;
        double endY = referenceY - Math.max(16.0, maxDrop);
        Vec3 start = new Vec3(x, startY, z);
        Vec3 end = new Vec3(x, endY, z);
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() != HitResult.Type.MISS) return hit.getLocation().y;

        int fallback = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        return fallback;
    }

    /** Queue a readable warning now and authoritative radial detonation later. */
    private void queueCrystalStrike(ServerLevel level, int effect, Vec3 center, double radius,
                                    int delayTicks, int style, float damage, float push) {
        if (center == null || crystalArenaStrikes.size() >= MAX_CRYSTAL_ARENA_STRIKES) return;

        center = directCrystalStrikeTowardPlayers(level, center, delayTicks);
        radius *= CRYSTAL_ATTACK_RADIUS_SCALE;
        int fastDelay = Math.max(4, (int)Math.round(delayTicks * CRYSTAL_STRIKE_DELAY_SCALE));
        long impactGameTime = level.getGameTime() + fastDelay;

        CrystalArenaStrike strike = new CrystalArenaStrike(center, radius, impactGameTime, effect, style, damage, push);
        crystalArenaStrikes.add(strike);
        DragonVfxDispatcher.arena(this, effect, CrystalArenaVfxPayload.WARNING, style,
            center, radius, Math.max(4, fastDelay),
            style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 1.85f : 1.18f);
        spawnCrystalTelegraphConstruct(level, center, style, Math.max(4, fastDelay));
    }

    private void tickQueuedCrystalArenaStrikes(ServerLevel level) {
        long now = level.getGameTime();
        for (int i = crystalArenaStrikes.size() - 1; i >= 0; i--) {
            CrystalArenaStrike strike = crystalArenaStrikes.get(i);
            if (now < strike.impactGameTime) continue;
            resolveCrystalZone(level, strike.effect, strike.center, strike.radius, strike.style, strike.damage, strike.push);
            crystalArenaStrikes.remove(i);
        }
    }

    private void resolveCrystalZone(ServerLevel level, int effect, Vec3 center, double radius,
                                    int style, float damage, double push) {
        DragonVfxDispatcher.arena(this, effect, CrystalArenaVfxPayload.IMPACT, style,
            center, radius, 16, style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 2.35f : 1.75f);
        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, center.x, center.y, center.z, radius * 1.18, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, center.x, center.y + 0.58, center.z, Math.max(1.4, radius * 0.42), 0.0, 0.0);
        int sparks = Mth.clamp((int)Math.round(radius * 2.4), 10, 38);
        for (int i = 0; i < sparks; i++) {
            double a = Math.PI * 2.0 * i / sparks;
            double rr = radius * (0.42 + 0.52 * random.nextDouble());
            sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                center.x + Math.cos(a) * rr, center.y + 0.30 + random.nextDouble() * 1.4,
                center.z + Math.sin(a) * rr, style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 0.90 : 0.58, 0.0, 0.0);
        }
        AABB box = new AABB(center.x - radius, center.y - 2.0, center.z - radius,
            center.x + radius, center.y + 5.0, center.z + radius);
        for (Player player : level.getEntitiesOfClass(Player.class, box,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 flat = player.position().subtract(center).multiply(1.0, 0.0, 1.0);
            double d = flat.length();
            if (d > radius) continue;
            // Short airborne dodge window keeps most warning circles fair/intuitive.
            if (style != CrystalArenaVfxPayload.STYLE_OVERCHARGED && !player.onGround() && player.getY() > center.y + 1.05) continue;
            player.hurt(level.damageSources().mobAttack(this), crystalScaledLegacyDamage(damage));
            Vec3 away = d < 1.0e-5 ? new Vec3(0.0, 0.0, 1.0) : flat.scale(1.0 / d);
            double falloff = 0.45 + 0.55 * (1.0 - Mth.clamp(d / Math.max(0.1, radius), 0.0, 1.0));
            player.push(away.x * push * falloff, 0.12 + push * 0.025, away.z * push * falloff);
            capCrystalPlayerLift(player, 0.20);
            player.hurtMarked = true;
        }
        DragonVfxDispatcher.attack(this, effect, 12, style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 2.38f : 1.72f);
        level.playSound(null, center.x, center.y, center.z, DragonBossSounds.STEP, SoundSource.HOSTILE,
            style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 4.2f : 3.0f,
            style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 0.48f : 0.66f);
        if (style == CrystalArenaVfxPayload.STYLE_OVERCHARGED || random.nextFloat() < 0.22f) {
            level.playSound(null, center.x, center.y, center.z,
                style == CrystalArenaVfxPayload.STYLE_OVERCHARGED
                    ? DragonBossSounds.CRYSTAL_EXPLOSION_HEAVY : DragonBossSounds.CRYSTAL_EXPLOSION,
                SoundSource.HOSTILE, style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 1.15f : 0.62f,
                style == CrystalArenaVfxPayload.STYLE_OVERCHARGED ? 0.82f : 0.98f + random.nextFloat() * 0.08f);
        }
    }

    private void resolveSafeZoneCollapse(ServerLevel level, Vec3 safeCenter, double safeRadius, double arenaRadius, float damage) {
        DragonVfxDispatcher.arena(this, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
            CrystalArenaVfxPayload.IMPACT, CrystalArenaVfxPayload.STYLE_OVERCHARGED,
            safeCenter, arenaRadius, 18, 2.20f);
        AABB area = new AABB(safeCenter.x - arenaRadius, safeCenter.y - 3.0, safeCenter.z - arenaRadius,
            safeCenter.x + arenaRadius, safeCenter.y + 7.0, safeCenter.z + arenaRadius);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 flat = player.position().subtract(safeCenter).multiply(1.0, 0.0, 1.0);
            double d = flat.length();
            if (d <= safeRadius || d > arenaRadius) continue;
            player.hurt(level.damageSources().mobAttack(this), crystalScaledLegacyDamage(damage));
            Vec3 toward = d < 1.0e-5 ? Vec3.ZERO : flat.scale(-1.0 / d);
            player.push(toward.x * 1.20, 0.10, toward.z * 1.20);
            capCrystalPlayerLift(player, 0.16);
            player.hurtMarked = true;
            sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, player.getX(), safeCenter.y, player.getZ(), 4.2, 0.0, 0.0);
        }
        level.playSound(null, safeCenter.x, safeCenter.y, safeCenter.z, DragonBossSounds.STEP,
            SoundSource.HOSTILE, 4.4f, 0.46f);
        level.playSound(null, safeCenter.x, safeCenter.y, safeCenter.z, DragonBossSounds.CRYSTAL_EXPLOSION_HEAVY,
            SoundSource.HOSTILE, 1.05f, 0.78f);
    }

    private void resolveCrystalAnnulus(ServerLevel level, int effect, Vec3 center, double radius,
                                       double halfWidth, float damage, double push) {
        DragonVfxDispatcher.arena(this, effect, CrystalArenaVfxPayload.IMPACT, CrystalArenaVfxPayload.STYLE_DANGER,
            center, radius, 14, 1.82f);
        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, center.x, center.y, center.z, radius, 0.0, 0.0);
        double outer = radius + halfWidth;
        AABB area = new AABB(center.x - outer, center.y - 2.0, center.z - outer,
            center.x + outer, center.y + 5.0, center.z + outer);
        for (Player player : level.getEntitiesOfClass(Player.class, area,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            Vec3 flat = player.position().subtract(center).multiply(1.0, 0.0, 1.0);
            double d = flat.length();
            if (Math.abs(d - radius) > halfWidth) continue;
            player.hurt(level.damageSources().mobAttack(this), crystalScaledLegacyDamage(damage));
            Vec3 away = d < 1.0e-5 ? new Vec3(0.0, 0.0, 1.0) : flat.scale(1.0 / d);
            player.push(away.x * push, 0.12, away.z * push);
            capCrystalPlayerLift(player, 0.18);
            player.hurtMarked = true;
        }
        DragonVfxDispatcher.attack(this, effect, 10, 1.76f);
        level.playSound(null, center.x, center.y, center.z, DragonBossSounds.CRYSTAL_EXPLOSION,
            SoundSource.HOSTILE, 0.58f, 0.88f + random.nextFloat() * 0.08f);
    }

    private void queueCrystalCrossPattern(ServerLevel level, Vec3 center, double angle, int delay) {
        if (center == Vec3.ZERO) return;
        for (int arm = 0; arm < 4; arm++) {
            double a = angle + arm * Math.PI / 2.0;
            Vec3 dir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
            for (int step = 2; step <= 7; step++) {
                Vec3 c = groundPoint(level, center.add(dir.scale(step * 5.0)));
                queueCrystalStrike(level, DragonAttackVfxPayload.ROTATING_CROSS, c, 3.6,
                    delay, CrystalArenaVfxPayload.STYLE_LINE, 5.2f, 1.12f);
            }
        }
    }

    private void queueCrystalGrid(ServerLevel level, Vec3 center, int parity, int delay) {
        if (center == Vec3.ZERO) return;
        double spacing = 7.0;
        for (int gx = -2; gx <= 2; gx++) {
            for (int gz = -2; gz <= 2; gz++) {
                if (Math.floorMod(gx + gz, 2) != parity) continue;
                Vec3 c = groundPoint(level, center.add(gx * spacing, 0.0, gz * spacing));
                queueCrystalStrike(level, DragonAttackVfxPayload.GRID_EXECUTION, c, 4.5,
                    delay, CrystalArenaVfxPayload.STYLE_DANGER, 5.8f, 1.18f);
            }
        }
    }

    private void spawnTelegraphedSkyfallWave(ServerLevel level, int effect, int wave, boolean finale, boolean predictive) {
        List<ServerPlayer> players = crystalCombatPlayers(level);
        if (players.isEmpty()) return;
        int count = Mth.clamp(7 + (int)Math.ceil(players.size() * 0.16), 9, 22);
        if (finale) count = Math.min(30, count + 8);
        for (int i = 0; i < count; i++) {
            ServerPlayer target = players.get((i * 5 + wave * 7 + random.nextInt(players.size())) % players.size());
            Vec3 raw = target.position();
            if (predictive) raw = raw.add(target.getDeltaMovement().scale(7.0 + random.nextDouble() * 7.0));
            raw = raw.add((random.nextDouble() - 0.5) * 4.8, 0.0, (random.nextDouble() - 0.5) * 4.8);
            Vec3 impact = groundPoint(level, raw);
            double roll = random.nextDouble();
            int variant = roll < (finale ? 0.14 : 0.06) ? CrystalBarrageOrbEntity.OVERCHARGED
                : roll < (finale ? 0.46 : 0.30) ? CrystalBarrageOrbEntity.HEAVY : CrystalBarrageOrbEntity.NORMAL;
            double radius = variant == CrystalBarrageOrbEntity.OVERCHARGED ? 11.5 : variant == CrystalBarrageOrbEntity.HEAVY ? 7.4 : 4.6;
            int style = variant == CrystalBarrageOrbEntity.OVERCHARGED ? CrystalArenaVfxPayload.STYLE_OVERCHARGED : CrystalArenaVfxPayload.STYLE_DANGER;
            DragonVfxDispatcher.arena(this, effect, CrystalArenaVfxPayload.WARNING, style, impact, radius, 18, variant == 2 ? 2.0f : 1.2f);
            Vec3 spawn = impact.add((random.nextDouble() - 0.5) * 5.0, 30.0 + random.nextDouble() * 14.0,
                (random.nextDouble() - 0.5) * 5.0);
            spawnCrystalOrb(level, spawn, impact.add(0.0, 0.2, 0.0), variant,
                variant == CrystalBarrageOrbEntity.OVERCHARGED ? 1.62 : variant == CrystalBarrageOrbEntity.HEAVY ? 1.82 : 2.05);
        }
    }

    /**
     * R60 model telegraph layer. The 2D ring remains the exact hit-area indicator; these entities
     * are sparse 3D landmarks so players can read mines, walls and overcharged zones at a glance.
     */
    private void spawnCrystalTelegraphConstruct(ServerLevel level, Vec3 center, int style, int lifetime) {
        int variant = switch (style) {
            case CrystalArenaVfxPayload.STYLE_SAFE -> CrystalArenaConstructEntity.SAFE_BEACON;
            case CrystalArenaVfxPayload.STYLE_LINE -> CrystalArenaConstructEntity.PILLAR;
            case CrystalArenaVfxPayload.STYLE_MINE -> CrystalArenaConstructEntity.MINE;
            case CrystalArenaVfxPayload.STYLE_OVERCHARGED -> CrystalArenaConstructEntity.OVERCHARGED_CORE;
            default -> CrystalArenaConstructEntity.CLUSTER;
        };
        boolean important = style == CrystalArenaVfxPayload.STYLE_SAFE
            || style == CrystalArenaVfxPayload.STYLE_MINE
            || style == CrystalArenaVfxPayload.STYLE_OVERCHARGED;
        int stride = style == CrystalArenaVfxPayload.STYLE_LINE ? 3 : 4;
        if (!important && Math.floorMod(crystalConstructVisualCounter++, stride) != 0) return;
        spawnCrystalConstruct(level, center, variant, lifetime);
    }

    private void spawnCrystalConstruct(ServerLevel level, Vec3 center, int variant, int lifetime) {
        if (center == null || !Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)) return;
        // Hard world-local cap prevents visual entities from multiplying during an 80-player Cataclysm.
        AABB capArea = new AABB(center.x - 72.0, center.y - 24.0, center.z - 72.0,
            center.x + 72.0, center.y + 48.0, center.z + 72.0);
        int nearby = level.getEntitiesOfClass(CrystalArenaConstructEntity.class, capArea, e -> !e.isRemoved()).size();
        if (nearby >= 48) return;
        CrystalArenaConstructEntity construct = new CrystalArenaConstructEntity(DragonBossEntities.CRYSTAL_ARENA_CONSTRUCT, level);
        construct.setVariant(variant);
        construct.setLifetime(Mth.clamp(lifetime, 6, 180));
        construct.setPos(center.x, center.y + 0.02, center.z);
        construct.setYRot((float)(random.nextDouble() * 360.0));
        level.addFreshEntity(construct);
    }

    private static final class CrystalArenaStrike {
        final Vec3 center;
        final double radius;
        final long impactGameTime;
        final int effect;
        final int style;
        final float damage;
        final double push;

        CrystalArenaStrike(Vec3 center, double radius, long impactGameTime, int effect, int style, float damage, double push) {
            this.center = center;
            this.radius = radius;
            this.impactGameTime = impactGameTime;
            this.effect = effect;
            this.style = style;
            this.damage = damage;
            this.push = push;
        }
    }

    /**
     * The two wild rigs have no separately named bite clip. Their authored breath start/stop clips
     * animate precisely neck0/neck1/head0/jaw, so bite reuses those keyframes as a short head-only
     * overlay while base ground/fly animation continues.
     */
    private boolean performBite(ServerLevel level, LivingEntity target) {
        DragonBossState state = bossState();
        if (state == DragonBossState.SLEEPING || state == DragonBossState.WAKING || target == null || !canStartAction()) return false;
        if (distanceToSqr(target) > 8.25 * 8.25) return false;
        setTarget(target);
        beginAction(PendingAction.BITE, 54, target);
        triggerAnim("action", "bite");
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.BITE, 30, 0.82f);
        face(target.position());
        if (dragonKind == DragonKind.THUNDER) {
            playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_CHARGE, 1.35f, 1.18f);
        } else {
            level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.BREATH_START, SoundSource.HOSTILE, 1.35f, 0.84f);
        }
        attackCooldown = Math.max(attackCooldown, dragonKind == DragonKind.THUNDER ? 52 : 60);
        return true;
    }

    private void releaseBite(ServerLevel level, LivingEntity target) {
        if (distanceToSqr(target) > 9.5 * 9.5) return;
        float damage = (float) (liveAttackDamage() * 1.08);
        if (target.hurt(level.damageSources().mobAttack(this), damage)) {
            Vec3 away = target.position().subtract(position());
            if (away.lengthSqr() > 0.001) {
                Vec3 push = away.normalize().scale(dragonKind == DragonKind.THUNDER ? 0.85 : 0.68);
                target.push(push.x, dragonKind == DragonKind.CRYSTAL ? 0.12 : 0.28, push.z);
                if (dragonKind == DragonKind.CRYSTAL && target instanceof Player player) capCrystalPlayerLift(player, 0.18);
            }
        }
    }

    /**
     * Authored special clips already present in the Add-On. Crystal uses its neck/head special for
     * a crystal burst; Thunder uses the tail-only special as a true tail swipe. Both remain overlays
     * and therefore preserve the wing cycle in flight.
     */
    private boolean performSpecial(ServerLevel level, LivingEntity target) {
        DragonBossState state = bossState();
        if (state == DragonBossState.SLEEPING || state == DragonBossState.WAKING || !canStartAction()) return false;
        if (target != null) {
            setTarget(target);
            face(target.position());
        }
        beginAction(PendingAction.SPECIAL, dragonKind == DragonKind.THUNDER ? 34 : 24, target);
        triggerAnim("action", state.airborne() ? "special_fly" : "special_ground");
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.SPECIAL, dragonKind == DragonKind.THUNDER ? 34 : 24, 1.25f);
        attackCooldown = Math.max(attackCooldown, dragonKind == DragonKind.THUNDER ? 78 : 88);
        return true;
    }

    private void releaseSpecial(ServerLevel level) {
        if (dragonKind == DragonKind.THUNDER) {
            // R81: the new Thunder rig has no authored legacy SPECIAL clip. Never fall back to
            // particle-based legacy effects, including when loading an old pending-action save.
            return;
        }

        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.PROJECTILE,
            SoundSource.HOSTILE, 2.25f, 0.78f);
        double cy = getY() + getBbHeight() * 0.55;
        for (int ring = 0; ring < 3; ring++) {
            double radius = 2.0 + ring * 2.4;
            for (int i = 0; i < 24; i++) {
                double a = (Math.PI * 2.0 * i / 24.0) + ring * 0.17;
                sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                    getX() + Math.cos(a) * radius, cy + ring * 0.18, getZ() + Math.sin(a) * radius,
                    0.42 + ring * 0.08, 0.0, 0.0);
            }
        }
        AABB burst = getBoundingBox().inflate(8.0, 3.0, 8.0);
        for (Player player : level.getEntitiesOfClass(Player.class, burst,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            player.hurt(level.damageSources().mobAttack(this), (float) (liveAttackDamage() * 0.76));
        }
    }

    private void diveImpact(ServerLevel level) {
        if (dragonKind == DragonKind.CRYSTAL) {
            // Fast dive terminates in a physical ground-impact shock, not a generic Minecraft explosion.
            double impactY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(getX()), Mth.floor(getZ())) + 0.10;
            sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, getX(), impactY, getZ(), 13.5, 0.0, 0.0);
            sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, getX(), impactY + 0.55, getZ(), 7.2, 0.0, 0.0);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, getX(), impactY + 0.15, getZ(), 6.8, 1.55, 0.0);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, getX(), impactY + 0.15, getZ(), 0.22, 1.35, 6.0);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, getX(), impactY + 0.15, getZ(), -0.22, 1.35, 6.0);
            for (int i = 0; i < 28; i++) {
                double a = Math.PI * 2.0 * i / 28.0;
                sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                    getX() + Math.cos(a) * (2.0 + random.nextDouble() * 4.0),
                    impactY + 0.35 + random.nextDouble() * 1.2,
                    getZ() + Math.sin(a) * (2.0 + random.nextDouble() * 4.0),
                    0.46 + random.nextDouble() * 0.28, 0.0, 0.0);
            }
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.DIVE_IMPACT, 26, 1.86f);
            crystalAftershockTicks = 1;
            crystalAftershockStage = 0;
            crystalAftershockOrigin = new Vec3(getX(), impactY, getZ());
            level.playSound(null, getX(), impactY, getZ(), DragonBossSounds.STEP, SoundSource.HOSTILE, 4.8f, 0.56f);

            AABB hit = getBoundingBox().inflate(14.2, 5.0, 14.2);
            for (Player p : level.getEntitiesOfClass(Player.class, hit,
                player -> player.isAlive() && !player.isSpectator() && !player.getAbilities().instabuild)) {
                p.hurt(level.damageSources().mobAttack(this), (float) (liveAttackDamage() * 1.28));
                Vec3 away = p.position().subtract(position()).multiply(1.0, 0.0, 1.0);
                if (away.lengthSqr() < 0.01) away = getLookAngle().multiply(-1.0, 0.0, -1.0);
                away = away.normalize();
                p.push(away.x * 2.05, 0.18, away.z * 2.05);
                capCrystalPlayerLift(p, 0.22);
            }
            return;
        }

        Vec3 thunderImpact = new Vec3(getX(), getY() + 0.12, getZ());
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.LANDING_IMPACT, thunderImpact, thunderImpact, 24, 2.25f, random.nextInt());
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.THUNDER_LANDING, 18, 1.65f);
        AABB hit = getBoundingBox().inflate(8.5, 3.5, 8.5);
        for (Player p : level.getEntitiesOfClass(Player.class, hit,
            player -> player.isAlive() && !player.isSpectator() && !player.getAbilities().instabuild)) {
            p.hurt(level.damageSources().mobAttack(this), (float) (liveAttackDamage() * 1.15));
            Vec3 away = p.position().subtract(position());
            if (away.lengthSqr() > 0.01) p.push(away.x * 0.18, 0.45, away.z * 0.18);
        }
        playThunderAttackSfx(level, getX(), getY(), getZ(), DragonBossSounds.THUNDER_ATTACK, 2.9f, 0.88f);
    }

    private void tickCrystalMeteorAftershocks(ServerLevel level) {
        crystalAftershockTicks++;
        if (crystalAftershockTicks == 6) {
            emitCrystalMeteorAftershock(level, 20.0, 0.95f, 1.45);
            crystalAftershockStage = 1;
        } else if (crystalAftershockTicks == 13) {
            emitCrystalMeteorAftershock(level, 30.0, 0.72f, 1.20);
            crystalAftershockStage = 2;
        } else if (crystalAftershockTicks > 16) {
            crystalAftershockTicks = 0;
            crystalAftershockStage = 0;
            crystalAftershockOrigin = Vec3.ZERO;
        }
    }

    private void emitCrystalMeteorAftershock(ServerLevel level, double radius, float damageScale, double push) {
        Vec3 origin = crystalAftershockOrigin == Vec3.ZERO ? position() : crystalAftershockOrigin;
        double ox = origin.x;
        double oz = origin.z;
        double y = origin.y;
        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, ox, y, oz, radius, 0.0, 0.0);
        for (int i = 0; i < 36; i++) {
            double a = Math.PI * 2.0 * i / 36.0;
            double rr = radius * (0.72 + random.nextDouble() * 0.22);
            sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                ox + Math.cos(a) * rr, y + 0.25 + random.nextDouble() * 0.9,
                oz + Math.sin(a) * rr, 0.62, 0.0, 0.0);
        }
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.METEOR_AFTERSHOCK, 12, crystalAftershockStage == 0 ? 2.15f : 1.75f);
        AABB aftershockArea = new AABB(ox - radius, y - 1.0, oz - radius, ox + radius, y + 4.0, oz + radius);
        for (Player player : level.getEntitiesOfClass(Player.class, aftershockArea,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            if (!player.onGround() && player.getY() > y + 1.1) continue;
            double dist = Math.sqrt(player.distanceToSqr(ox, y, oz));
            if (dist > radius) continue;
            Vec3 away = player.position().subtract(new Vec3(ox, y, oz)).multiply(1.0, 0.0, 1.0);
            if (away.lengthSqr() < 1.0e-5) continue;
            away = away.normalize();
            double falloff = Mth.clamp(1.0 - dist / radius, 0.18, 1.0);
            player.hurt(level.damageSources().mobAttack(this), (float)(liveAttackDamage() * 0.34 * damageScale * falloff));
            player.push(away.x * push * falloff, 0.10 + 0.08 * falloff, away.z * push * falloff);
            capCrystalPlayerLift(player, 0.20);
            player.hurtMarked = true;
        }
    }

    private void spawnCrystalMegaStomp(ServerLevel level, double x, double y, double z) {
        double radius = 14.2;
        spawnCrystalConstruct(level, new Vec3(x, y, z), CrystalArenaConstructEntity.OVERCHARGED_CORE, 18);
        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, x, y, z, 13.0, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, x, y + 0.65, z, 7.0, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, x, y + 0.12, z, 5.6, 1.15, 0.0);
        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.MEGA_STOMP, 18, 2.38f);
        level.playSound(null, x, y, z, DragonBossSounds.STEP, SoundSource.HOSTILE, 4.8f, 0.50f);
        AABB zone = new AABB(x - radius, y - 1.0, z - radius, x + radius, y + 4.0, z + radius);
        for (Player player : level.getEntitiesOfClass(Player.class, zone,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            if (!player.onGround() && player.getY() > y + 1.05) continue;
            Vec3 away = player.position().subtract(new Vec3(x, y, z)).multiply(1.0, 0.0, 1.0);
            if (away.lengthSqr() < 1.0e-4) away = crystalChargeDirection;
            if (away.lengthSqr() < 1.0e-4) continue;
            away = away.normalize();
            double dist = Math.sqrt(player.distanceToSqr(x, y, z));
            double falloff = Mth.clamp(1.0 - dist / radius, 0.22, 1.0);
            player.push(away.x * 2.45 * falloff, 0.16, away.z * 2.45 * falloff);
            capCrystalPlayerLift(player, 0.20);
            player.hurtMarked = true;
        }
    }

    /**
     * Locks one scary, readable ground charge through the selected crowd. The target is chosen from
     * the densest group, but after the wind-up the direction is committed: no pathfinding circle,
     * no last-second 180-degree tracking. Walk is a heavy shove; sprint is the violent version.
     */
    private boolean beginCrystalGroundCharge(ServerLevel level, LivingEntity target, boolean sprinting, boolean manual) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.GROUND || target == null || !validTarget(target)) return false;

        Vec3 from = position();
        Vec3 targetVelocity = target.getDeltaMovement().multiply(1.0, 0.0, 1.0);
        double leadTicks = sprinting ? 7.0 : 4.0;
        Vec3 predicted = target.position().add(targetVelocity.scale(leadTicks));
        Vec3 direction = predicted.subtract(from).multiply(1.0, 0.0, 1.0);
        if (direction.lengthSqr() < 1.0e-5) direction = getLookAngle().multiply(1.0, 0.0, 1.0);
        if (direction.lengthSqr() < 1.0e-5) return false;
        direction = direction.normalize();

        // R71: do not commit a gravity-bound charge toward empty space. If the corridor in front
        // has no safe floor, preserve the same target but switch immediately to aerial pursuit.
        if (!hasSafeCrystalChargeGroundAhead(level, direction, CRYSTAL_CHARGE_LEDGE_LOOKAHEAD)) {
            setTarget(target);
            face(predicted);
            if (beginTakeoff()) {
                double launchSpeed = sprinting ? 0.92 : 0.68;
                setDeltaMovement(direction.x * launchSpeed, 0.62, direction.z * launchSpeed);
                hasImpulse = true;
                return true;
            }
            return false;
        }

        double targetDistance = Math.sqrt(from.distanceToSqr(predicted));
        double travelDistance = Mth.clamp(targetDistance + (sprinting ? 16.0 : 11.0),
            sprinting ? 26.0 : 18.0, sprinting ? 70.0 : 48.0);

        crystalChargeDirection = direction;
        crystalChargeDestination = from.add(direction.scale(travelDistance));
        crystalChargeAge = 0;
        crystalChargeWindupTicks = sprinting ? 7 : 10;
        crystalChargeMaxTicks = crystalChargeWindupTicks + (sprinting ? 34 : 46);
        crystalChargeSprint = sprinting;
        crystalChargeManual = manual;
        crystalChargeHitPlayers.clear();
        level.playSound(null, getX(), getY(), getZ(), DragonBossSounds.CRYSTAL_ROAR,
            SoundSource.HOSTILE, 0.82f, sprinting ? 0.80f : 0.92f);
        if (sprinting) crystalSprintFootfallCount = 0;
        entityData.set(CRYSTAL_CHARGING, true);
        entityData.set(GROUND_SPRINTING, sprinting);
        if (manual) entityData.set(CRYSTAL_GROUND_TECHNIQUE, sprinting ? 3 : 2);
        setTarget(target);
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        faceCrystalChargeDirection();

        // Initial stomp/telegraph. Repeated pulses below grow naturally stronger as distance closes.
        DragonVfxDispatcher.attack(this, sprinting ? DragonAttackVfxPayload.GROUND_SPRINT : DragonAttackVfxPayload.GROUND_WALK,
            sprinting ? 12 : 10, sprinting ? 1.28f : 0.82f);
        return true;
    }

    private void tickCrystalGroundCharge(ServerLevel level) {
        if (!isCrystalCharging()) return;
        getNavigation().stop();
        crystalChargeAge++;
        faceCrystalChargeDirection();

        if (crystalChargeAge <= crystalChargeWindupTicks) {
            if (!hasSafeCrystalChargeGroundAhead(level, crystalChargeDirection, CRYSTAL_CHARGE_LEDGE_LOOKAHEAD)) {
                launchCrystalFromLedge();
                return;
            }
            setDeltaMovement(getDeltaMovement().multiply(0.0, 1.0, 0.0));
            return;
        }

        int movingAge = crystalChargeAge - crystalChargeWindupTicks;
        double speed;
        if (crystalChargeSprint) {
            speed = Math.min(1.18, 0.72 + movingAge * 0.025);
        } else {
            speed = Math.min(0.66, 0.40 + movingAge * 0.012);
        }

        double ledgeLookahead = Math.max(CRYSTAL_CHARGE_LEDGE_LOOKAHEAD, speed * 6.0 + getBbWidth() * 0.55);
        if (!hasSafeCrystalChargeGroundAhead(level, crystalChargeDirection, ledgeLookahead)) {
            launchCrystalFromLedge();
            return;
        }

        Vec3 current = getDeltaMovement();
        setDeltaMovement(crystalChargeDirection.x * speed, current.y, crystalChargeDirection.z * speed);
        hasImpulse = true;

        // Every authored footfall emits a forward, dodgeable pressure front. It does NOT retarget,
        // so all waves communicate the same committed line of danger.
        if (crystalGroundPulseCooldown <= 0) {
            spawnCrystalGroundWave(level, crystalChargeDirection, crystalChargeSprint);
        }

        // Authored "weight" pass: sync a separate footfall burst to the locomotion cadence. The
        // small pressure flash happens every footfall; a tunable percentage upgrades it to a full
        // Hydra-style radial detonation. This is visual/knockback pressure, not damage spam.
        int footfallInterval = crystalChargeSprint ? CRYSTAL_SPRINT_FOOTFALL_INTERVAL : CRYSTAL_WALK_FOOTFALL_INTERVAL;
        if (movingAge % footfallInterval == 0) {
            emitCrystalFootfall(level, movingAge, crystalChargeSprint);
        }

        // Positional tremor: the existing camera manager has distance falloff, so the screen shake
        // becomes more frightening as the x2 dragon closes the gap.
        int shakeInterval = crystalChargeSprint ? 3 : 5;
        if (movingAge % shakeInterval == 0) {
            DragonVfxDispatcher.attack(this, crystalChargeSprint ? DragonAttackVfxPayload.GROUND_SPRINT : DragonAttackVfxPayload.GROUND_WALK,
                crystalChargeSprint ? 9 : 8, crystalChargeSprint ? 1.78f : 1.16f);
        }

        AABB contact = getBoundingBox().inflate(crystalChargeSprint ? 1.75 : 1.15, 0.55, crystalChargeSprint ? 1.75 : 1.15);
        for (Player player : level.getEntitiesOfClass(Player.class, contact,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            if (!crystalChargeHitPlayers.add(player.getUUID())) continue;

            Vec3 radial = player.position().subtract(position()).multiply(1.0, 0.0, 1.0);
            if (radial.lengthSqr() < 1.0e-5) radial = crystalChargeDirection;
            else radial = radial.normalize();
            Vec3 shove = crystalChargeDirection.scale(0.82).add(radial.scale(0.18)).normalize();
            double power = crystalChargeSprint ? 1.55 : 1.72;
            player.push(shove.x * power, crystalChargeSprint ? 0.12 : 0.18, shove.z * power);
            capCrystalPlayerLift(player, crystalChargeSprint ? 0.18 : 0.22);
            player.hurtMarked = true;

            // Contact burst is intentionally a push/terror mechanic, not raw-damage spam.
            sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, player.getX(), player.getY() + 0.10, player.getZ(),
                crystalChargeSprint ? 8.8 : 5.4, 0.0, 0.0);
            sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, player.getX(), player.getY() + 0.72, player.getZ(),
                crystalChargeSprint ? 3.8 : 2.4, 0.0, 0.0);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, player.getX(), player.getY() + 0.16, player.getZ(),
                crystalChargeSprint ? 3.2 : 2.1, 0.72, 0.0);
            sendEncodedParticle(level, ModParticles.HYDRA_SPARK, player.getX(), player.getY() + 1.0, player.getZ(),
                crystalChargeSprint ? 1.35 : 0.92, 0.0, 0.0);
            DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.CHARGE_CONTACT,
                crystalChargeSprint ? 15 : 12, crystalChargeSprint ? 2.25f : 1.55f);
        }

        Vec3 toEnd = crystalChargeDestination.subtract(position()).multiply(1.0, 0.0, 1.0);
        boolean passedEnd = toEnd.dot(crystalChargeDirection) <= 0.0 || toEnd.lengthSqr() < 3.0 * 3.0;
        boolean timedOut = crystalChargeAge >= crystalChargeMaxTicks;
        if (passedEnd || timedOut || horizontalCollision) finishCrystalGroundCharge();
    }

    /**
     * One locomotion footfall. The lateral offset alternates left/right so the explosions read as
     * actual weight under the x2 dragon rather than a generic particle emitted from its center.
     */
    private void emitCrystalFootfall(ServerLevel level, int movingAge, boolean sprinting) {
        Vec3 forward = crystalChargeDirection.lengthSqr() > 1.0e-5
            ? crystalChargeDirection.normalize()
            : getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
        Vec3 lateral = new Vec3(-forward.z, 0.0, forward.x);
        int interval = sprinting ? CRYSTAL_SPRINT_FOOTFALL_INTERVAL : CRYSTAL_WALK_FOOTFALL_INTERVAL;
        double side = ((movingAge / Math.max(1, interval)) & 1) == 0 ? -1.0 : 1.0;
        double sideOffset = getBbWidth() * (sprinting ? 0.24 : 0.20) * side;
        Vec3 foot = position().add(forward.scale(getBbWidth() * 0.14)).add(lateral.scale(sideOffset));
        double groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(foot.x), Mth.floor(foot.z)) + 0.08;

        // Always-visible micro pressure front.
        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, foot.x, groundY, foot.z, sprinting ? 4.1 : 2.55, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_SPARK, foot.x, groundY + 0.32, foot.z, sprinting ? 0.86 : 0.58, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, foot.x, groundY + 0.10, foot.z, sprinting ? 1.85 : 1.10, 0.34, 0.0);
        DragonVfxDispatcher.attack(this, sprinting ? DragonAttackVfxPayload.FOOTSTEP_SPRINT : DragonAttackVfxPayload.FOOTSTEP_WALK,
            sprinting ? 8 : 7, sprinting ? 1.72f : 1.05f);

        double chance = sprinting ? CRYSTAL_SPRINT_STOMP_CHANCE : CRYSTAL_WALK_STOMP_CHANCE;
        if (sprinting) {
            crystalSprintFootfallCount++;
            if ((crystalSprintFootfallCount % 4) == 0) {
                spawnCrystalMegaStomp(level, foot.x, groundY, foot.z);
                return;
            }
        }
        if (random.nextDouble() < chance) spawnCrystalStompExplosion(level, foot.x, groundY, foot.z, sprinting);
    }

    /** Randomized heavier footfall explosion. It is dodgeable vertically, matching the travelling wave. */
    private void spawnCrystalStompExplosion(ServerLevel level, double x, double y, double z, boolean sprinting) {
        double radius = sprinting ? CRYSTAL_SPRINT_STOMP_RADIUS : CRYSTAL_WALK_STOMP_RADIUS;
        double push = sprinting ? CRYSTAL_SPRINT_STOMP_PUSH : CRYSTAL_WALK_STOMP_PUSH;
        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, x, y, z, sprinting ? 9.4 : 6.0, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL, x, y + 0.52, z, sprinting ? 4.8 : 3.0, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, x, y + 0.12, z, sprinting ? 3.8 : 2.4, 0.90, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, x, y + 0.12, z, 0.22, sprinting ? 0.82 : 0.62, sprinting ? 3.3 : 2.1);
        sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, x, y + 0.12, z, -0.22, sprinting ? 0.82 : 0.62, sprinting ? 3.3 : 2.1);
        int sparks = sprinting ? 22 : 14;
        for (int i = 0; i < sparks; i++) {
            double a = Math.PI * 2.0 * i / sparks;
            double r = 1.0 + random.nextDouble() * radius * 0.58;
            sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                x + Math.cos(a) * r, y + 0.25 + random.nextDouble() * 1.0, z + Math.sin(a) * r,
                (sprinting ? 0.92 : 0.64) + random.nextDouble() * 0.24, 0.0, 0.0);
        }

        DragonVfxDispatcher.attack(this, DragonAttackVfxPayload.STOMP_BURST, sprinting ? 16 : 13, sprinting ? 2.32f : 1.62f);
        level.playSound(null, x, y, z, DragonBossSounds.STEP, SoundSource.HOSTILE, sprinting ? 4.0f : 2.8f, sprinting ? 0.58f : 0.72f);

        AABB zone = new AABB(x - radius, y - 1.0, z - radius, x + radius, y + 3.2, z + radius);
        for (Player player : level.getEntitiesOfClass(Player.class, zone,
            p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
            if (!player.onGround() && player.getY() > y + 0.85) continue;
            Vec3 away = player.position().subtract(new Vec3(x, y, z)).multiply(1.0, 0.0, 1.0);
            if (away.lengthSqr() < 1.0e-4) away = crystalChargeDirection;
            if (away.lengthSqr() < 1.0e-4) continue;
            away = away.normalize();
            double dist = Math.sqrt(player.distanceToSqr(x, y, z));
            double falloff = Mth.clamp(1.0 - dist / radius, 0.22, 1.0);
            player.push(away.x * push * falloff, (sprinting ? 0.10 : 0.14) * falloff, away.z * push * falloff);
            capCrystalPlayerLift(player, sprinting ? 0.16 : 0.20);
            player.hurtMarked = true;
        }
    }

    /**
     * Checks the route in front of the 8.4-block-wide Crystal instead of only probing its center.
     * A narrow bridge or a real ledge therefore counts as unsafe before the charge walks off it.
     */
    private boolean hasSafeCrystalChargeGroundAhead(ServerLevel level, Vec3 direction, double lookAhead) {
        Vec3 forward = direction.multiply(1.0, 0.0, 1.0);
        if (forward.lengthSqr() < 1.0e-6) return true;
        forward = forward.normalize();
        Vec3 lateral = new Vec3(-forward.z, 0.0, forward.x);

        double halfProbeWidth = Math.max(1.6, getBbWidth() * 0.42);
        double maxAhead = Math.max(2.0, lookAhead);
        for (double ahead = 1.5; ahead <= maxAhead + 0.001; ahead += 1.5) {
            Vec3 center = position().add(forward.scale(ahead));
            if (!hasChargeFloorSupportAt(level, center.x, center.z)) return false;
            if (!hasChargeFloorSupportAt(level, center.x + lateral.x * halfProbeWidth, center.z + lateral.z * halfProbeWidth)) return false;
            if (!hasChargeFloorSupportAt(level, center.x - lateral.x * halfProbeWidth, center.z - lateral.z * halfProbeWidth)) return false;
        }
        return true;
    }

    private boolean hasChargeFloorSupportAt(ServerLevel level, double x, double z) {
        int blockX = Mth.floor(x);
        int blockZ = Mth.floor(z);
        int startY = Mth.floor(getY());
        int minY = Math.max(level.getMinBuildHeight(), Mth.floor(getY() - CRYSTAL_CHARGE_MAX_SAFE_DROP - 1.0));
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos(blockX, startY, blockZ);

        for (int y = startY; y >= minY; y--) {
            probe.set(blockX, y, blockZ);
            if (!level.getBlockState(probe).getCollisionShape(level, probe).isEmpty()) {
                return getY() - (y + 1.0) <= CRYSTAL_CHARGE_MAX_SAFE_DROP;
            }
        }
        return false;
    }

    /** Converts an active sprint into TAKEOFF with immediate upward momentum. */
    private void launchCrystalFromLedge() {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.GROUND) return;
        Vec3 launchDirection = crystalChargeDirection.multiply(1.0, 0.0, 1.0);
        boolean sprinting = crystalChargeSprint;
        if (launchDirection.lengthSqr() < 1.0e-6) launchDirection = getLookAngle().multiply(1.0, 0.0, 1.0);
        if (launchDirection.lengthSqr() < 1.0e-6) launchDirection = new Vec3(0.0, 0.0, 1.0);
        launchDirection = launchDirection.normalize();

        if (beginTakeoff()) {
            double launchSpeed = sprinting ? 0.98 : 0.72;
            setDeltaMovement(launchDirection.x * launchSpeed, 0.64, launchDirection.z * launchSpeed);
            hasImpulse = true;
        }
    }

    private void finishCrystalGroundCharge() {
        boolean wasManual = crystalChargeManual;
        boolean wasSprint = crystalChargeSprint;
        setDeltaMovement(getDeltaMovement().multiply(0.08, 1.0, 0.08));
        clearCrystalCharge(false);
        attackCooldown = Math.max(attackCooldown, wasSprint ? 24 : 18);
        if (wasManual) entityData.set(CRYSTAL_GROUND_TECHNIQUE, 1);
    }

    private void clearCrystalCharge(boolean preserveTechnique) {
        entityData.set(CRYSTAL_CHARGING, false);
        entityData.set(GROUND_SPRINTING, false);
        crystalChargeDirection = Vec3.ZERO;
        crystalChargeDestination = Vec3.ZERO;
        crystalChargeAge = 0;
        crystalChargeMaxTicks = 0;
        crystalChargeWindupTicks = 0;
        crystalChargeSprint = false;
        crystalChargeManual = false;
        crystalChargeHitPlayers.clear();
        if (!preserveTechnique && dragonKind == DragonKind.CRYSTAL && bossState() != DragonBossState.GROUND) {
            entityData.set(CRYSTAL_GROUND_TECHNIQUE, 0);
        }
    }

    private void faceCrystalChargeDirection() {
        if (crystalChargeDirection.lengthSqr() < 1.0e-6) return;
        float yaw = (float)(Mth.atan2(crystalChargeDirection.z, crystalChargeDirection.x) * (180.0 / Math.PI)) - 90.0f;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        setXRot(0.0f);
    }

    /** Crystal footfalls launch dodgeable travelling shockwaves along the committed charge line. */
    private void spawnCrystalGroundWave(ServerLevel level, Vec3 direction, boolean sprinting) {
        if (dragonKind != DragonKind.CRYSTAL || bossState() != DragonBossState.GROUND) return;
        if (crystalGroundPulseCooldown > 0 || direction.lengthSqr() < 1.0e-5) return;

        crystalGroundPulseCooldown = sprinting ? 8 : 14;
        direction = direction.multiply(1.0, 0.0, 1.0).normalize();
        Vec3 origin = position().add(direction.scale(getBbWidth() * 0.42));
        crystalGroundWaves.add(new GroundRepulsionWave(origin, direction, sprinting));
        while (crystalGroundWaves.size() > 12) crystalGroundWaves.remove(0);
    }

    private void tickCrystalGroundWaves(ServerLevel level) {
        if (crystalGroundWaves.isEmpty()) return;
        var iterator = crystalGroundWaves.iterator();
        while (iterator.hasNext()) {
            GroundRepulsionWave wave = iterator.next();
            wave.age++;
            if (wave.age > wave.maxAge) {
                iterator.remove();
                continue;
            }

            Vec3 center = wave.origin.add(wave.direction.scale(wave.speed * wave.age));
            double groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(center.x), Mth.floor(center.z)) + 0.08;
            double phase = wave.age / (double) wave.maxAge;
            double visualScale = wave.visualScale * (0.72 + phase * 0.42);

            sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE, center.x, groundY, center.z, visualScale, 0.0, 0.0);
            if ((wave.age & 1) == 0) {
                sendEncodedParticle(level, ModParticles.HYDRA_SPARK, center.x, groundY + 0.38, center.z, wave.sprinting ? 0.62 : 0.42, 0.0, 0.0);
            }
            if (wave.sprinting && wave.age % 3 == 0) {
                sendEncodedParticle(level, ModParticles.HYDRA_SMOKE, center.x, groundY + 0.10, center.z, 1.8, 0.34, 0.0);
            }

            AABB zone = new AABB(center.x - wave.hitRadius, groundY - 1.0, center.z - wave.hitRadius,
                center.x + wave.hitRadius, groundY + 3.0, center.z + wave.hitRadius);
            for (Player player : level.getEntitiesOfClass(Player.class, zone,
                p -> p.isAlive() && !p.isSpectator() && !p.getAbilities().instabuild)) {
                UUID id = player.getUUID();
                if (wave.hitPlayers.contains(id)) continue;

                // Intentionally dodgeable: a committed jump over the travelling ground front wins.
                boolean airborneDodge = !player.onGround() && player.getY() > groundY + 0.75;
                if (airborneDodge) continue;

                Vec3 away = player.position().subtract(center).multiply(1.0, 0.0, 1.0);
                if (away.lengthSqr() < 1.0e-4) away = wave.direction;
                away = away.normalize();
                Vec3 pushDir = wave.direction.scale(0.72).add(away.scale(0.28)).normalize();
                player.push(pushDir.x * wave.push, wave.sprinting ? 0.10 : 0.14, pushDir.z * wave.push);
                capCrystalPlayerLift(player, wave.sprinting ? 0.16 : 0.20);
                wave.hitPlayers.add(id);
            }
        }
    }

    /** Exact-velocity custom-particle path copied from the Hydra VFX protocol; never vanilla particles. */
    private void sendEncodedParticle(ServerLevel level, net.minecraft.core.particles.SimpleParticleType type,
                                     double x, double y, double z, double encodedX, double encodedY, double encodedZ) {
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() && !player.isSpectator()) continue;
            double dx = player.getX() - x;
            double dy = player.getY() - y;
            double dz = player.getZ() - z;
            if (dx * dx + dy * dy + dz * dz > 192.0 * 192.0) continue;
            level.sendParticles(player, type, true, x, y, z, 0, encodedX, encodedY, encodedZ, 1.0);
        }
    }

    private static final class ThunderMeteorStrike {
        final Vec3 center;
        final long impactGameTime;
        final double radius;

        ThunderMeteorStrike(Vec3 center, long impactGameTime, double radius) {
            this.center = center;
            this.impactGameTime = impactGameTime;
            this.radius = radius;
        }
    }

    private static final class ThunderProjectileStrike {
        final Vec3 impact;
        final long impactGameTime;
        final float damageScale;
        final double radius;
        final int impactEffect;

        ThunderProjectileStrike(Vec3 impact, long impactGameTime, float damageScale) {
            this(impact, impactGameTime, damageScale, 3.6, ThunderRenderVfxPayload.PROJECTILE_IMPACT);
        }

        ThunderProjectileStrike(Vec3 impact, long impactGameTime, float damageScale, double radius, int impactEffect) {
            this.impact = impact;
            this.impactGameTime = impactGameTime;
            this.damageScale = damageScale;
            this.radius = radius;
            this.impactEffect = impactEffect;
        }
    }

    private static final class ThunderRealityBlock {
        final BlockPos original;
        final BlockState state;
        boolean disabled;

        ThunderRealityBlock(BlockPos original, BlockState state) {
            this.original = original;
            this.state = state;
        }
    }

    private static final class ThunderRealityZone {
        final Vec3 center;
        final int liftHeight;
        final List<ThunderRealityBlock> blocks;
        int currentOffset;
        int age;

        ThunderRealityZone(Vec3 center, int liftHeight, List<ThunderRealityBlock> blocks) {
            this.center = center;
            this.liftHeight = liftHeight;
            this.blocks = blocks;
        }
    }

    private static final class ThunderDelayedBurst {
        final Vec3 center;
        final Vec3 skyOrigin;
        final long detonateGameTime;
        final double radius;
        final float damageScale;

        ThunderDelayedBurst(Vec3 center, Vec3 skyOrigin, long detonateGameTime, double radius, float damageScale) {
            this.center = center;
            this.skyOrigin = skyOrigin;
            this.detonateGameTime = detonateGameTime;
            this.radius = radius;
            this.damageScale = damageScale;
        }
    }

    private static final class GroundRepulsionWave {
        final Vec3 origin;
        final Vec3 direction;
        final boolean sprinting;
        final double speed;
        final double hitRadius;
        final double push;
        final double visualScale;
        final int maxAge;
        final Set<UUID> hitPlayers = new HashSet<>();
        int age;

        GroundRepulsionWave(Vec3 origin, Vec3 direction, boolean sprinting) {
            this.origin = origin;
            this.direction = direction;
            this.sprinting = sprinting;
            this.speed = sprinting ? 1.95 : 1.28;
            this.hitRadius = sprinting ? 5.4 : 3.7;
            this.push = sprinting ? 1.10 : 1.18;
            this.visualScale = sprinting ? 5.4 : 3.25;
            this.maxAge = sprinting ? 15 : 13;
        }
    }

    private int wakeTicks() { return dragonKind == DragonKind.CRYSTAL ? 24 : 21; }

    private void transitionTo(DragonBossState state) {
        entityData.set(BOSS_STATE, state.id());
        if (state != DragonBossState.GROUND) {
            clearCrystalCharge(false);
            entityData.set(GROUND_SPRINTING, false);
            if (dragonKind == DragonKind.CRYSTAL) entityData.set(CRYSTAL_GROUND_TECHNIQUE, 0);
        }
        stateTicks = 0;
        if (state != DragonBossState.DIVING) diveTarget = Vec3.ZERO;
        if (dragonKind == DragonKind.THUNDER && state != DragonBossState.GROUND) entityData.set(THUNDER_GROUND_MODE, 0);
    }

    @Override
    protected void tickDeath() {
        customDeathTicks++;
        if (!deathAnimationStarted) {
            deathAnimationStarted = true;
            triggerAnim(dragonKind == DragonKind.THUNDER ? "thunder_master" : "locomotion", "death");
            setNoGravity(false);
            getNavigation().stop();
            bossEvent.setVisible(false);
            if (!level().isClientSide && level() instanceof ServerLevel serverLevel) {
                restoreThunderRealityZones(serverLevel);
                thunderDelayedBursts.clear();
            }
        }
        setDeltaMovement(getDeltaMovement().multiply(0.86, 0.92, 0.86));
        // Thunder's authored Blockbench death clip is ~3.019 s (~60 ticks). Let the full pose finish
        // before the final detonation, then keep the entity around for a few ticks so the world-space
        // nova is visible instead of disappearing on the exact same frame.
        int explosionTick = dragonKind == DragonKind.THUNDER ? 61 : 45;
        int removalTick = dragonKind == DragonKind.THUNDER ? 68 : 46;
        if (!level().isClientSide && customDeathTicks >= explosionTick && !deathExplosionFired) {
            deathExplosionFired = true;
            if (level() instanceof ServerLevel serverLevel) {
                if (dragonKind == DragonKind.CRYSTAL) performCrystalFinalDeathExplosion(serverLevel);
                else performThunderFinalDeathExplosion(serverLevel);
            }
        }
        if (customDeathTicks >= removalTick && !level().isClientSide) remove(Entity.RemovalReason.KILLED);
    }

    /**
     * Crystal final detonation: five world-space expanding bursts at the exact disappearance point.
     * Gameplay damage is resolved once at x5 base damage so overlapping visual rings cannot multi-hit.
     * Terrain is never modified.
     */
    private void performCrystalFinalDeathExplosion(ServerLevel level) {
        Vec3 center = position().add(0.0, Math.max(1.2, getBbHeight() * 0.34), 0.0);
        final double maxRadius = 27.5;
        final double pushStrength = 5.0;
        final double rawDamage = Math.min(LIVE_STAT_ENGINE_MAX, Math.max(1.0, liveAttackDamage()) * 5.0);

        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.getAbilities().instabuild) continue;
            Vec3 delta = player.position().subtract(center);
            double distance = delta.length();
            if (distance > maxRadius) continue;
            double falloff = Math.max(0.18, 1.0 - distance / maxRadius);
            float damage = (float) Math.min((double) Float.MAX_VALUE / 8.0, rawDamage * falloff);
            player.hurt(level.damageSources().mobAttack(this), crystalScaledLegacyDamage(damage));
            Vec3 horizontal = new Vec3(delta.x, 0.0, delta.z);
            if (horizontal.lengthSqr() < 1.0e-6) horizontal = new Vec3(1.0, 0.0, 0.0);
            horizontal = horizontal.normalize();
            double power = pushStrength * (0.45 + 0.55 * falloff);
            player.push(horizontal.x * power, 0.16 + 0.08 * falloff, horizontal.z * power);
            capCrystalPlayerLift(player, 0.24);
            player.hurtMarked = true;
        }

        // Five distinct world-space blast rings. These are not fullscreen/post-process shockwaves.
        for (int i = 0; i < 5; i++) {
            double radius = 5.5 + i * 5.5;
            DragonVfxDispatcher.arena(this, DragonAttackVfxPayload.CATACLYSM,
                CrystalArenaVfxPayload.IMPACT, CrystalArenaVfxPayload.STYLE_OVERCHARGED,
                center, radius, 12 + i * 3, 0.72f + i * 0.12f);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z,
            5, 1.8, 1.2, 1.8, 0.02);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z,
            90, 6.0, 3.2, 6.0, 0.32);
        level.playSound(null, center.x, center.y, center.z, DragonBossSounds.CRYSTAL_EXPLOSION_HEAVY,
            SoundSource.HOSTILE, 1.35f, 0.72f);
    }

    /**
     * Thunder final detonation. Mirrors Crystal's lethal farewell, but keeps Thunder's own
     * purple/blue reality-lightning identity and does not modify terrain or spawn vanilla particles.
     */
    private void performThunderFinalDeathExplosion(ServerLevel level) {
        Vec3 center = position().add(0.0, Math.max(1.4, getBbHeight() * 0.38), 0.0);
        final double maxRadius = 29.0;
        final double pushStrength = 4.4;
        final double rawDamage = Math.min(LIVE_STAT_ENGINE_MAX, Math.max(1.0, liveAttackDamage()) * 5.0);

        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.getAbilities().instabuild) continue;
            Vec3 delta = player.position().subtract(center);
            double distance = delta.length();
            if (distance > maxRadius) continue;
            double falloff = Math.max(0.18, 1.0 - distance / maxRadius);
            float damage = (float) Math.min((double) Float.MAX_VALUE / 8.0, rawDamage * falloff);
            player.hurt(level.damageSources().mobAttack(this), damage);

            Vec3 horizontal = new Vec3(delta.x, 0.0, delta.z);
            if (horizontal.lengthSqr() < 1.0e-6) horizontal = new Vec3(1.0, 0.0, 0.0);
            horizontal = horizontal.normalize();
            double power = pushStrength * (0.42 + 0.58 * falloff);
            player.push(horizontal.x * power, 0.18 + 0.08 * falloff, horizontal.z * power);
            player.hurtMarked = true;
        }

        // Layered GPU/world-space death VFX: dense core + expanding nova + six reality spokes.
        // Thunder intentionally avoids vanilla particles here so the finale matches the rest of R83.
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.CATACLYSM_CORE,
            center, center, 32, 3.0f, random.nextInt());
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.NOVA_SPHERE,
            center, center, 38, 3.0f, random.nextInt());
        DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.ORBITAL_HALO,
            center, center, 36, 2.75f, random.nextInt());

        for (int i = 0; i < 6; i++) {
            double angle = Math.PI * 2.0 * i / 6.0;
            Vec3 edge = center.add(Math.cos(angle) * maxRadius, 0.3 + (i & 1) * 1.4, Math.sin(angle) * maxRadius);
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.REALITY_WAVE,
                center, edge, 24 + i * 2, 2.35f + i * 0.08f, random.nextInt());
            DragonVfxDispatcher.thunder(this, ThunderRenderVfxPayload.ARC_LANCE,
                center.add(0.0, 5.0, 0.0), edge, 16 + i, 1.95f, random.nextInt());
        }

        playThunderAttackSfx(level, center.x, center.y, center.z, DragonBossSounds.THUNDER_ATTACK, 0.95f, 0.64f);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("DragonBossState", bossState().id());
        tag.putBoolean("DragonAutoAI", isAutoAiEnabled());
        tag.putBoolean("CrystalMultiTarget", isCrystalMultiTargetEnabled());
        tag.putBoolean("CrystalNoDelay", isCrystalNoDelayEnabled());
        tag.putFloat("DragonLiveAttackDamage", (float) liveAttackDamage());
        tag.putBoolean("BossConfigApplied", serverSpawnConfigInitialized);
        tag.putDouble("BossCfgFlightSpeed", configuredFlightSpeed);
        tag.putDouble("BossCfgFlightHeight", configuredFlightHeight);
        tag.putDouble("BossCfgOrbitRadius", configuredOrbitRadius);
        tag.putDouble("BossCfgTargetRange", configuredTargetRange);
        tag.putInt("BossCfgMaxConcurrent", configuredMaxConcurrentAttacks);
        tag.putBoolean("BossCfgPanelFeedback", configuredPanelFeedback);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("DragonBossState")) entityData.set(BOSS_STATE, DragonBossState.byId(tag.getInt("DragonBossState")).id());
        else entityData.set(BOSS_STATE, DragonBossState.SLEEPING.id());
        entityData.set(AUTO_AI, !tag.contains("DragonAutoAI") || tag.getBoolean("DragonAutoAI"));
        entityData.set(CRYSTAL_MULTI_TARGET, !tag.contains("CrystalMultiTarget") || tag.getBoolean("CrystalMultiTarget"));
        entityData.set(CRYSTAL_NO_DELAY, tag.contains("CrystalNoDelay") && tag.getBoolean("CrystalNoDelay"));
        if (tag.contains("DragonLiveAttackDamage")) {
            setLiveAttackDamage(tag.getFloat("DragonLiveAttackDamage"));
        } else {
            setLiveAttackDamage(dragonKind.attackDamage());
        }
        if (tag.contains("BossConfigApplied") && tag.getBoolean("BossConfigApplied")) {
            serverSpawnConfigInitialized = true;
            configuredFlightSpeed = tag.contains("BossCfgFlightSpeed") ? tag.getDouble("BossCfgFlightSpeed") : dragonKind.flightSpeed();
            configuredFlightHeight = tag.contains("BossCfgFlightHeight") ? tag.getDouble("BossCfgFlightHeight") : (dragonKind == DragonKind.THUNDER ? 34.0 : 40.0);
            configuredOrbitRadius = tag.contains("BossCfgOrbitRadius") ? tag.getDouble("BossCfgOrbitRadius") : (dragonKind == DragonKind.THUNDER ? 23.0 : 31.0);
            configuredTargetRange = tag.contains("BossCfgTargetRange") ? tag.getDouble("BossCfgTargetRange") : 160.0;
            configuredMaxConcurrentAttacks = tag.contains("BossCfgMaxConcurrent") ? tag.getInt("BossCfgMaxConcurrent") : (dragonKind == DragonKind.THUNDER ? 3 : 2);
            configuredPanelFeedback = tag.contains("BossCfgPanelFeedback") && tag.getBoolean("BossCfgPanelFeedback");
        } else {
            serverSpawnConfigInitialized = false;
        }
        entityData.set(GROUND_SPRINTING, false);
        entityData.set(THUNDER_ACTION_PHASE, 0);
        entityData.set(THUNDER_GROUND_MODE, 0);
        thunderMeteorStrikes.clear();
        thunderProjectileStrikes.clear();
        thunderRealityZones.clear();
        thunderDelayedBursts.clear();
        thunderLockedActionPosition = Vec3.ZERO;
        crystalGroundWaves.clear();
        clearAction();
        stateTicks = 0;
        bossEvent.setVisible(isAlive() && bossState() != DragonBossState.SLEEPING);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return isSleepingBoss() ? null : DragonBossSounds.IDLE;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return DragonBossSounds.HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return DragonBossSounds.DEATH;
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // Boss loot will be authored separately; importing the Add-On must not silently duplicate its loot tables.
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        crystalGroundWaves.clear();
        crystalArenaStrikes.clear();
        thunderMeteorStrikes.clear();
        thunderProjectileStrikes.clear();
        if (!level().isClientSide && level() instanceof ServerLevel serverLevel) {
            restoreThunderRealityZones(serverLevel);
        } else {
            thunderRealityZones.clear();
        }
        thunderDelayedBursts.clear();
        thunderLockedActionPosition = Vec3.ZERO;
        bossEvent.removeAllPlayers();
        super.remove(reason);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        if (dragonKind == DragonKind.THUNDER) {
            // R82: one authoritative controller owns the Thunder rig. GeckoLib warns that two
            // concurrent controllers touching the same bone produce visual conflicts; the imported
            // Blockbench fly/up/down/mouth clips overlap body, neck, head and tail bones. The JSON
            // now contains deterministic composite clips so wing flight remains present without
            // controller-vs-controller bone fighting.
            AnimationController<AbstractDragonBossEntity> thunderMaster = new AnimationController<>(
                this, "thunder_master", 0, state -> {
                    int phase = thunderActionPhase();
                    if (phase == 6) return state.setAndContinue(THUNDER_RAGE_FORWARD);
                    if (phase == 7) return state.setAndContinue(THUNDER_RAGE_HOLD);
                    if (phase == 8) return state.setAndContinue(THUNDER_RAGE_REVERSE);

                    DragonBossState current = bossState();
                    if (current == DragonBossState.FLYING) {
                        if (phase == 1) return state.setAndContinue(THUNDER_ATTACK_START);
                        if (phase == 2) return state.setAndContinue(THUNDER_ATTACK_HOLD);
                        if (phase == 3) return state.setAndContinue(THUNDER_ATTACK_STOP);
                        if (phase == 5) return state.setAndContinue(THUNDER_PROJECTILE_FLY);
                    }
                    if (current == DragonBossState.GROUND && phase == 4) {
                        return state.setAndContinue(THUNDER_PROJECTILE_GROUND);
                    }

                    RawAnimation selected = switch (current) {
                        case SLEEPING -> THUNDER_SLEEP;
                        case WAKING -> THUNDER_WAKE;
                        case DIVING -> THUNDER_DIVE;
                        case TAKEOFF -> THUNDER_FLY_UP;
                        case LANDING -> THUNDER_FLY_DOWN;
                        case FLYING -> THUNDER_FLY;
                        case GROUND -> horizontalSpeedSqr() > 0.008 ? THUNDER_RUN : THUNDER_IDLE;
                    };
                    return state.setAndContinue(selected);
                });
            thunderMaster.triggerableAnim("death", THUNDER_DEATH);
            controllers.add(thunderMaster);
            return;
        }

        AnimationController<AbstractDragonBossEntity> locomotion = new AnimationController<>(
            this, "locomotion", 0, state -> {
                DragonBossState current = bossState();
                RawAnimation selected = switch (current) {
                    case SLEEPING -> CRYSTAL_SLEEP;
                    case DIVING -> CRYSTAL_DIVE;
                    case WAKING -> CRYSTAL_WAKE;
                    case TAKEOFF, FLYING, LANDING -> CRYSTAL_FLY;
                    case GROUND -> {
                        if (isCrystalCharging()) yield isGroundSprinting() ? CRYSTAL_SPRINT : CRYSTAL_WALK;
                        int manual = crystalGroundTechnique();
                        if (manual == 1) yield CRYSTAL_IDLE;
                        if (horizontalSpeedSqr() > 0.010) yield isGroundSprinting() ? CRYSTAL_SPRINT : CRYSTAL_WALK;
                        yield CRYSTAL_IDLE;
                    }
                };
                return state.setAndContinue(selected);
            });
        locomotion.triggerableAnim("death", CRYSTAL_DEATH);
        controllers.add(locomotion);

        AnimationController<AbstractDragonBossEntity> action = new AnimationController<>(this, "action", 0, state -> PlayState.STOP);
        action.triggerableAnim("projectile_fly", CRYSTAL_PROJECTILE_FLY);
        controllers.add(action);
    }

    private double horizontalSpeedSqr() {
        Vec3 v = getDeltaMovement();
        return v.x * v.x + v.z * v.z;
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
}
