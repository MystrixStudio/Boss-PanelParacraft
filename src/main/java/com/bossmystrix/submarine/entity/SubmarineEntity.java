package com.bossmystrix.submarine.entity;

import com.bossmystrix.submarine.SubmarineColor;
import com.bossmystrix.submarine.config.SubmarineSpeedConfigManager;
import com.bossmystrix.submarine.network.SubmarineStorageOpenPayload;
import com.bossmystrix.submarine.registry.SubmarineItems;
import com.bossmystrix.submarine.registry.SubmarineSounds;
import com.bossmystrix.submarine.ui.SubmarineMessages;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Dolphin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Locale;
import java.util.UUID;

/**
 * Native Fabric port of LittleRoom's LRD_SUBMARINE ModelEngine transport.
 *
 * Source behavior preserved here:
 * - persistent, silent, invulnerable, collidable vehicle
 * - one ModelEngine-style seat
 * - forward/reverse drive without lateral strafing
 * - steering at 2 degrees/tick while moving and 1 degree/tick while stationary
 * - reverse steering inversion
 * - jump + look up/down controls smooth, capped vertical movement
 * - hatch enter/exit animations and sounds
 * - sonar every 120 ticks while occupied
 * - +40 air every 10 ticks for the rider
 * - drone + blade bubbles while moving
 * - owner/color persistence and explicit owner-only capsule storage
 */
public final class SubmarineEntity extends Dolphin implements GeoEntity {
    private static final EntityDataAccessor<Integer> MOTION_FLAGS =
        SynchedEntityData.defineId(SubmarineEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SPAWN_ANIMATION_ACTIVE =
        SynchedEntityData.defineId(SubmarineEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * Signed seat-animation frame, synchronized so the real passenger follows the animated
     * ModelEngine p_seat point on both logical sides. 0 = settled, positive = enter,
     * negative = exit. The magnitude maps to source animation ticks 0..5.
     */
    private static final EntityDataAccessor<Integer> SEAT_ANIMATION_FRAME =
        SynchedEntityData.defineId(SubmarineEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> OWNER_UUID =
        SynchedEntityData.defineId(SubmarineEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> OWNER_NAME =
        SynchedEntityData.defineId(SubmarineEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> COLOR_ID =
        SynchedEntityData.defineId(SubmarineEntity.class, EntityDataSerializers.INT);

    private static final int FLAG_MOVING = 1;
    private static final int FLAG_TURN_LEFT = 1 << 1;
    private static final int FLAG_TURN_RIGHT = 1 << 2;
    private static final int FLAG_ASCEND = 1 << 3;
    private static final int FLAG_DESCEND = 1 << 4;

    /**
     * R100 global submarine speed config. Movement values are server-authoritative and are read
     * from config/bossmystrix/submarine.json. OP changes apply live to every loaded submarine.
     */
    private static final int INPUT_TIMEOUT_TICKS = 5;

    // Exact ModelEngine/Blockbench pivots in 1/16-block model units.
    private static final Vec3 BODY_PIVOT = new Vec3(0.5, 25.0, -1.0);
    private static final Vec3 TAIL_PIVOT = new Vec3(1.0, 28.333333333333332, 23.0);
    private static final Vec3 SEAT_PIVOT = new Vec3(0.5, 15.0, -8.0);
    private static final Vec3 BLADES_PIVOT = new Vec3(1.0, 31.0, 35.0);

    private static final RawAnimation SPAWN = RawAnimation.begin().thenPlay("animation.submarine.spawn");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.submarine.idle");
    private static final RawAnimation IDLE_LAND = RawAnimation.begin().thenLoop("animation.submarine.idle_land");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.submarine.walk");
    private static final RawAnimation WALK_LAND = RawAnimation.begin().thenLoop("animation.submarine.walk_land");
    private static final RawAnimation TURN_LEFT = RawAnimation.begin().thenLoop("animation.submarine.turn_left");
    private static final RawAnimation TURN_RIGHT = RawAnimation.begin().thenLoop("animation.submarine.turn_right");
    private static final RawAnimation ASCEND = RawAnimation.begin().thenLoop("animation.submarine.ascend");
    private static final RawAnimation DESCEND = RawAnimation.begin().thenLoop("animation.submarine.descend");
    // Runtime-composed equivalents of ModelEngine's priority stack: steering (p=20) wins
    // body/yoke while vertical state (p=15) still owns the p_seat offset. Keeping these in
    // one GeckoLib controller lets the renderer cross-fade instead of snapping between
    // independent controllers that STOP abruptly.
    private static final RawAnimation TURN_LEFT_ASCEND = RawAnimation.begin().thenLoop("animation.submarine.turn_left_ascend");
    private static final RawAnimation TURN_LEFT_DESCEND = RawAnimation.begin().thenLoop("animation.submarine.turn_left_descend");
    private static final RawAnimation TURN_RIGHT_ASCEND = RawAnimation.begin().thenLoop("animation.submarine.turn_right_ascend");
    private static final RawAnimation TURN_RIGHT_DESCEND = RawAnimation.begin().thenLoop("animation.submarine.turn_right_descend");
    private static final RawAnimation ENTER = RawAnimation.begin().thenPlay("animation.submarine.enter");
    private static final RawAnimation EXIT = RawAnimation.begin().thenPlay("animation.submarine.exit");
    private static final RawAnimation BLADES = RawAnimation.begin().thenLoop("animation.submarine.blades_spin");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private float riderForward;
    private float riderTurn;
    private float riderPitch;
    private boolean riderJump;
    private int lastInputTick = Integer.MIN_VALUE / 2;
    private boolean hadPassenger;
    private int hatchShutTick = -1;
    private int pendingDismountTick = -1;
    private boolean exitSequenceStarted;
    private int initialLiftTicks = 20;
    private boolean spawnPoofPending = true;
    private boolean authorizedRemoval;
    private double lastAppliedDriveSpeed = Double.NaN;

    public SubmarineEntity(EntityType<? extends SubmarineEntity> type, Level level) {
        super(type, level);
        setInvulnerable(true);
        setSilent(true);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        applySourceAttributes();
        this.blocksBuilding = true;
    }

    /**
     * The source MythicMob is literally Type: DOLPHIN with MovementSpeed: 0.025.
     * Keep the Dolphin movement stack and only replace its AI goals with the ModelEngine
     * meta-controller inputs. This is substantially closer to the source than treating the
     * vehicle as a generic Entity and integrating our own water physics.
     */
    public static AttributeSupplier.Builder createAttributes() {
        // Register the exact vanilla Dolphin attribute set. MythicMobs then overrides the
        // MovementSpeed/KnockbackResistance base values at runtime; we do the same in the
        // constructor/read path to avoid duplicating holders in AttributeSupplier.Builder.
        return Dolphin.createAttributes();
    }

    private void applySourceAttributes() {
        syncConfiguredMovementSpeed();
        var knockback = getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (knockback != null) knockback.setBaseValue(1.0);
    }

    /** Applies a changed global OP setting without rewriting the attribute every tick. */
    private void syncConfiguredMovementSpeed() {
        double configured = SubmarineSpeedConfigManager.get().horizontalSpeed();
        if (Double.compare(configured, lastAppliedDriveSpeed) == 0) return;
        var movement = getAttribute(Attributes.MOVEMENT_SPEED);
        if (movement != null) {
            movement.setBaseValue(configured);
            lastAppliedDriveSpeed = configured;
        }
    }

    @Override
    protected void registerGoals() {
        // Source AIGoalSelectors/AITargetSelectors: clear. The Dolphin body remains solely
        // for its native aquatic locomotion and fluid handling.
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(MOTION_FLAGS, 0);
        builder.define(SPAWN_ANIMATION_ACTIVE, true);
        builder.define(SEAT_ANIMATION_FRAME, 0);
        builder.define(OWNER_UUID, "");
        builder.define(OWNER_NAME, "");
        builder.define(COLOR_ID, SubmarineColor.ORIGINAL.networkId());
    }

    public void applyRiderInput(Player player, float forward, float turn, boolean jump, boolean sneak, float pitch) {
        if (level().isClientSide || !hasPassenger(player)) return;

        if (sneak) {
            beginDismountSequence();
            return;
        }
        if (pendingDismountTick >= 0) return;

        riderForward = clamp(forward, -1.0f, 1.0f);
        riderTurn = clamp(turn, -1.0f, 1.0f);
        riderJump = jump;
        riderPitch = clamp(pitch, -90.0f, 90.0f);
        lastInputTick = tickCount;
    }

    @Override
    public void tick() {
        /*
         * ModelEngine's meta controller is evaluated every tick while occupied. Feed the
         * same steering/velocity state into the Dolphin BEFORE vanilla's LivingEntity travel
         * step so the base DOLPHIN physics performs the actual aquatic movement.
         */
        if (!level().isClientSide) {
            syncConfiguredMovementSpeed();
            if (tickCount - lastInputTick > INPUT_TIMEOUT_TICKS) clearRiderInput();

            if (isVehicle()) {
                Entity controllingPassenger = getFirstPassenger();
                boolean authorizedPassenger = controllingPassenger instanceof Player rider && isOwner(rider);
                if (!SubmarineSpeedConfigManager.isUsageEnabled() || !authorizedPassenger) {
                    ejectPassengers();
                    clearRiderInput();
                    setDeltaMovement(Vec3.ZERO);
                    setSpeed(0.0f);
                } else {
                    applySourceSteering();
                }
            } else {
                setSpeed(0.0f);
            }

            // Source: velocity{m=add;y=0.025;repeat=20;repeati=1} ~onSpawn
            if (initialLiftTicks > 0) {
                addDeltaMovement(new Vec3(0.0, SubmarineSpeedConfigManager.get().spawnLiftStep(), 0.0));
            }
        }

        super.tick();

        if (level().isClientSide) return;

        if (level() instanceof ServerLevel serverLevel && spawnPoofPending) {
            spawnPoofPending = false;
            serverLevel.sendParticles(ParticleTypes.POOF, getX(), getY() + 1.0, getZ(),
                100, 1.0, 1.0, 1.0, 0.10);
        }

        if (initialLiftTicks > 0) {
            initialLiftTicks--;
            if (initialLiftTicks == 0) entityData.set(SPAWN_ANIMATION_ACTIVE, false);
        }

        if (pendingDismountTick >= 0 && tickCount >= pendingDismountTick) {
            pendingDismountTick = -1;
            Entity rider = getFirstPassenger();
            if (rider != null) rider.stopRiding();
            entityData.set(SEAT_ANIMATION_FRAME, 0);
        }

        tickSeatAnimationFrame();

        boolean occupied = isVehicle();
        if (occupied && !hadPassenger) {
            hadPassenger = true;
            exitSequenceStarted = false;
        } else if (!occupied && hadPassenger) {
            hadPassenger = false;
            clearRiderInput();
            pendingDismountTick = -1;
            if (!exitSequenceStarted) {
                triggerAnim("hatch", "exit");
                playHatchSequence();
            }
            exitSequenceStarted = false;
        }

        if (hatchShutTick >= 0 && tickCount >= hatchShutTick) {
            hatchShutTick = -1;
            playSourceSound(SubmarineSounds.HATCH_SHUT, 1.0f, randomPitch());
        }

        updateMotionFlags();
        pushOverlappingEntities();

        if (level() instanceof ServerLevel serverLevel) {
            tickSourceEffects(serverLevel);

        }
    }

    /** Exact yaw branches from the six LRD_submarine_steer_* metaskills. */
    private void applySourceSteering() {
        float forward = riderForward;
        float turn = riderTurn;
        if (Math.abs(turn) <= 0.05f) return;

        boolean left = turn > 0.0f;
        float yawStep;
        if (forward > 0.05f) yawStep = left ? -2.0f : 2.0f;
        else if (forward < -0.05f) yawStep = left ? 2.0f : -2.0f;
        else yawStep = left ? -1.0f : 1.0f;
        setYRot(getYRot() + yawStep);
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
    }

    /**
     * Native implementation of ModelEngine's mount meta-controller:
     *   move{front=<skill.var.meg:front>;side=0}
     * on a MythicMob whose base type is DOLPHIN.
     *
     * The old port called Entity.move itself and therefore bypassed the Dolphin's water travel
     * stack. The visible bubbles proved rider input was arriving, but the generic-Entity motion
     * was not equivalent to the source. Here the signed ModelEngine front value is supplied as
     * the Dolphin's travel vector and vanilla performs collision/fluid locomotion.
     */
    @Override
    public void travel(Vec3 travelVector) {
        if (isVehicle()) {
            if (!level().isClientSide) {
                setSpeed((float)getAttributeValue(Attributes.MOVEMENT_SPEED));

                // Source descend/ascend skills are additive velocity mechanics evaluated while
                // jump=1, with the rider pitch as target condition.
                if (riderJump) {
                    var speedConfig = SubmarineSpeedConfigManager.get();
                    Vec3 velocity = getDeltaMovement();
                    double vertical = velocity.y;
                    if (riderPitch < -5.0f) vertical += speedConfig.verticalAcceleration();
                    else if (riderPitch > 5.0f) vertical -= speedConfig.verticalAcceleration();
                    vertical = clamp(vertical, -speedConfig.maxVerticalSpeed(), speedConfig.maxVerticalSpeed());
                    setDeltaMovement(velocity.x, vertical, velocity.z);
                }

                super.travel(new Vec3(0.0, 0.0, riderForward));
                clampVehicleVelocity();
                return;
            }

            // Client receives authoritative velocity/position every tick. Do not let local
            // Dolphin AI invent a second movement path.
            super.travel(Vec3.ZERO);
            return;
        }

        setSpeed(0.0f);
        super.travel(Vec3.ZERO);
    }

    /** Hard safety cap for loaded vehicles and any residual velocity saved by older R98/R100 builds. */
    private void clampVehicleVelocity() {
        var speedConfig = SubmarineSpeedConfigManager.get();
        double maxHorizontalSpeed = speedConfig.maxHorizontalSpeed();
        double maxVerticalSpeed = speedConfig.maxVerticalSpeed();
        Vec3 velocity = getDeltaMovement();
        double horizontal = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        double x = velocity.x;
        double z = velocity.z;
        if (horizontal > maxHorizontalSpeed && horizontal > 1.0e-6) {
            double scale = maxHorizontalSpeed / horizontal;
            x *= scale;
            z *= scale;
        }
        double y = clamp(velocity.y, -maxVerticalSpeed, maxVerticalSpeed);
        if (x != velocity.x || y != velocity.y || z != velocity.z) {
            setDeltaMovement(x, y, z);
        }
    }

    private void tickSourceEffects(ServerLevel level) {
        if (!isVehicle()) return;

        Entity rider = getFirstPassenger();
        if (rider != null && tickCount % 10 == 0) {
            rider.setAirSupply(Math.min(rider.getMaxAirSupply(), rider.getAirSupply() + 40));
        }

        if (tickCount % 120 == 0) {
            playSourceSound(SubmarineSounds.SONAR_PING, 1.0f, 1.0f);
        }

        if (isMovingFromControls()) {
            // MythicMobs cd=2 is a two-second cooldown.
            if (tickCount % 40 == 0) playSourceSound(SubmarineSounds.DRONE, 1.0f, 1.0f);

            // @modelpart{pid=blades}: blades is parented to tail, and tail is parented to
            // body. Follow both source bone transforms before converting the pivot to world.
            Vec3 bladeWorld = modelPointToWorld(animatedBladesPoint());
            level.sendParticles(ParticleTypes.BUBBLE, bladeWorld.x, bladeWorld.y, bladeWorld.z,
                4, 0.10, 0.10, 0.10, 0.01);
        }
    }

    private void pushOverlappingEntities() {
        // Native equivalent of the source pack's every-tick boundingboxesoverlap throw mechanic.
        for (Entity other : level().getEntitiesOfClass(Entity.class, getBoundingBox().inflate(0.05),
            other -> other != this && other.isPushable() && !hasPassenger(other))) {
            if (!other.isPassengerOfSameVehicle(this)) push(other);
        }
    }

    private void beginDismountSequence() {
        if (pendingDismountTick >= 0 || !isVehicle()) return;
        clearRiderInput();
        exitSequenceStarted = true;
        entityData.set(SEAT_ANIMATION_FRAME, -1);
        triggerAnim("hatch", "exit");
        playHatchSequence();
        // Source LRD_submarine_dismount waits 7 ticks before dismountmodel.
        pendingDismountTick = tickCount + 7;
    }

    private void updateMotionFlags() {
        int flags = 0;
        if (isMovingFromControls()) flags |= FLAG_MOVING;
        if (riderTurn > 0.05f) flags |= FLAG_TURN_LEFT;
        if (riderTurn < -0.05f) flags |= FLAG_TURN_RIGHT;
        if (riderJump && riderPitch < -5.0f) flags |= FLAG_ASCEND;
        if (riderJump && riderPitch > 5.0f) flags |= FLAG_DESCEND;
        entityData.set(MOTION_FLAGS, flags);
    }

    private void clearRiderInput() {
        riderForward = 0.0f;
        riderTurn = 0.0f;
        riderPitch = 0.0f;
        riderJump = false;
        entityData.set(MOTION_FLAGS, 0);
    }

    private boolean hasMotionFlag(int flag) {
        return (entityData.get(MOTION_FLAGS) & flag) != 0;
    }

    public boolean isMovingFromControls() { return hasMotionFlag(FLAG_MOVING) || Math.abs(riderForward) > 0.05f; }
    public boolean isTurningLeft() { return hasMotionFlag(FLAG_TURN_LEFT); }
    public boolean isTurningRight() { return hasMotionFlag(FLAG_TURN_RIGHT); }
    public boolean isAscending() { return hasMotionFlag(FLAG_ASCEND); }
    public boolean isDescending() { return hasMotionFlag(FLAG_DESCEND); }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isAlive() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;

        // Shift + right click is reserved for the owner-only storage GUI.
        if (player.isShiftKeyDown()) {
            if (!level().isClientSide && player instanceof ServerPlayer serverPlayer) {
                if (!isOwner(player)) {
                    player.displayClientMessage(SubmarineMessages.ownerOnly(
                        ownerNameForDisplay(), "guardarlo"), true);
                    return InteractionResult.CONSUME;
                }
                ServerPlayNetworking.send(serverPlayer, new SubmarineStorageOpenPayload(getId()));
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }

        if (!level().isClientSide && !SubmarineSpeedConfigManager.isUsageEnabled()) {
            player.displayClientMessage(SubmarineMessages.error(
                "El uso global de submarinos está deshabilitado por un administrador."), true);
            return InteractionResult.CONSUME;
        }

        if (!level().isClientSide && !isOwner(player)) {
            player.displayClientMessage(SubmarineMessages.ownerOnly(
                ownerNameForDisplay(), "pilotarlo"), true);
            return InteractionResult.CONSUME;
        }

        if (isVehicle()) return InteractionResult.PASS;
        // Source yDiff{diff=>0}: enter through the upper hatch, not from below the vehicle origin.
        if (player.getY() <= getY()) return InteractionResult.PASS;

        if (!level().isClientSide) {
            entityData.set(SEAT_ANIMATION_FRAME, 1);
            triggerAnim("hatch", "enter");
            playHatchSequence();
            player.startRiding(this);
            hadPassenger = isVehicle();
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    public void bindOwner(Player owner) {
        entityData.set(OWNER_UUID, owner.getUUID().toString());
        entityData.set(OWNER_NAME, owner.getGameProfile().getName());
        refreshOwnerNameTag();
    }

    public UUID getOwnerUuid() {
        String raw = entityData.get(OWNER_UUID);
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public String getOwnerName() {
        return entityData.get(OWNER_NAME);
    }

    public boolean isOwner(Player player) {
        UUID owner = getOwnerUuid();
        return owner != null && owner.equals(player.getUUID());
    }

    public void setSubmarineColor(SubmarineColor color) {
        entityData.set(COLOR_ID, color.networkId());
        refreshOwnerNameTag();
    }

    public SubmarineColor getSubmarineColor() {
        return SubmarineColor.byNetworkId(entityData.get(COLOR_ID));
    }

    public boolean storeFor(ServerPlayer player) {
        if (isRemoved() || !isOwner(player)) return false;

        var capsule = SubmarineItems.capsuleStack(getSubmarineColor());
        if (!player.getInventory().add(capsule)) {
            player.displayClientMessage(SubmarineMessages.error(
                "No tienes espacio en el inventario para guardar el submarino."), false);
            return false;
        }

        ejectPassengers();
        player.displayClientMessage(SubmarineMessages.success(
            "Submarino " + getSubmarineColor().displayName() + " guardado correctamente en su cápsula."), true);
        discardForStorage();
        return true;
    }

    private void discardForStorage() {
        authorizedRemoval = true;
        try {
            discard();
        } finally {
            authorizedRemoval = false;
        }
    }

    private String ownerNameForDisplay() {
        String name = getOwnerName();
        return name == null || name.isBlank() ? "su propietario" : name;
    }

    private void refreshOwnerNameTag() {
        String name = getOwnerName();
        if (name == null || name.isBlank()) {
            setCustomName(null);
            setCustomNameVisible(false);
            return;
        }

        MutableComponent label = Component.empty()
            .append(Component.literal("\u25C6 ").withStyle(ChatFormatting.DARK_AQUA))
            .append(Component.literal("SUBMARINO ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
            .append(Component.literal(getSubmarineColor().displayName().toUpperCase(Locale.ROOT))
                .withStyle(nameplateColor(getSubmarineColor()), ChatFormatting.BOLD))
            .append(Component.literal(" \u25C6 ").withStyle(ChatFormatting.DARK_AQUA))
            .append(Component.literal("\u2022 ").withStyle(ChatFormatting.DARK_GRAY))
            .append(Component.literal(name).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));

        setCustomName(label);
        setCustomNameVisible(true);
    }

    private static ChatFormatting nameplateColor(SubmarineColor color) {
        return switch (color) {
            case ROJO, CARMESI_OSCURO -> ChatFormatting.RED;
            case AZUL -> ChatFormatting.BLUE;
            case VERDE -> ChatFormatting.GREEN;
            case MORADO -> ChatFormatting.LIGHT_PURPLE;
            case CYAN_TURQUESA, ORIGINAL -> ChatFormatting.AQUA;
            case NARANJA -> ChatFormatting.GOLD;
            case ROSA_MAGENTA -> ChatFormatting.LIGHT_PURPLE;
            case BLANCO_PLATA -> ChatFormatting.WHITE;
            case MULTICOLOR -> ChatFormatting.YELLOW;
        };
    }

    private void playHatchSequence() {
        playSourceSound(SubmarineSounds.HATCH_OPEN, 1.0f, randomPitch());
        hatchShutTick = tickCount + 15;
    }

    private void playSourceSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    private float randomPitch() {
        return 0.9f + random.nextFloat() * 0.3f;
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction moveFunction) {
        if (!hasPassenger(passenger)) return;

        /*
         * ModelEngine p_seat is an ANIMATED passenger point parented to body. The old port
         * treated [0.5,15,-8] as a fixed world offset, so it ignored the permanent -5..-6px
         * body bob and every enter/exit/ascend/descend seat keyframe. That is why the player
         * visibly stood above the cockpit in-game.
         */
        Vec3 seatDelta = currentSeatAnimationDelta();
        Vec3 localSeat = animatedBodyPoint(SEAT_PIVOT, seatDelta);
        Vec3 worldSeat = modelPointToWorld(localSeat);

        // Since 1.20.5 Mojang replaced the old scalar getMyRidingOffset with the vehicle
        // attachment point. ModelEngine's p_seat is the vehicle-side anchor; the passenger's
        // own attachment must still be applied or a player is placed too high, putting the
        // first-person camera into the submarine roof/nose instead of in the cockpit.
        Vec3 passengerAttachment = passenger.getVehicleAttachmentPoint(this);
        // Align the passenger's VEHICLE attachment point to ModelEngine's p_seat anchor.
        // Vanilla's attachment is a point ON the passenger, so it must be subtracted from
        // the desired seat location. R3 added it, which visibly placed the player above/outside
        // the cockpit.
        moveFunction.accept(
            passenger,
            worldSeat.x - passengerAttachment.x,
            worldSeat.y - passengerAttachment.y,
            worldSeat.z - passengerAttachment.z
        );
    }

    /** Advances only the 0.25-second passenger-point motion used by enter/exit. */
    private void tickSeatAnimationFrame() {
        int frame = entityData.get(SEAT_ANIMATION_FRAME);
        if (frame > 0) {
            // +1 represents source t=0; +6 represents t=5 ticks / 0.25s.
            entityData.set(SEAT_ANIMATION_FRAME, frame >= 6 ? 0 : frame + 1);
        } else if (frame < 0 && frame > -6) {
            // Hold exit at its t=0.25s endpoint until dismountmodel executes at tick 7.
            entityData.set(SEAT_ANIMATION_FRAME, frame - 1);
        }
    }

    /** Source p_seat animation delta, in ModelEngine pixels. */
    private Vec3 currentSeatAnimationDelta() {
        int frame = entityData.get(SEAT_ANIMATION_FRAME);
        if (frame > 0) {
            double tick = frame - 1.0;
            if (tick <= 2.5) {
                double u = tick / 2.5;
                return lerpVec(new Vec3(0.0, 26.0, 18.0), new Vec3(0.0, 4.0, 15.0), u);
            }
            double u = (tick - 2.5) / 2.5;
            return lerpVec(new Vec3(0.0, 4.0, 15.0), Vec3.ZERO, u);
        }
        if (frame < 0) {
            double tick = -frame - 1.0;
            if (tick <= 2.5) {
                double u = tick / 2.5;
                return lerpVec(Vec3.ZERO, new Vec3(0.0, 3.0, 16.0), u);
            }
            double u = Math.min(1.0, (tick - 2.5) / 2.5);
            return lerpVec(new Vec3(0.0, 3.0, 16.0), new Vec3(0.0, 43.0, 18.0), u);
        }

        // ascend/descend each key p_seat Z by +/-2 in the original bbmodel.
        if (isAscending()) return new Vec3(0.0, 0.0, 2.0);
        if (isDescending()) return new Vec3(0.0, 0.0, -2.0);
        return Vec3.ZERO;
    }

    /**
     * Exact source hierarchy for the bubble anchor: body -> tail -> blades.
     * blades_spin rotates around BLADES_PIVOT itself, so it does not move that pivot; only the
     * tail steering rotation changes its position before the inherited body transform.
     */
    private Vec3 animatedBladesPoint() {
        Vec3 point = BLADES_PIVOT;
        if (isTurningLeft()) {
            // Source tail key: [0, +27.5, 0]; legacy bbmodel runtime direction = -Y.
            point = rotateAround(point, TAIL_PIVOT, new Vec3(0.0, -27.5, 0.0));
        } else if (isTurningRight()) {
            // Source tail key: [0, -27.5, 0]; legacy bbmodel runtime direction = +Y.
            point = rotateAround(point, TAIL_PIVOT, new Vec3(0.0, 27.5, 0.0));
        }
        return animatedBodyPoint(point, Vec3.ZERO);
    }

    /**
     * Applies the parent body animation to a model point. Input/output are source-model pixels.
     * This mirrors the ModelEngine rule that passenger/modelpart points inherit parent bones.
     */
    private Vec3 animatedBodyPoint(Vec3 basePoint, Vec3 localDelta) {
        Vec3 point = basePoint.add(localDelta);

        // idle and walk use the same 4-second body bob in the supplied bbmodel.
        double seconds = (tickCount % 80) / 20.0;
        double bodyY = sampleTwoKeyCatmull(seconds, -5.0, -6.0);

        double rawX = 0.0;
        double rawY;
        double rawZ;

        // ModelEngine priorities: steering p=20 outranks vertical p=15.
        if (isTurningLeft()) {
            rawY = -2.5;
            rawZ = 5.0;
        } else if (isTurningRight()) {
            rawY = 2.5;
            rawZ = -5.0;
        } else if (isDescending()) {
            rawX = 15.0;
            rawY = 0.0;
            rawZ = 0.0;
        } else if (isAscending()) {
            rawX = -15.0;
            rawY = 0.0;
            rawZ = 0.0;
        } else {
            rawY = sampleFourKeyCatmull(seconds, 0.0, 1.25, 0.0, -1.25);
            rawZ = sampleFourKeyCatmull(seconds, 0.0, -1.25, -1.5, -1.25);
        }

        // The source is bbmodel 4.10. Its legacy keyframe convention maps editor-space
        // rotation to (-X,-Y,+Z), the same transform used by the retained converter.
        Vec3 intendedRotation = new Vec3(-rawX, -rawY, rawZ);
        point = rotateAround(point, BODY_PIVOT, intendedRotation);
        return point.add(0.0, bodyY, 0.0);
    }

    /** Converts source model coordinates to the Gecko-rendered entity world coordinates. */
    private Vec3 modelPointToWorld(Vec3 modelPoint) {
        // convert_geometry stores Gecko X as -sourceX, while GeoEntityRenderer applies the
        // standard (180 - yaw) entity rotation. Those transforms cancel on X. Therefore the
        // gameplay point uses +sourceX for its lateral axis and -sourceZ for forward.
        double side = modelPoint.x / 16.0;
        double up = modelPoint.y / 16.0;
        double forward = -modelPoint.z / 16.0;
        double yaw = Math.toRadians(getYRot());
        double x = getX() + Math.cos(yaw) * side - Math.sin(yaw) * forward;
        double z = getZ() + Math.sin(yaw) * side + Math.cos(yaw) * forward;
        return new Vec3(x, getY() + up, z);
    }

    private static Vec3 rotateAround(Vec3 point, Vec3 pivot, Vec3 degrees) {
        Vec3 v = point.subtract(pivot);
        double rx = Math.toRadians(degrees.x);
        double ry = Math.toRadians(degrees.y);
        double rz = Math.toRadians(degrees.z);

        // Blockbench bone transform order: X, then Y, then Z around the bone pivot.
        double cx = Math.cos(rx), sx = Math.sin(rx);
        double y1 = v.y * cx - v.z * sx;
        double z1 = v.y * sx + v.z * cx;
        v = new Vec3(v.x, y1, z1);

        double cy = Math.cos(ry), sy = Math.sin(ry);
        double x2 = v.x * cy + v.z * sy;
        double z2 = -v.x * sy + v.z * cy;
        v = new Vec3(x2, v.y, z2);

        double cz = Math.cos(rz), sz = Math.sin(rz);
        double x3 = v.x * cz - v.y * sz;
        double y3 = v.x * sz + v.y * cz;
        return new Vec3(x3, y3, v.z).add(pivot);
    }

    private static Vec3 lerpVec(Vec3 from, Vec3 to, double t) {
        double u = clamp(t, 0.0, 1.0);
        return new Vec3(
            from.x + (to.x - from.x) * u,
            from.y + (to.y - from.y) * u,
            from.z + (to.z - from.z) * u
        );
    }

    /** Periodic Catmull-Rom for source keys at t=0 and t=2 in a 4-second loop. */
    private static double sampleTwoKeyCatmull(double seconds, double at0, double at2) {
        double t = ((seconds % 4.0) + 4.0) % 4.0;
        if (t < 2.0) return catmull(at2, at0, at2, at0, t / 2.0);
        return catmull(at0, at2, at0, at2, (t - 2.0) / 2.0);
    }

    /** Periodic Catmull-Rom for source keys at t=0,1,2,3,4. */
    private static double sampleFourKeyCatmull(double seconds, double v0, double v1, double v2, double v3) {
        double t = ((seconds % 4.0) + 4.0) % 4.0;
        int segment = (int)Math.floor(t);
        double u = t - segment;
        double[] v = {v0, v1, v2, v3};
        double p0 = v[(segment + 3) & 3];
        double p1 = v[segment & 3];
        double p2 = v[(segment + 1) & 3];
        double p3 = v[(segment + 2) & 3];
        return catmull(p0, p1, p2, p3, u);
    }

    private static double catmull(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        return 0.5 * ((2.0 * p1)
            + (-p0 + p2) * t
            + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2
            + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3);
    }



    @Override
    public boolean dismountsUnderwater() {
        // ModelEngine passenger seats remain mounted underwater; vanilla's generic vehicle
        // fallback must not eject the rider while the submarine is diving.
        return false;
    }

    @Override
    public float maxUpStep() {
        // model{...;step=1} in the supplied ModelEngine mob configuration.
        return 1.0f;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return true;
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setInvulnerable(true);
        setSilent(true);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        applySourceAttributes();
        this.blocksBuilding = true;
        // ~onSpawn effects in the source do not repeat on ModelEngine ~onLoad.
        initialLiftTicks = 0;
        spawnPoofPending = false;
        entityData.set(SPAWN_ANIMATION_ACTIVE, false);
        entityData.set(SEAT_ANIMATION_FRAME, 0);
        entityData.set(OWNER_UUID, tag.getString("SubmarineOwnerUuid"));
        entityData.set(OWNER_NAME, tag.getString("SubmarineOwnerName"));
        entityData.set(COLOR_ID, tag.getInt("SubmarineColor"));
        refreshOwnerNameTag();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("SubmarineOwnerUuid", entityData.get(OWNER_UUID));
        tag.putString("SubmarineOwnerName", entityData.get(OWNER_NAME));
        tag.putInt("SubmarineColor", entityData.get(COLOR_ID));
        // Transport is persistent by default. Rider input is intentionally transient.
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        // On the logical server, destructive removal is accepted only after owner-safe storage.
        // Chunk unload / player unload / dimension changes must still work normally, and client
        // removal packets must never be blocked.
        if (!level().isClientSide
            && (reason == Entity.RemovalReason.KILLED || reason == Entity.RemovalReason.DISCARDED)
            && !authorizedRemoval) {
            return;
        }
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // Player-owned transports are never destructible. Storage/OP cleanup uses discard() explicitly.
        return false;
    }

    @Override
    public void kill() {
        // Protect against /kill and other kill() paths. Intentional storage still uses discard().
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        /*
         * ModelEngine layers state animations by priority and blends them in/out (turn li/lo=5,
         * ascend/descend li/lo=10). The previous Fabric port split those states across three
         * GeckoLib controllers; when a controller returned STOP, bones could immediately fall
         * back to another controller and the visible lean/pitch snapped. A single locomotion
         * controller gives GeckoLib a real animation-to-animation transition every time.
         *
         * Eight ticks is deliberately between the source 5-tick steering and 10-tick vertical
         * blends: responsive enough to steer, but visibly fluid when changing direction/depth.
         */
        controllers.add(new AnimationController<>(this, "locomotion", 8, state -> {
            if (entityData.get(SPAWN_ANIMATION_ACTIVE)) return state.setAndContinue(SPAWN);

            if (isTurningLeft()) {
                if (isAscending()) return state.setAndContinue(TURN_LEFT_ASCEND);
                if (isDescending()) return state.setAndContinue(TURN_LEFT_DESCEND);
                return state.setAndContinue(TURN_LEFT);
            }
            if (isTurningRight()) {
                if (isAscending()) return state.setAndContinue(TURN_RIGHT_ASCEND);
                if (isDescending()) return state.setAndContinue(TURN_RIGHT_DESCEND);
                return state.setAndContinue(TURN_RIGHT);
            }
            if (isAscending()) return state.setAndContinue(ASCEND);
            if (isDescending()) return state.setAndContinue(DESCEND);
            if (isVehicle() || isInWaterOrBubble()) return state.setAndContinue(isMovingFromControls() ? WALK : IDLE);
            return state.setAndContinue(isMovingFromControls() ? WALK_LAND : IDLE_LAND);
        }));

        AnimationController<SubmarineEntity> hatch = new AnimationController<>(this, "hatch", 0,
            state -> PlayState.STOP);
        hatch.triggerableAnim("enter", ENTER);
        hatch.triggerableAnim("exit", EXIT);
        controllers.add(hatch);

        // The source starts blades_spin from its occupied mount mode and explicitly stops it on exit.
        controllers.add(new AnimationController<>(this, "blades", 6,
            state -> isVehicle() ? state.setAndContinue(BLADES) : PlayState.STOP));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
