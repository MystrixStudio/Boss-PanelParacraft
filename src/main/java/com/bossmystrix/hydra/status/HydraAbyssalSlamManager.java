package com.bossmystrix.hydra.status;

import com.bossmystrix.hydra.combat.HydraFriendlyFire;
import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import com.bossmystrix.hydra.registry.ModEffects;
import com.bossmystrix.hydra.registry.ModParticles;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative movement phase for {@code abyssal_disorientation}.
 *
 * <p>While the MobEffect exists the player's horizontal position is pinned, but combat input is
 * untouched: looking, melee attacks, bows/crossbows and shields keep working normally. When the
 * MobEffect disappears the same state transitions into a forced vertical slam. The landing uses an
 * explosion DamageSource so normal totem-of-undying protection can trigger.</p>
 */
public final class HydraAbyssalSlamManager {
    private static final double MAX_ASCENT = 11.0;
    private static final double ASCENT_SPEED = 0.19;
    private static final double SLAM_SPEED = -2.85;
    private static final float DIRECT_IMPACT_MIN_DAMAGE = 4000.0f;
    private static final float SPLASH_DAMAGE = 12.0f;
    private static final double SPLASH_RADIUS = 6.0;

    private static final Map<UUID, State> ACTIVE = new HashMap<>();

    /** Records the Hydra that authored the effect. Safe to call before addEffect(). */
    public static void arm(ServerPlayer player, HydraEntity hydra) {
        if (player == null || !player.isAlive() || player.isSpectator()) return;
        State state = ACTIVE.computeIfAbsent(player.getUUID(), ignored -> new State());
        state.dimension = player.level().dimension();
        state.lockX = player.getX();
        state.lockZ = player.getZ();
        state.startY = player.getY();
        state.phase = Phase.ASCENDING;
        state.hydraId = hydra == null ? null : hydra.getUUID();
    }

    public static boolean isControlled(ServerPlayer player) {
        return player != null && ACTIVE.containsKey(player.getUUID());
    }

    public static void tick(MinecraftServer server) {
        // Discover effects created by commands/other systems too. Roar-created effects are normally
        // already armed with a Hydra UUID, so this is only a fail-safe and never scans world entities.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.hasEffect(ModEffects.ABYSSAL_DISORIENTATION) && !ACTIVE.containsKey(player.getUUID())) {
                arm(player, null);
            }
        }

        Iterator<Map.Entry<UUID, State>> iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, State> entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            State state = entry.getValue();

            if (player == null) {
                iterator.remove();
                continue;
            }
            if (!player.isAlive() || player.isSpectator() || state.dimension == null
                || !player.level().dimension().equals(state.dimension)) {
                iterator.remove();
                continue;
            }

            boolean effectActive = player.hasEffect(ModEffects.ABYSSAL_DISORIENTATION);
            if (effectActive) {
                if (state.phase != Phase.ASCENDING) {
                    state.phase = Phase.ASCENDING;
                    state.lockX = player.getX();
                    state.lockZ = player.getZ();
                    state.startY = player.getY();
                }
                tickAscent(player, state);
                continue;
            }

            if (state.phase == Phase.ASCENDING) {
                state.phase = Phase.SLAMMING;
                // Horizontal combat remains possible, but movement remains pinned until impact.
                player.setDeltaMovement(0.0, SLAM_SPEED, 0.0);
                player.hurtMarked = true;
                HydraDiagnostics.event("ABYSSAL_SLAM_START", player.getGameProfile().getName()
                    + " released from abyssal levitation at y=" + String.format("%.2f", player.getY()));
            }

            if (tickSlam(server, player, state)) {
                iterator.remove();
            }
        }
    }

    private static void tickAscent(ServerPlayer player, State state) {
        player.setSprinting(false);
        player.setPos(state.lockX, player.getY(), state.lockZ);

        Vec3 velocity = player.getDeltaMovement();
        double ceiling = state.startY + MAX_ASCENT;
        double y = player.getY() >= ceiling ? Math.min(0.0, velocity.y) : ASCENT_SPEED;
        player.setDeltaMovement(0.0, y, 0.0);
        player.resetFallDistance();
        player.hurtMarked = true;
    }

    /** @return true after impact/cleanup. */
    private static boolean tickSlam(MinecraftServer server, ServerPlayer player, State state) {
        player.setSprinting(false);
        player.setPos(state.lockX, player.getY(), state.lockZ);

        if (!player.onGround()) {
            // Suppress vanilla fall damage entirely: the authored impact below is the only damage
            // event. This prevents accidental extra durability loss or a premature low-health death.
            player.resetFallDistance();
            player.setDeltaMovement(0.0, Math.min(player.getDeltaMovement().y, SLAM_SPEED), 0.0);
            player.hurtMarked = true;
            return false;
        }
        player.resetFallDistance();

        ServerLevel level = (ServerLevel) player.level();
        HydraEntity hydra = resolveHydra(server, level, state.hydraId);
        impact(level, player, hydra);
        return true;
    }

    private static HydraEntity resolveHydra(MinecraftServer server, ServerLevel level, UUID hydraId) {
        if (hydraId == null) return null;
        Entity entity = level.getEntity(hydraId);
        return entity instanceof HydraEntity hydra ? hydra : null;
    }

    private static void impact(ServerLevel level, ServerPlayer player, HydraEntity hydra) {
        Vec3 p = player.position();

        // Lethal magical impact: minecraft:magic bypasses armor in 1.21.1, so this mechanic can
        // pop a vanilla totem without consuming armor durability. The explosion remains visual.
        float effectiveHealth = player.getHealth() + player.getAbsorptionAmount();
        float lethalDamage = Math.max(DIRECT_IMPACT_MIN_DAMAGE, (effectiveHealth + 20.0f) * 80.0f);
        // The player may defend with a shield during the levitation phase, but the actual ground
        // collision is an omnidirectional slam rather than a frontal melee strike.
        player.stopUsingItem();
        DamageSource slamSource = hydra == null
            ? level.damageSources().magic()
            : level.damageSources().indirectMagic(hydra, hydra);
        player.hurt(slamSource, lethalDamage);

        // Nearby players receive boss-scale splash pressure, not the forced lethal direct hit.
        AABB area = player.getBoundingBox().inflate(SPLASH_RADIUS);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
            e -> e.isAlive() && e != player && e != hydra && (hydra == null || !HydraFriendlyFire.isOwnedSummon(e, hydra)))) {
            double distance = Math.sqrt(victim.distanceToSqr(p));
            if (distance > SPLASH_RADIUS) continue;
            float falloff = (float) Math.max(0.25, 1.0 - distance / SPLASH_RADIUS);
            victim.hurt(level.damageSources().explosion(hydra, hydra), SPLASH_DAMAGE * falloff);
            Vec3 away = victim.position().subtract(p).multiply(1.0, 0.0, 1.0);
            if (away.lengthSqr() > 1.0e-5) {
                away = away.normalize();
                victim.setDeltaMovement(victim.getDeltaMovement().add(away.scale(1.35)).add(0.0, 0.62, 0.0));
                victim.hurtMarked = true;
            }
        }

        // Visual explosion only: no block destruction and no second damage event after a totem pops.
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, p.x, p.y + 0.25, p.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.FLASH, p.x, p.y + 0.65, p.z, 3, 0.45, 0.35, 0.45, 0.0);
        level.sendParticles(ModParticles.HYDRA_FIREBALL, p.x, p.y + 0.35, p.z, 5, 0.55, 0.25, 0.55, 0.0);
        level.sendParticles(ModParticles.HYDRA_SPARK, p.x, p.y + 0.55, p.z, 30, 1.25, 0.65, 1.25, 0.11);
        level.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.2f, 0.62f);
        ServerPlayNetworking.send(player, HydraScreenFxPayload.impact(16, 1.20f));

        HydraDiagnostics.event("ABYSSAL_SLAM_IMPACT", "player=" + player.getGameProfile().getName()
            + " hydra=" + (hydra == null ? "none" : "#" + hydra.getId())
            + " directArmorBypassDamage=" + String.format("%.1f", lethalDamage));
    }

    public static void clearAll() {
        ACTIVE.clear();
    }

    private enum Phase { ASCENDING, SLAMMING }

    private static final class State {
        ResourceKey<Level> dimension;
        UUID hydraId;
        double lockX;
        double lockZ;
        double startY;
        Phase phase = Phase.ASCENDING;
    }

    private HydraAbyssalSlamManager() {}
}
