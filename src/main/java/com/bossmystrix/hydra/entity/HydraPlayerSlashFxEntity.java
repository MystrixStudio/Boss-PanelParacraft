package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * R16 player pressure telegraph reconstructed from the supplied
 * {@code thearchivist_slash_fx.bbmodel}.
 *
 * <p>The authored animation is intentionally played 2.5x faster than R14.
 * Its original 1.54167 s collapse therefore lands at ~0.61667 s; the first
 * server-authoritative damaging tick is 13 (0.65 s). The visual remains fixed
 * at spawn, making immediate movement the intended high-reaction counterplay.</p>
 */
public final class HydraPlayerSlashFxEntity extends Entity implements GeoEntity {
    private static final RawAnimation SPAWN =
        RawAnimation.begin().thenPlay("animation.hydra_player_slash_fx.spawn");

    /** (1.54167 / 2.5) s * 20 TPS = 12.33336 -> first damaging server tick is 13. */
    public static final int DAMAGE_START_TICK = 13;
    /** Fast lethal window: a second pulse can still catch players who hesitate. */
    public static final int DAMAGE_END_TICK = 18;
    /** 2.5 s authored animation / 2.5x playback = 1.0 s. */
    public static final int LIFETIME_TICKS = 20;

    /** Exact requested horizontal footprint: 3 blocks by 3 blocks. */
    public static final double DAMAGE_HALF_EXTENT = 1.5;
    private static final double DAMAGE_HEIGHT = 3.0;

    /** Two heavy pulses (ticks 13 and 18) if a player fails the fast reaction check. */
    public static final float DAMAGE_PER_PULSE = 12.0f;
    private static final int DAMAGE_INTERVAL_TICKS = 5;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private HydraEntity owner;

    public HydraPlayerSlashFxEntity(EntityType<? extends HydraPlayerSlashFxEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void setOwner(HydraEntity owner) {
        this.owner = owner;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();

        if (level() instanceof ServerLevel serverLevel
            && tickCount >= DAMAGE_START_TICK
            && tickCount <= DAMAGE_END_TICK
            && ((tickCount - DAMAGE_START_TICK) % DAMAGE_INTERVAL_TICKS) == 0) {
            damagePlayers(serverLevel);
        }

        if (tickCount >= LIFETIME_TICKS) {
            discard();
        }
    }

    private void damagePlayers(ServerLevel level) {
        AABB damageBox = new AABB(
            getX() - DAMAGE_HALF_EXTENT,
            getY() - 0.20,
            getZ() - DAMAGE_HALF_EXTENT,
            getX() + DAMAGE_HALF_EXTENT,
            getY() + DAMAGE_HEIGHT,
            getZ() + DAMAGE_HALF_EXTENT
        );

        for (ServerPlayer player : level.getEntitiesOfClass(
            ServerPlayer.class,
            damageBox,
            player -> player.isAlive() && !player.isSpectator()
        )) {
            boolean hurt = owner != null && owner.isAlive()
                ? player.hurt(level.damageSources().mobAttack(owner), owner.scaleDamage(DAMAGE_PER_PULSE))
                : player.hurt(level.damageSources().generic(), DAMAGE_PER_PULSE);

            if (hurt) {
                ServerPlayNetworking.send(player, HydraScreenFxPayload.corruption(9, 0.72f));
                HydraDiagnostics.event("PLAYER_SLASH_HIT", "Slash FX #" + getId()
                    + " hit " + player.getName().getString() + "#" + player.getId()
                    + " damage=" + (owner == null ? DAMAGE_PER_PULSE : owner.scaleDamage(DAMAGE_PER_PULSE)) + " tick=" + tickCount);
            }
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "spawn", 0, state -> state.setAndContinue(SPAWN)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
