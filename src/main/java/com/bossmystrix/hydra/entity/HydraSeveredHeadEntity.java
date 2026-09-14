package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.debug.HydraDiagnostics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * Detached Hydra head prop.
 *
 * The source MythicMob is an ArmorStand that is physically thrown and therefore receives vanilla
 * gravity/collision. R8 used a no-AI PathfinderMob; without an AI travel step it could retain its
 * spawn velocity and remain suspended forever. R9 makes this a lightweight Entity and owns the
 * complete ballistic step explicitly so the result is deterministic on both integrated and
 * dedicated servers.
 */
public final class HydraSeveredHeadEntity extends Entity implements GeoEntity {
    private static final EntityDataAccessor<Boolean> LANDED = SynchedEntityData.defineId(HydraSeveredHeadEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> LAND_EVENT_SERIAL = SynchedEntityData.defineId(HydraSeveredHeadEntity.class, EntityDataSerializers.INT);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.hydra_head.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.hydra_head.walk");

    private static final double GRAVITY = 0.08;
    private static final double AIR_DRAG = 0.98;
    private static final double GROUND_FRICTION = 0.60;
    private static final int REMOVE_AFTER_GROUNDED_TICKS = 70;
    private static final int MAX_AIRBORNE_TICKS = 1200; // leak guard only; normal heads land in seconds

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private boolean landed;
    private int landedTicks;
    private int airborneTicks;
    private UUID ownerId;

    public HydraSeveredHeadEntity(EntityType<? extends HydraSeveredHeadEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LANDED, false);
        builder.define(LAND_EVENT_SERIAL, 0);
    }

    public boolean isLanded() { return entityData.get(LANDED); }
    public int getLandEventSerial() { return entityData.get(LAND_EVENT_SERIAL); }
    public int getLandedTicks() { return landedTicks; }
    public int getAirborneTicks() { return airborneTicks; }

    public void setOwner(HydraEntity owner) { this.ownerId = owner.getUUID(); }

    @Override
    public void tick() {
        // Entity#tick performs the generic base tick but does not apply LivingEntity travel physics.
        // That is intentional: the detached prop uses one explicit server-authoritative movement
        // step below, preventing no-AI mobs from freezing in mid-air and avoiding double gravity.
        super.tick();

        if (!(level() instanceof ServerLevel level)) return;

        tickTearParticles(level);

        if (!landed) {
            tickBallisticFlight();

            if (onGround()) {
                markLanded();
                pulseGroundImpact();
                HydraDiagnostics.event("HEAD_ENTITY", "Severed Hydra head #" + getId()
                    + " landed after airborneTicks=" + airborneTicks
                    + " at " + fmt(position()));
            } else {
                airborneTicks++;
                if ((airborneTicks % 20) == 0) {
                    HydraDiagnostics.event("HEAD_FLIGHT", "head #" + getId()
                        + " airTicks=" + airborneTicks + " pos=" + fmt(position())
                        + " vel=" + fmt(getDeltaMovement()));
                }

                // Not part of normal presentation; protects test worlds from a detached entity
                // falling forever through the void or a broken custom dimension.
                if (airborneTicks >= MAX_AIRBORNE_TICKS || getY() < level.getMinBuildHeight() - 64) {
                    HydraDiagnostics.warn("HEAD_ENTITY", "Severed Hydra head #" + getId()
                        + " failed to reach ground; discarding leak-guard entity. pos=" + fmt(position())
                        + " vel=" + fmt(getDeltaMovement()));
                    discard();
                }
            }
            return;
        }

        tickGroundSlide();

        // Original YAML: state{land;cd=10} and LR_HYDRA_recoil{cd=10} every timer tick while
        // ?onground. The first pulse happens on contact, then every 10 grounded ticks.
        if (landedTicks > 0 && landedTicks % 10 == 0)
            pulseGroundImpact();

        landedTicks++;
        if (landedTicks >= REMOVE_AFTER_GROUNDED_TICKS) {
            HydraDiagnostics.event("HEAD_ENTITY", "Severed Hydra head #" + getId()
                + " removed after groundedTicks=" + landedTicks);
            discard();
        }
    }

    private void tickBallisticFlight() {
        Vec3 velocity = getDeltaMovement();
        if (!isNoGravity()) velocity = velocity.add(0.0, -GRAVITY, 0.0);

        move(MoverType.SELF, velocity);

        // Collision clipping is performed by Entity#move. Once the downward component has been
        // clipped, onGround() becomes true. Air drag mirrors ordinary vanilla entity movement.
        if (onGround()) {
            setDeltaMovement(velocity.x * GROUND_FRICTION, 0.0, velocity.z * GROUND_FRICTION);
        } else {
            setDeltaMovement(velocity.x * AIR_DRAG, velocity.y * AIR_DRAG, velocity.z * AIR_DRAG);
        }
    }

    private void tickGroundSlide() {
        Vec3 velocity = getDeltaMovement();
        double x = Math.abs(velocity.x) < 0.005 ? 0.0 : velocity.x * GROUND_FRICTION;
        double z = Math.abs(velocity.z) < 0.005 ? 0.0 : velocity.z * GROUND_FRICTION;

        if (x != 0.0 || z != 0.0)
            move(MoverType.SELF, new Vec3(x, -0.02, z));

        setDeltaMovement(x, 0.0, z);
    }

    private void markLanded() {
        landed = true;
        landedTicks = 0;
        entityData.set(LANDED, true);
    }

    private void tickTearParticles(ServerLevel level) {
        // R9 rebases the detached model so neck_3_head_4 is the entity/model origin. The
        // original Mythic target @modelpart{pid=neck_3_head_4} therefore maps to position()
        // directly; keeping the old [0,26,58] offset would leave the tear column several
        // blocks away from the visible severed head (the exact artifact seen in R8).
        Vec3 tear = position();
        level.sendParticles(ParticleTypes.FALLING_OBSIDIAN_TEAR, tear.x, tear.y, tear.z, 5, .25, .25, .25, 0.0);
    }

    private void pulseGroundImpact() {
        triggerAnim("main", "land");
        entityData.set(LAND_EVENT_SERIAL, entityData.get(LAND_EVENT_SERIAL) + 1);
        HydraDiagnostics.event("RECOIL", "Severed Hydra head #" + getId()
            + " ground pulse serial=" + entityData.get(LAND_EVENT_SERIAL)
            + " radius=12 cd=10 ticks pos=" + fmt(position()));
    }

    public String debugPhysics() {
        return "head#" + getId()
            + " landed=" + landed
            + " onGround=" + onGround()
            + " airTicks=" + airborneTicks
            + " groundTicks=" + landedTicks
            + " pos=" + fmt(position())
            + " vel=" + fmt(getDeltaMovement());
    }

    private static String fmt(Vec3 v) {
        return String.format("%.3f,%.3f,%.3f", v.x, v.y, v.z);
    }

    @Override public boolean isInvulnerableTo(DamageSource source) { return true; }
    @Override public boolean isPickable() { return false; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // Keep the movement fallback alive so a land trigger blends back into a valid animation,
        // never into the model bind pose. Horizontal OR vertical motion counts as airborne motion.
        controllers.add(new AnimationController<>(this, "main", 3, state ->
            state.setAndContinue(getDeltaMovement().lengthSqr() > .002 ? WALK : IDLE))
            .triggerableAnim("land", RawAnimation.begin().thenPlay("animation.hydra_head.land")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putBoolean("Landed", landed);
        tag.putInt("LandedTicks", landedTicks);
        tag.putInt("AirborneTicks", airborneTicks);
        tag.putInt("LandEventSerial", getLandEventSerial());
        if (ownerId != null) tag.putUUID("Owner", ownerId);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        landed = tag.getBoolean("Landed");
        entityData.set(LANDED, landed);
        landedTicks = tag.getInt("LandedTicks");
        airborneTicks = tag.getInt("AirborneTicks");
        entityData.set(LAND_EVENT_SERIAL, tag.getInt("LandEventSerial"));
        ownerId = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }
}
