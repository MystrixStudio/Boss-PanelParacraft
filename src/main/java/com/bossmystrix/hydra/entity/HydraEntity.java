package com.bossmystrix.hydra.entity;

import com.bossmystrix.config.BossConfigManager;
import com.bossmystrix.hydra.combat.HydraCombatController;
import com.bossmystrix.hydra.config.HydraServerStatsProfile;
import com.bossmystrix.hydra.combat.HydraSummonTargeting;
import com.bossmystrix.hydra.control.HydraControlAction;
import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.generated.GeneratedCombatAnchors;
import com.bossmystrix.hydra.registry.ModEntities;
import com.bossmystrix.hydra.registry.ModSounds;
import com.bossmystrix.hydra.network.HydraAttackVfxPayload;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import com.bossmystrix.hydra.network.HydraVfxDispatcher;
import com.bossmystrix.hydra.util.HydraMath;
import com.bossmystrix.hydra.util.HydraScale;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class HydraEntity extends Monster implements GeoEntity {
    private static final EntityDataAccessor<Boolean> HEAD_1_MISSING = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> HEAD_3_MISSING = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> HEAD_5_MISSING = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> TURN_DIRECTION = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHAKE_SERIAL = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHAKE_RADIUS = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHAKE_POWER = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHAKE_DURATION = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ADMIN_AI_PAUSED = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DAMAGE_SCALE = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SUMMON_HEALTH_SCALE = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SUMMON_DAMAGE_SCALE = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SUMMON_ARMOR_SCALE = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> ROAR_IMPULSE = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.FLOAT);
    // R47: synchronized final-corpse state so clients/chunk reloads select death_idle immediately.
    private static final EntityDataAccessor<Boolean> CORPSE_SETTLED = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.BOOLEAN);
    private static final float REFERENCE_BITE_DAMAGE = 14.0f;

    // R9 uses one persistent controller per disjoint rig partition. No two controllers write the
    // same bones, so GeckoLib can cross-fade attacks back into the authored idle/passive motion
    // instead of snapping through the model bind pose.
    private static final RawAnimation IDLE_BODY = RawAnimation.begin().thenLoop("animation.hydra.idle");
    private static final RawAnimation PASSIVE_HEAD_1 = RawAnimation.begin().thenLoop("animation.hydra.layer.passive_head_1");
    private static final RawAnimation PASSIVE_HEAD_2 = RawAnimation.begin().thenLoop("animation.hydra.layer.passive_head_2");
    private static final RawAnimation PASSIVE_HEAD_3 = RawAnimation.begin().thenLoop("animation.hydra.layer.passive_head_3");
    private static final RawAnimation PASSIVE_HEAD_4 = RawAnimation.begin().thenLoop("animation.hydra.layer.passive_head_4");
    private static final RawAnimation PASSIVE_HEAD_5 = RawAnimation.begin().thenLoop("animation.hydra.layer.passive_head_5");
    private static final RawAnimation PASSIVE_TAIL = RawAnimation.begin().thenLoop("animation.hydra.layer.passive_tail");
    private static final RawAnimation TURN_LEFT = RawAnimation.begin().thenLoop("animation.hydra.turn_left");
    private static final RawAnimation TURN_RIGHT = RawAnimation.begin().thenLoop("animation.hydra.turn_right");
    // R47: static snapshots sampled from the authored death pose at exactly 4.5 seconds.
    private static final RawAnimation DEATH_IDLE_BODY = RawAnimation.begin().thenLoop("animation.hydra.layer.death_idle_body");
    private static final RawAnimation DEATH_IDLE_HEAD_1 = RawAnimation.begin().thenLoop("animation.hydra.layer.death_idle_head_1");
    private static final RawAnimation DEATH_IDLE_HEAD_2 = RawAnimation.begin().thenLoop("animation.hydra.layer.death_idle_head_2");
    private static final RawAnimation DEATH_IDLE_HEAD_3 = RawAnimation.begin().thenLoop("animation.hydra.layer.death_idle_head_3");
    private static final RawAnimation DEATH_IDLE_HEAD_4 = RawAnimation.begin().thenLoop("animation.hydra.layer.death_idle_head_4");
    private static final RawAnimation DEATH_IDLE_HEAD_5 = RawAnimation.begin().thenLoop("animation.hydra.layer.death_idle_head_5");
    private static final RawAnimation DEATH_IDLE_TAIL = RawAnimation.begin().thenLoop("animation.hydra.layer.death_idle_tail");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final HydraCombatController combat = new HydraCombatController(this);
    private final HydraMultipartController multipart = new HydraMultipartController(this, combat);

    private boolean combatStarted;
    private boolean serverStatsProfileInitialized;
    private int customDeathTicks;
    private boolean deathAnimationStarted;
    private int head1BleedTicks, head3BleedTicks, head5BleedTicks;
    private boolean debugFaulted;
    private String debugFaultId = "";
    private int debugFaultCount;
    private String debugLastAnimationController = "none";
    private String debugLastAnimationTrigger = "none";
    private long debugLastAnimationTick = -1;
    private Vec3 routedDamageHitPos;
    // Prevent one AoE/explosion from being multiplied by all R13 multipart proxies in the same tick.
    private long lastMultipartDamageTick = Long.MIN_VALUE;
    private int lastMultipartDirectEntityId = Integer.MIN_VALUE;
    private String lastMultipartDamageType = "";

    public HydraEntity(EntityType<? extends HydraEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        this.setPersistenceRequired();
        this.setSilent(true);
        this.setCustomName(Component.literal("Hydra"));
        this.setCustomNameVisible(false);

        // R23 rendering fix: the physical owner AABB is deliberately small (R13), while the
        // GeckoLib model extends many blocks beyond it. Vanilla frustum culling only sees the
        // owner AABB and can therefore hide visible heads/tail when the camera points above the
        // boss. noCulling is evaluated client-side too because this constructor runs for the
        // tracked client entity, so the full rig is no longer incorrectly clipped.
        this.noCulling = true;

        HydraDiagnostics.registerHydra(this);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 4_000_000.0)
            .add(Attributes.ATTACK_DAMAGE, REFERENCE_BITE_DAMAGE)
            .add(Attributes.MOVEMENT_SPEED, 0.0)
            .add(Attributes.FOLLOW_RANGE, 32.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    /**
     * R23: keep the giant visual rig renderable for the complete 64-chunk EntityType tracking
     * radius (64 * 16 = 1024 blocks). Vanilla derives render distance from the tiny R13 owner
     * AABB, which made the Hydra vanish far earlier than its network tracking range.
     */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        final double maxRenderDistance = 64.0 * 16.0;
        return distance < maxRenderDistance * maxRenderDistance;
    }

    @Override
    protected void registerGoals() {
        // Intentionally empty. The source MythicMob cleared all vanilla goals; HydraCombatController is authoritative.
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(HEAD_1_MISSING, false);
        builder.define(HEAD_3_MISSING, false);
        builder.define(HEAD_5_MISSING, false);
        builder.define(TURN_DIRECTION, 0);
        builder.define(SHAKE_SERIAL, 0);
        builder.define(SHAKE_RADIUS, 0);
        builder.define(SHAKE_POWER, 0);
        builder.define(SHAKE_DURATION, 0);
        builder.define(ADMIN_AI_PAUSED, false);
        builder.define(DAMAGE_SCALE, 1.0f);
        builder.define(SUMMON_HEALTH_SCALE, 1.0f);
        builder.define(SUMMON_DAMAGE_SCALE, 1.0f);
        builder.define(SUMMON_ARMOR_SCALE, 1.0f);
        builder.define(ROAR_IMPULSE, 5.0f);
        builder.define(CORPSE_SETTLED, false);
    }

    @Override
    public void tick() {
        super.tick();
        // R48: panel tuning is a persistent world/server profile. New or legacy-uninitialized
        // Hydra entities receive it exactly once; chunk reloads retain their already-saved stats.
        if (!level().isClientSide && !serverStatsProfileInitialized && level() instanceof ServerLevel serverLevel) {
            HydraServerStatsProfile.applyToFreshSpawn(serverLevel.getServer(), this);
            serverStatsProfileInitialized = true;
        }
        // Mythic source applies velocity{m=set;x=0;y=-1;z=0} every tick.
        this.setDeltaMovement(0, -1, 0);
        this.setXRot(0);
        this.yBodyRot = this.getYRot();
        this.yHeadRot = this.getYRot();

        if (!(level() instanceof ServerLevel level)) return;

        if (this.isAlive()) {
            long multipartStart = System.nanoTime();
            try {
                multipart.tick(level);
            } catch (Exception ex) {
                HydraDiagnostics.error("HITBOX_TICK", "Hydra multipart hurtbox update failed", ex, this);
            } finally {
                HydraDiagnostics.performance("HydraMultipartController.tick", System.nanoTime() - multipartStart, this);
            }
        }

        if (this.isAlive() && !debugFaulted) {
            long debugStart = System.nanoTime();
            try {
                long section = System.nanoTime();
                combat.tick(level);
                HydraDiagnostics.performance("HydraCombatController.tick", System.nanoTime() - section, this);

                section = System.nanoTime();
                repelNearby(level);
                HydraDiagnostics.performance("HydraEntity.repelNearby", System.nanoTime() - section, this);

                section = System.nanoTime();
                HydraSummonTargeting.tick(level, this);
                HydraDiagnostics.performance("HydraSummonTargeting.tick", System.nanoTime() - section, this);

                section = System.nanoTime();
                tickStumpBleeding(level);
                HydraDiagnostics.performance("HydraEntity.tickStumpBleeding", System.nanoTime() - section, this);
            } catch (Exception ex) {
                debugFaultCount++;
                debugFaulted = true;
                debugFaultId = HydraDiagnostics.error("HYDRA_TICK",
                    "Hydra custom tick failed; this instance was quarantined. Use /bossmystrix debug recover near it to retry.",
                    ex, this);
            } finally {
                HydraDiagnostics.performance("HydraEntity.customTick", System.nanoTime() - debugStart, this);
            }
        }

        // R45 corpse persistence: after the authored death animation reaches its final frame the
        // Hydra remains in-world until an OP explicitly removes it. A bounded server-side repulsion
        // volume keeps players from walking through the giant fallen model without turning the
        // decorative multipart hurtboxes into combat targets.
        if (!this.isAlive() && isCorpseSettled()) {
            repelCorpsePlayers(level);
        }
    }

    private void repelNearby(ServerLevel level) {
        AABB box = getBoundingBox().inflate(5.0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this && e.isAlive())) {
            if (e.distanceToSqr(this) > 25.0) continue;
            Vec3 away = HydraMath.horizontalAway(this, e);
            e.setDeltaMovement(e.getDeltaMovement().add(away.scale(.3)).add(0, -.1, 0));
            e.hurtMarked = true;
        }
    }

    /**
     * Soft collision for the persistent corpse. The final death pose is much larger than vanilla
     * EntityDimensions, so five overlapping body volumes approximate the fallen x3 torso. This is
     * intentionally knockback-only: no damage, no packet spam and no per-world entity scan.
     */
    private void repelCorpsePlayers(ServerLevel level) {
        final double halfWidth = HydraScale.distance(2.35);
        final double halfHeight = HydraScale.distance(1.45);
        final double push = 0.72;
        final double[] localZ = {-3.4, -1.7, 0.0, 1.7, 3.4};

        for (double z : localZ) {
            Vec3 center = HydraMath.localToWorld(this, new Vec3(0.0, 0.75, z));
            AABB volume = new AABB(
                center.x - halfWidth, getY() - 0.35, center.z - halfWidth,
                center.x + halfWidth, getY() + halfHeight, center.z + halfWidth
            );
            for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, volume,
                p -> p.isAlive() && !p.isSpectator())) {
                Vec3 away = player.position().subtract(center).multiply(1.0, 0.0, 1.0);
                if (away.lengthSqr() < 1.0e-6) away = HydraMath.horizontalAway(this, player);
                else away = away.normalize();
                player.setDeltaMovement(
                    Math.abs(player.getDeltaMovement().x) > push ? player.getDeltaMovement().x : away.x * push,
                    Math.max(player.getDeltaMovement().y, 0.16),
                    Math.abs(player.getDeltaMovement().z) > push ? player.getDeltaMovement().z : away.z * push
                );
                player.hurtMarked = true;
            }
        }
    }

    /**
     * R16: the leap-turn is a scripted 20-block vertical arc. The boss is immune to fall damage
     * so the authored landing can never self-damage because of server collision/fall-distance state.
     */
    @Override
    public boolean causeFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source)) return false;
        if (source.getEntity() != null && source.getEntity().distanceToSqr(this) > HydraScale.distance(32.0) * HydraScale.distance(32.0)) return false; // MaxCombatDistance
        boolean result = super.hurt(source, amount);
        if (!result || !(level() instanceof ServerLevel level)) return result;

        if (source.getEntity() != null) combat.addThreat(source.getEntity(), amount);
        HydraDiagnostics.event("DAMAGE", "Hydra #" + getId() + " took " + amount + " damage from "
            + (source.getEntity() == null ? source.getMsgId() : source.getEntity().getName().getString()) + " -> health=" + getHealth() + "/" + getMaxHealth());
        float hitPitch = .9f + random.nextFloat() * .2f;
        level.playSound(null, getX(), getY(), getZ(), ModSounds.HIT, SoundSource.HOSTILE, 1f, hitPitch);
        HydraDiagnostics.event("SOUND", "Hydra #" + getId() + " hit sound=" + ModSounds.HIT.getLocation()
            + " volume=1.0 pitch=" + String.format("%.3f", hitPitch));

        // Source pack uses magenta-concrete block fragments for both melee and projectile blood FX.
        Vec3 bloodPos = routedDamageHitPos != null ? routedDamageHitPos
            : source.getEntity() != null
                ? source.getEntity().position().add(source.getEntity().getLookAngle().scale(1.25)).add(0, 1.6, 0)
                : position().add(0, 3.2, 0);
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.MAGENTA_CONCRETE.defaultBlockState()),
            bloodPos.x, bloodPos.y, bloodPos.z, 10, .15, .15, .15, .05);

        combat.tryBreakRandomHead(level);
        return true;
    }

    /** Damage entrypoint for R13 child hurtboxes. */
    public boolean hurtFromPart(HydraPartEntity part, DamageSource source, float amount) {
        HydraPartType type = part.partType();
        if (type.isHeadPart() && isHeadMissing(type.head())) return false;

        // Multipart entities must not multiply explosions/AoE by the number of proxies touched.
        long now = level().getGameTime();
        Entity direct = source.getDirectEntity();
        int directId = direct != null ? direct.getId() : source.getEntity() != null ? source.getEntity().getId() : -1;
        String damageType = source.getMsgId();
        if (now == lastMultipartDamageTick && directId == lastMultipartDirectEntityId && damageType.equals(lastMultipartDamageType)) {
            HydraDiagnostics.event("PART_HIT_DEDUP", "Hydra #" + getId() + " ignored duplicate multipart damage on "
                + type.debugName() + " source=" + damageType + " direct=" + directId);
            return false;
        }
        lastMultipartDamageTick = now;
        lastMultipartDirectEntityId = directId;
        lastMultipartDamageType = damageType;

        routedDamageHitPos = part.center();
        try {
            boolean result = hurt(source, amount);
            if (result) HydraDiagnostics.event("PART_HIT", "Hydra #" + getId() + " part=" + type.debugName()
                + " proxy#" + part.getId() + " damage=" + String.format("%.2f", amount));
            return result;
        } finally {
            routedDamageHitPos = null;
        }
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.IN_WALL)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        // Deliberately no ServerBossEvent: the client renders HydraBossHud from synced entity health.
        super.startSeenByPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        multipart.removeAll();
        super.remove(reason);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        return InteractionResult.FAIL; // MythicMobs CancelEvent ~onInteract
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // PreventOtherDrops: true
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return null; // custom hit sound is played in hurt(), matching the pack.
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null; // custom death timeline below.
    }

    @Override
    protected void tickDeath() {
        customDeathTicks++;
        if (!deathAnimationStarted) {
            deathAnimationStarted = true;
            if (level() instanceof ServerLevel level) {
                triggerBody("death");
                HydraVfxDispatcher.attackNearby(this, HydraAttackVfxPayload.DEATH, 0, 105, 1.10f, 96.0);
                HydraVfxDispatcher.screenNearby(this, HydraScreenFxPayload.corruption(20, 0.72f), 72.0);
                float deathPitch = 1.0f + random.nextFloat() * .1f;
                level.playSound(null, getX(), getY(), getZ(), ModSounds.DEATH, SoundSource.HOSTILE, 5f, deathPitch);
                HydraDiagnostics.event("SOUND", "Hydra #" + getId() + " death sound=" + ModSounds.DEATH.getLocation()
                    + " volume=5.0 pitch=" + String.format("%.3f", deathPitch));
                pulseShake(32, .55f, 4);
            }
        }
        if (level() instanceof ServerLevel level) {
            if (customDeathTicks == 50) {
                float landPitch = 1.0f + random.nextFloat() * .1f;
                level.playSound(null, getX(), getY(), getZ(), ModSounds.LAND, SoundSource.HOSTILE, 5f, landPitch);
                HydraDiagnostics.event("SOUND", "Hydra #" + getId() + " death-land sound=" + ModSounds.LAND.getLocation()
                    + " volume=5.0 pitch=" + String.format("%.3f", landPitch));
                pulseShake(32, 1.0f, 4);
                HydraVfxDispatcher.attackNearby(this, HydraAttackVfxPayload.LANDING, 0, 30, 1.05f, 80.0);
                HydraVfxDispatcher.screenNearby(this, HydraScreenFxPayload.impact(10, 0.85f), 64.0);
            }
            if (customDeathTicks == 60 || customDeathTicks == 70) pulseShake(32, .45f, 4);
            if (customDeathTicks == 90) {
                // R47: at exactly 4.5 seconds (90 ticks), switch every rig partition to a
                // dedicated static death_idle clip sampled from this exact Blockbench pose.
                // This is stronger than trigger hold: fallback idle controllers can never reclaim the bones.
                setCorpseSettled(true);
                HydraDiagnostics.event("CORPSE", "Hydra #" + getId()
                    + " frozen at death timeline 4.5s; awaiting OP removal");
            }
        }
        if (customDeathTicks >= 90) {
            customDeathTicks = 90;
            if (!level().isClientSide) setCorpseSettled(true);
            setDeltaMovement(Vec3.ZERO);
        }
    }

    public void breakHead(ServerLevel level, int head) {
        if (isHeadMissing(head)) return;

        // ModelEngine keeps one armature and only swaps/hides mesh parts. Before changing
        // the visual mask, terminate any transient animation that owns the severed chain
        // so GeckoLib cannot carry a bite/flame snapshot across the mesh swap.
        combat.cancelHeadAction(head);
        stopHeadAnimations(head);
        setTurnDirection(0);

        setHeadMissing(head, true);
        multipart.removeHead(head);
        setBleedTicks(head, 600);
        combat.startMultipartHeadBreak();
        triggerBody("head_break");
        HydraVfxDispatcher.attackNearby(this, HydraAttackVfxPayload.HEAD_BREAK, head, 36, 1.25f, 72.0);
        HydraVfxDispatcher.screenNearby(this, HydraScreenFxPayload.corruption(12, 0.52f), 56.0);
        float dismemberPitch = 1.0f + random.nextFloat() * .1f;
        level.playSound(null, getX(), getY(), getZ(), ModSounds.DISMEMBER_HEAD, SoundSource.HOSTILE, 5f, dismemberPitch);
        HydraDiagnostics.event("SOUND", "Hydra #" + getId() + " dismember head=" + head + " sound="
            + ModSounds.DISMEMBER_HEAD.getLocation() + " volume=5.0 pitch=" + String.format("%.3f", dismemberPitch));
        pulseShake(16, .55f, 4);
        HydraDiagnostics.event("HEAD_BREAK", "Hydra #" + getId() + " lost head " + head
            + " at health=" + getHealth() + "/" + getMaxHealth() + " headMask=" + getHeadMask());

        Vec3 local = GeneratedCombatAnchors.cut(head);
        Vec3 p = HydraMath.localToWorld(this, local);
        HydraSeveredHeadEntity severed = new HydraSeveredHeadEntity(ModEntities.SEVERED_HEAD, level);
        severed.setPos(p.x, p.y, p.z);
        severed.setYRot(getYRot());
        severed.setOwner(this);
        // MythicMobs throw{v=4;vy=4}: this port consistently maps throw units at 0.1
        // blocks/tick (bite v=4 -> .4, tail v=10 -> 1.0). Direction is away from caster,
        // not random, because @children throws the newly summoned head away from the Hydra.
        Vec3 outward = p.subtract(position()).multiply(1, 0, 1);
        if (outward.lengthSqr() < 1.0e-6)
            outward = new Vec3(random.nextDouble() - .5, 0, random.nextDouble() - .5);
        outward = outward.normalize();
        severed.setDeltaMovement(outward.scale(.4).add(0, .4, 0));
        level.addFreshEntity(severed);

        // Original: reddust color=#e44ffd, a=75, hs=.5, vs=.5. Head 3 declares the
        // same burst twice in the source YAML, so it intentionally emits 150 particles.
        DustParticleOptions blood = new DustParticleOptions(
            new Vector3f(0xE4 / 255f, 0x4F / 255f, 0xFD / 255f), 1.0f);
        int burst = head == 3 ? 150 : 75;
        level.sendParticles(blood, p.x, p.y, p.z, burst, .5, .5, .5, 0.0);
    }

    private void setBleedTicks(int head, int ticks) {
        switch (head) {
            case 1 -> head1BleedTicks = ticks;
            case 3 -> head3BleedTicks = ticks;
            case 5 -> head5BleedTicks = ticks;
        }
    }

    private void tickStumpBleeding(ServerLevel level) {
        if (head1BleedTicks > 0) { emitStumpTear(level, 1, head1BleedTicks); head1BleedTicks--; }
        if (head3BleedTicks > 0) { emitStumpTear(level, 3, head3BleedTicks); head3BleedTicks--; }
        if (head5BleedTicks > 0) { emitStumpTear(level, 5, head5BleedTicks); head5BleedTicks--; }
    }

    private void emitStumpTear(ServerLevel level, int head, int remaining) {
        if ((remaining % 5) != 0) return;
        Vec3 local = GeneratedCombatAnchors.cut(head);
        Vec3 p = HydraMath.localToWorld(this, local);
        level.sendParticles(ParticleTypes.FALLING_OBSIDIAN_TEAR, p.x, p.y, p.z, 1, .25, .25, .25, 0.0);
    }

    public void pulseShake(int radius, float power, int duration) {
        entityData.set(SHAKE_RADIUS, (int)Math.ceil(HydraScale.distance(radius)));
        entityData.set(SHAKE_POWER, Math.round(power * 1000f));
        entityData.set(SHAKE_DURATION, duration);
        entityData.set(SHAKE_SERIAL, entityData.get(SHAKE_SERIAL) + 1);
        if (!level().isClientSide) {
            HydraDiagnostics.event("RECOIL", "Hydra #" + getId() + " preset="
                + (power >= 0.75f ? "BIG" : "SMALL") + " radius=" + radius
                + " serial=" + entityData.get(SHAKE_SERIAL));
        }
    }

    public int getShakeSerial() { return entityData.get(SHAKE_SERIAL); }
    public int getShakeRadius() { return entityData.get(SHAKE_RADIUS); }
    public float getShakePower() { return entityData.get(SHAKE_POWER) / 1000f; }
    public int getShakeDuration() { return entityData.get(SHAKE_DURATION); }

    public boolean isHeadMissing(int head) {
        return switch (head) {
            case 1 -> entityData.get(HEAD_1_MISSING);
            case 3 -> entityData.get(HEAD_3_MISSING);
            case 5 -> entityData.get(HEAD_5_MISSING);
            default -> false;
        };
    }

    public void setHeadMissing(int head, boolean missing) {
        switch (head) {
            case 1 -> entityData.set(HEAD_1_MISSING, missing);
            case 3 -> entityData.set(HEAD_3_MISSING, missing);
            case 5 -> entityData.set(HEAD_5_MISSING, missing);
        }
    }

    /** bit 0=head1, bit 1=head3, bit 2=head5. */
    public int getHeadMask() {
        return (isHeadMissing(1)?1:0) | (isHeadMissing(3)?2:0) | (isHeadMissing(5)?4:0);
    }

    public int getTurnDirection() { return entityData.get(TURN_DIRECTION); }
    public void setTurnDirection(int dir) { entityData.set(TURN_DIRECTION, Integer.compare(dir,0)); }
    public boolean isCombatStarted() { return combatStarted; }
    public void setCombatStarted(boolean value) { combatStarted = value; }
    public boolean isAdminAiPaused() { return entityData.get(ADMIN_AI_PAUSED); }
    public void setAdminAiPaused(boolean paused) {
        entityData.set(ADMIN_AI_PAUSED, paused);
        if (!level().isClientSide) {
            HydraDiagnostics.event("ADMIN_AI", "Hydra #" + getId() + " AI " + (paused ? "PAUSED" : "RESUMED"));
        }
    }

    /** Global authored-attack multiplier. 1.0 keeps the original encounter tuning. */
    public float getDamageScale() {
        return Math.max(0.05f, entityData.get(DAMAGE_SCALE));
    }

    public void setDamageScale(float scale) {
        float safe = Math.max(0.001f, Math.min(100_000_000.0f, scale));
        entityData.set(DAMAGE_SCALE, safe);
        var attribute = getAttribute(Attributes.ATTACK_DAMAGE);
        if (attribute != null) attribute.setBaseValue(REFERENCE_BITE_DAMAGE * safe);
    }

    /** Applies the live boss damage setting to an authored raw-damage value. */
    public float scaleDamage(float authoredDamage) {
        return Math.max(0.0f, authoredDamage * getDamageScale());
    }

    /** Nominal damage stat exposed to operators, expressed in Minecraft hearts. */
    public float getBaseDamageHearts() {
        return (REFERENCE_BITE_DAMAGE * getDamageScale()) * 0.5f;
    }

    public void setBaseDamageHearts(float hearts) {
        float safeHearts = Math.max(0.01f, Math.min(1_000_000_000.0f, hearts));
        setDamageScale((safeHearts * 2.0f) / REFERENCE_BITE_DAMAGE);
    }

    public float getMaxHealthHearts() {
        return getMaxHealth() * 0.5f;
    }

    /** Changes max health live and preserves the same health percentage unless healFull is true. */
    public void setMaxHealthHearts(float hearts, boolean healFull) {
        float safeHearts = Math.max(1.0f, Math.min(1_000_000_000.0f, hearts));
        float oldMax = Math.max(1.0f, getMaxHealth());
        float ratio = Math.max(0.0f, Math.min(1.0f, getHealth() / oldMax));
        var attribute = getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null) return;
        attribute.setBaseValue(safeHearts * 2.0f);
        setHealth(healFull ? getMaxHealth() : Math.max(1.0f, getMaxHealth() * ratio));
    }

    /** Current health in hearts, editable live from the operator panel. */
    public void setCurrentHealthHearts(float hearts) {
        if (!isAlive()) return;
        float safe = Math.max(0.5f, Math.min(getMaxHealthHearts(), hearts));
        setHealth(safe * 2.0f);
    }

    public float getSummonHealthScale() { return Math.max(0.25f, entityData.get(SUMMON_HEALTH_SCALE)); }
    public float getSummonDamageScale() { return Math.max(0.25f, entityData.get(SUMMON_DAMAGE_SCALE)); }
    public float getSummonArmorScale() { return Math.max(0.25f, entityData.get(SUMMON_ARMOR_SCALE)); }

    /** Horizontal peak velocity used by the panel-only Repulsor roar. */
    public float getRoarImpulse() { return Math.max(0.0f, entityData.get(ROAR_IMPULSE)); }

    public void setRoarImpulse(float impulse) {
        entityData.set(ROAR_IMPULSE, Math.max(0.0f, Math.min(100.0f, impulse)));
    }

    public void setSummonHealthScale(float scale) {
        entityData.set(SUMMON_HEALTH_SCALE, clampSummonScale(scale));
        refreshOwnedSummonTuning();
    }

    public void setSummonDamageScale(float scale) {
        entityData.set(SUMMON_DAMAGE_SCALE, clampSummonScale(scale));
        refreshOwnedSummonTuning();
    }

    public void setSummonArmorScale(float scale) {
        entityData.set(SUMMON_ARMOR_SCALE, clampSummonScale(scale));
        refreshOwnedSummonTuning();
    }

    private static float clampSummonScale(float scale) {
        return Math.max(0.01f, Math.min(1000.0f, scale));
    }

    /** Re-applies live summon tuning only when an operator changes a value; no per-tick world scan. */
    private void refreshOwnedSummonTuning() {
        if (!(level() instanceof ServerLevel serverLevel)) return;
        AABB area = getBoundingBox().inflate(160.0);
        for (HydraSummonMinionEntity summon : serverLevel.getEntitiesOfClass(
            HydraSummonMinionEntity.class, area, e -> e.isOwnedBy(this))) {
            summon.applyOwnerTuning(this, true);
        }
        for (HydraCandleWarriorEntity summon : serverLevel.getEntitiesOfClass(
            HydraCandleWarriorEntity.class, area, e -> e.isOwnedBy(this))) {
            summon.applyOwnerTuning(this, true);
        }
    }

    /**
     * R21 server-side entrypoint for the operator panel. The networking layer already checks OP
     * permission, but this method repeats the critical authority/dimension checks so actions can
     * never become client-authoritative through another caller.
     */
    public boolean handleAdminAction(ServerPlayer operator, HydraControlAction action) {
        if (operator == null || action == null || !operator.hasPermissions(2)) return false;
        if (!(level() instanceof ServerLevel serverLevel) || operator.level() != serverLevel) return false;

        boolean success = switch (action) {
            case ROAR -> combat.adminForceRoar(serverLevel);
            case ROAR_ABYSSAL -> combat.adminForceAbyssalRoar(serverLevel);
            case ROAR_INVERTED -> combat.adminForceInvertedRoar(serverLevel);
            case ROAR_REPULSOR -> combat.adminForceRepulsorRoar(serverLevel);
            case GROUND_ATTACK -> combat.adminForceGroundAttack(serverLevel) > 0;
            case SUMMON_WAVE -> combat.adminForceSummonWave(serverLevel) > 0;
            case LEAP_LEFT -> combat.adminForceLeap(true);
            case LEAP_RIGHT -> combat.adminForceLeap(false);
            case LANDING_WAVE -> combat.adminForceLandingWave(serverLevel);
            case DRAGON_FIREBALL -> combat.adminForceDragonFireball(serverLevel);
            case PURPLE_FAN -> combat.adminForcePurpleFan(serverLevel);
            case PURPLE_CROSSFIRE -> combat.adminForcePurpleCrossfire(serverLevel);
            case CANDLE_AMBUSH -> combat.adminForceCandleAmbush(serverLevel) > 0;
            case PRESSURE_COMBO -> {
                boolean fireball = combat.adminForceDragonFireball(serverLevel);
                boolean candles = combat.adminForceCandleAmbush(serverLevel) > 0;
                yield fireball || candles;
            }
            case BITE -> combat.adminForceBite(serverLevel);
            case STOMP_LEFT -> combat.adminForceStomp(true);
            case STOMP_RIGHT -> combat.adminForceStomp(false);
            case TAIL_LEFT -> combat.adminForceTail(true);
            case TAIL_RIGHT -> combat.adminForceTail(false);
            case FLAME_HEAD_1 -> combat.adminForceFlame(serverLevel, 1);
            case FLAME_HEAD_4 -> combat.adminForceFlame(serverLevel, 4);
            case TOGGLE_AI -> {
                setAdminAiPaused(!isAdminAiPaused());
                yield true;
            }
            case HEAL_25 -> {
                if (!isAlive()) yield false;
                setHealth(Math.min(getMaxHealth(), getHealth() + getMaxHealth() * 0.25f));
                yield true;
            }
            case KILL_SUMMONS -> {
                combat.adminKillSummons(serverLevel);
                yield true;
            }
            case TARGET_NEXT -> {
                LivingEntity selected = combat.adminCycleTarget(serverLevel);
                yield selected != null;
            }
            case RESET_ACTIONS -> {
                combat.adminResetActions();
                yield true;
            }
        };

        String detail = action == HydraControlAction.TARGET_NEXT
            ? " target=" + combat.adminTargetName()
            : action == HydraControlAction.TOGGLE_AI
                ? " ai=" + (isAdminAiPaused() ? "PAUSED" : "RUNNING")
                : "";
        HydraDiagnostics.event("ADMIN_PANEL", operator.getGameProfile().getName() + " -> Hydra #" + getId()
            + " action=" + action + " success=" + success + detail);
        if (BossConfigManager.hydraPanelFeedback()) {
            operator.displayClientMessage(Component.literal("[Hydra Panel] " + action.name().replace('_', ' ')
                + (success ? " OK" : " FAILED") + detail), true);
        }
        return success;
    }

    public String adminTargetName() { return combat.adminTargetName(); }
    public String adminActionName() { return combat.adminActionName(); }

    public boolean isDebugFaulted() { return debugFaulted; }
    public String getDebugFaultId() { return debugFaultId; }
    public int getDebugFaultCount() { return debugFaultCount; }

    public void clearDebugFault() {
        debugFaulted = false;
        debugFaultId = "";
    }

    public String debugHeadState() { return combat.debugHeads(); }
    public String debugMultipartState() { return multipart.debugSnapshot(); }
    public int multipartActiveCount() { return multipart.activeCount(); }
    public int multipartExpectedCount() { return multipart.expectedCount(); }

    public String debugCompact() {
        return "action=" + combat.debugCompact() + " target="
            + (getTarget() == null ? "none" : getTarget().getName().getString() + "#" + getTarget().getId())
            + " pos=" + String.format("%.2f,%.2f,%.2f", getX(), getY(), getZ())
            + " yaw=" + String.format("%.1f", getYRot());
    }

    public String debugSnapshot() {
        StringBuilder out = new StringBuilder(2048);
        out.append("Entity id: ").append(getId()).append('\n')
            .append("UUID: ").append(getUUID()).append('\n')
            .append("Dimension: ").append(level().dimension().location()).append('\n')
            .append("Position: ").append(String.format("%.4f, %.4f, %.4f", getX(), getY(), getZ())).append('\n')
            .append("Rotation: yaw=").append(getYRot()).append(" pitch=").append(getXRot()).append('\n')
            .append("Velocity: ").append(getDeltaMovement()).append('\n')
            .append("Alive: ").append(isAlive()).append(" removed=").append(isRemoved()).append('\n')
            .append("Health: ").append(getHealth()).append('/').append(getMaxHealth()).append(" (max hearts=").append(String.format("%.1f", getMaxHealthHearts())).append(")\n")
            .append("Damage: x").append(String.format("%.2f", getDamageScale())).append(" nominal=").append(String.format("%.1f", getBaseDamageHearts())).append(" hearts\n")
            .append("Combat started: ").append(combatStarted).append('\n')
            .append("Admin AI paused: ").append(isAdminAiPaused()).append('\n')
            .append("Admin target/action: ").append(adminTargetName()).append(" / ").append(adminActionName()).append('\n')
            .append("Head mask: ").append(getHeadMask())
            .append(" [h1Missing=").append(isHeadMissing(1))
            .append(", h3Missing=").append(isHeadMissing(3))
            .append(", h5Missing=").append(isHeadMissing(5)).append("]\n")
            .append("Bleed ticks: h1=").append(head1BleedTicks)
            .append(" h3=").append(head3BleedTicks).append(" h5=").append(head5BleedTicks).append('\n')
            .append("Turn direction: ").append(getTurnDirection()).append('\n')
            .append("Animation architecture: ").append(debugAnimationState()).append('\n')
            .append("Debug faulted: ").append(debugFaulted)
            .append(" id=").append(debugFaultId).append(" count=").append(debugFaultCount).append('\n')
            .append("Target: ").append(getTarget() == null ? "none"
                : getTarget().getName().getString() + " id=" + getTarget().getId() + " uuid=" + getTarget().getUUID()).append("\n\n")
            .append("Combat controller\n----------------------------------------\n")
            .append(combat.debugSnapshot());
        return out.toString();
    }

    /**
     * R9 animation routing.
     *
     * ModelEngine layers p=0/p=1 stay alive underneath attacks. GeckoLib is most stable when
     * concurrent controllers never touch the same bones, so the Hydra is split into seven
     * persistent partitions: body, head1..head5 and tail. Each partition always has a fallback
     * animation (idle/passive). Triggered attacks temporarily replace only that partition and
     * then cross-fade back to the fallback instead of transitioning to the bind pose.
     */
    public void triggerBody(String trigger) {
        if (level().isClientSide) return;

        switch (trigger) {
            case "spot_player" -> {
                for (int head = 1; head <= 5; head++)
                    triggerAnim(headControllerName(head), "spot_player");
                triggerAnim("tail", "spot_player");
            }
            case "stomp_left", "stomp_right", "head_break" ->
                triggerAnim("body", trigger);
            case "tail_swipe_left" -> {
                // Source left swipe animates torso + tail. Keep those contributions on their
                // disjoint persistent controllers.
                triggerAnim("body", "tail_swipe_left_body");
                triggerAnim("tail", "tail_swipe_left");
            }
            case "tail_swipe_right" -> triggerAnim("tail", "tail_swipe_right");
            case "leap_turn_left", "leap_turn_right" -> triggerWholeRig(trigger);
            case "death" -> triggerWholeRig("death");
            default -> {
                HydraDiagnostics.warn("ANIMATION", "Unknown Hydra body trigger '" + trigger + "' on Hydra #" + getId());
                return;
            }
        }

        rememberAnimation("partitioned", trigger);
        HydraDiagnostics.event("ANIMATION", "Hydra #" + getId() + " partition trigger=" + trigger);
    }

    public void triggerHead(int head, String trigger) {
        if (level().isClientSide) return;
        if (head < 1 || head > 5) {
            HydraDiagnostics.warn("ANIMATION", "Invalid Hydra head=" + head + " trigger='" + trigger + "'");
            return;
        }

        String registeredTrigger;
        if (trigger.endsWith("_bite")) registeredTrigger = "head_" + head + "_bite";
        else if (trigger.endsWith("_flamethrower") && (head == 1 || head == 4))
            registeredTrigger = "head_" + head + "_flamethrower";
        else {
            HydraDiagnostics.warn("ANIMATION", "Unknown Hydra head trigger '" + trigger + "' on Hydra #" + getId());
            return;
        }

        String controller = headControllerName(head);
        triggerAnim(controller, registeredTrigger);
        rememberAnimation(controller, registeredTrigger);
        HydraDiagnostics.event("HEAD" + head, "Hydra #" + getId() + " controller=" + controller + " animation=" + registeredTrigger);
    }

    private void triggerWholeRig(String trigger) {
        String layer = trigger;
        triggerAnim("body", layer);
        for (int head = 1; head <= 5; head++)
            triggerAnim(headControllerName(head), layer);
        triggerAnim("tail", layer);
    }

    private static String headControllerName(int head) {
        return "head" + head;
    }

    private void rememberAnimation(String controller, String trigger) {
        debugLastAnimationController = controller;
        debugLastAnimationTrigger = trigger;
        debugLastAnimationTick = tickCount;
    }

    public String debugAnimationState() {
        return "R13 partitions=body+head1+head2+head3+head4+head5+tail"
            + " | fallbacks=idle/passive(always active)"
            + " | blendTicks=body5/head4/tail5"
            + " | headMask=" + getHeadMask()
            + " | last=" + debugLastAnimationController + ":" + debugLastAnimationTrigger
            + "@" + debugLastAnimationTick
            + " | turn=" + getTurnDirection();
    }

    /** R47 synced corpse flag; this is authoritative for the permanent death_idle pose. */
    public boolean isCorpseSettled() {
        return this.entityData.get(CORPSE_SETTLED);
    }

    private void setCorpseSettled(boolean settled) {
        this.entityData.set(CORPSE_SETTLED, settled);
    }

    private static RawAnimation deathIdleHead(int head) {
        return switch (head) {
            case 1 -> DEATH_IDLE_HEAD_1;
            case 2 -> DEATH_IDLE_HEAD_2;
            case 3 -> DEATH_IDLE_HEAD_3;
            case 4 -> DEATH_IDLE_HEAD_4;
            case 5 -> DEATH_IDLE_HEAD_5;
            default -> DEATH_IDLE_HEAD_1;
        };
    }

    /** Stop only the transient animation for a severed head; its passive partition remains alive. */
    public void stopHeadAnimations(int head) {
        if (level().isClientSide || head < 1 || head > 5) return;
        stopTriggeredAnim(headControllerName(head), null);
    }

    /** Development recovery hook: stop all triggerable clips; persistent base partitions remain. */
    public void resetAnimationOverlays() {
        if (level().isClientSide) return;
        setTurnDirection(0);
        stopTriggeredAnim("body", null);
        for (int head = 1; head <= 5; head++) stopTriggeredAnim(headControllerName(head), null);
        stopTriggeredAnim("tail", null);
        rememberAnimation("debug", "reset_partition_triggers");
        HydraDiagnostics.event("ANIMATION", "Hydra #" + getId() + " R13 triggers reset; body/head1..5/tail fallbacks remain active");
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // BODY (25 bones): idle is always the fallback. Turn is a continuous p=7 state;
        // stomp/head-break/tail-left/leap/death are triggerable replacements. Keeping a live
        // fallback is the key difference from R8: GeckoLib transitions back to IDLE, never bind.
        AnimationController<HydraEntity> body = new AnimationController<>(this, "body", 5, state -> {
            // R47: once the authored death reaches 4.5s, never allow idle/turn to own these bones again.
            if (isCorpseSettled()) return state.setAndContinue(DEATH_IDLE_BODY);
            int turn = getTurnDirection();
            if (turn > 0) return state.setAndContinue(TURN_RIGHT);
            if (turn < 0) return state.setAndContinue(TURN_LEFT);
            return state.setAndContinue(IDLE_BODY);
        });
        body.triggerableAnim("stomp_right", RawAnimation.begin().thenPlay("animation.hydra.stomp_right"));
        body.triggerableAnim("stomp_left", RawAnimation.begin().thenPlay("animation.hydra.stomp_left"));
        body.triggerableAnim("head_break", RawAnimation.begin().thenPlay("animation.hydra.head_break"));
        body.triggerableAnim("tail_swipe_left_body", RawAnimation.begin().thenPlay("animation.hydra.layer.tail_swipe_left_body"));
        body.triggerableAnim("leap_turn_left", RawAnimation.begin().thenPlay("animation.hydra.layer.leap_turn_left_body"));
        body.triggerableAnim("leap_turn_right", RawAnimation.begin().thenPlay("animation.hydra.layer.leap_turn_right_body"));
        body.triggerableAnim("death", RawAnimation.begin().thenPlayAndHold("animation.hydra.layer.death_body"));
        controllers.add(body);

        controllers.add(headController(1, PASSIVE_HEAD_1));
        controllers.add(headController(2, PASSIVE_HEAD_2));
        controllers.add(headController(3, PASSIVE_HEAD_3));
        controllers.add(headController(4, PASSIVE_HEAD_4));
        controllers.add(headController(5, PASSIVE_HEAD_5));

        // TAIL (8 bones): persistent passive fallback. Five ticks gives a stable cross-fade for
        // leap/death while retaining most of ModelEngine's 10-tick tail-swipe out blend.
        AnimationController<HydraEntity> tail = new AnimationController<>(this, "tail", 5,
            state -> isCorpseSettled()
                ? state.setAndContinue(DEATH_IDLE_TAIL)
                : state.setAndContinue(PASSIVE_TAIL));
        tail.triggerableAnim("spot_player", RawAnimation.begin().thenPlay("animation.hydra.layer.spot_tail"));
        tail.triggerableAnim("tail_swipe_left", RawAnimation.begin().thenPlay("animation.hydra.layer.tail_swipe_left_tail"));
        tail.triggerableAnim("tail_swipe_right", RawAnimation.begin().thenPlay("animation.hydra.layer.tail_swipe_right_tail"));
        tail.triggerableAnim("leap_turn_left", RawAnimation.begin().thenPlay("animation.hydra.layer.leap_turn_left_tail"));
        tail.triggerableAnim("leap_turn_right", RawAnimation.begin().thenPlay("animation.hydra.layer.leap_turn_right_tail"));
        tail.triggerableAnim("death", RawAnimation.begin().thenPlayAndHold("animation.hydra.layer.death_tail"));
        controllers.add(tail);
    }

    private AnimationController<HydraEntity> headController(int head, RawAnimation passive) {
        AnimationController<HydraEntity> controller = new AnimationController<>(this, headControllerName(head), 4,
            state -> isCorpseSettled()
                ? state.setAndContinue(deathIdleHead(head))
                : state.setAndContinue(passive));

        controller.triggerableAnim("spot_player", RawAnimation.begin().thenPlay("animation.hydra.layer.spot_head_" + head));
        controller.triggerableAnim("head_" + head + "_bite", RawAnimation.begin().thenPlay("animation.hydra.head_" + head + "_bite"));
        if (head == 1 || head == 4)
            controller.triggerableAnim("head_" + head + "_flamethrower", RawAnimation.begin().thenPlay("animation.hydra.head_" + head + "_flamethrower"));
        controller.triggerableAnim("leap_turn_left", RawAnimation.begin().thenPlay("animation.hydra.layer.leap_turn_left_head_" + head));
        controller.triggerableAnim("leap_turn_right", RawAnimation.begin().thenPlay("animation.hydra.layer.leap_turn_right_head_" + head));
        controller.triggerableAnim("death", RawAnimation.begin().thenPlayAndHold("animation.hydra.layer.death_head_" + head));
        return controller;
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Head1Missing", isHeadMissing(1));
        tag.putBoolean("Head3Missing", isHeadMissing(3));
        tag.putBoolean("Head5Missing", isHeadMissing(5));
        tag.putBoolean("CombatStarted", combatStarted);
        tag.putBoolean("ServerStatsProfileInitialized", serverStatsProfileInitialized);
        tag.putBoolean("AdminAiPaused", isAdminAiPaused());
        tag.putInt("Head1BleedTicks", head1BleedTicks);
        tag.putInt("Head3BleedTicks", head3BleedTicks);
        tag.putInt("Head5BleedTicks", head5BleedTicks);
        tag.putFloat("DamageScale", getDamageScale());
        tag.putFloat("SummonHealthScale", getSummonHealthScale());
        tag.putFloat("SummonDamageScale", getSummonDamageScale());
        tag.putFloat("SummonArmorScale", getSummonArmorScale());
        tag.putFloat("RoarImpulse", getRoarImpulse());
        tag.putBoolean("CorpseSettled", isCorpseSettled());
        tag.putInt("CustomDeathTicks", customDeathTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setHeadMissing(1, tag.getBoolean("Head1Missing"));
        setHeadMissing(3, tag.getBoolean("Head3Missing"));
        setHeadMissing(5, tag.getBoolean("Head5Missing"));
        combatStarted = tag.getBoolean("CombatStarted");
        serverStatsProfileInitialized = tag.contains("ServerStatsProfileInitialized")
            ? tag.getBoolean("ServerStatsProfileInitialized")
            // Legacy saved Hydras already own valid tuning NBT; do not overwrite/heal them on upgrade.
            : tag.contains("DamageScale") || tag.contains("SummonHealthScale") || tag.contains("RoarImpulse");
        setAdminAiPaused(tag.getBoolean("AdminAiPaused"));
        head1BleedTicks = tag.getInt("Head1BleedTicks");
        head3BleedTicks = tag.getInt("Head3BleedTicks");
        head5BleedTicks = tag.getInt("Head5BleedTicks");
        setDamageScale(tag.contains("DamageScale") ? tag.getFloat("DamageScale") : 1.0f);
        entityData.set(SUMMON_HEALTH_SCALE, clampSummonScale(tag.contains("SummonHealthScale") ? tag.getFloat("SummonHealthScale") : 1.0f));
        entityData.set(SUMMON_DAMAGE_SCALE, clampSummonScale(tag.contains("SummonDamageScale") ? tag.getFloat("SummonDamageScale") : 1.0f));
        entityData.set(SUMMON_ARMOR_SCALE, clampSummonScale(tag.contains("SummonArmorScale") ? tag.getFloat("SummonArmorScale") : 1.0f));
        setRoarImpulse(tag.contains("RoarImpulse") ? tag.getFloat("RoarImpulse") : 5.0f);
        setCorpseSettled(tag.getBoolean("CorpseSettled"));
        customDeathTicks = tag.contains("CustomDeathTicks") ? tag.getInt("CustomDeathTicks") : 0;
        deathAnimationStarted = isCorpseSettled() || customDeathTicks > 0;
    }
}
