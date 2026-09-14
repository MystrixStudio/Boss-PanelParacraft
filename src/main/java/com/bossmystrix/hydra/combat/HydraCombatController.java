package com.bossmystrix.hydra.combat;

import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.entity.HydraCandleWarriorEntity;
import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.generated.GeneratedCombatAnchors;
import com.bossmystrix.hydra.generated.GeneratedMultipartHitboxes;
import com.bossmystrix.hydra.entity.HydraGroundCrackEntity;
import com.bossmystrix.hydra.entity.HydraPlayerSlashFxEntity;
import com.bossmystrix.hydra.entity.HydraSummonHoleEntity;
import com.bossmystrix.hydra.entity.HydraSummonMinionEntity;
import com.bossmystrix.hydra.entity.HydraOrbProjectile;
import com.bossmystrix.hydra.network.HydraRoarPayload;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import com.bossmystrix.hydra.network.HydraAttackVfxPayload;
import com.bossmystrix.hydra.network.HydraVfxDispatcher;
import com.bossmystrix.hydra.registry.ModEntities;
import com.bossmystrix.hydra.registry.ModSounds;
import com.bossmystrix.hydra.registry.ModParticles;
import com.bossmystrix.hydra.registry.ModEffects;
import com.bossmystrix.hydra.registry.ModDamageTypes;
import com.bossmystrix.hydra.util.HydraMath;
import com.bossmystrix.hydra.util.HydraScale;
import com.bossmystrix.hydra.status.HydraStunManager;
import com.bossmystrix.hydra.status.HydraAbyssalSlamManager;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Server-authoritative replacement for the original MythicMobs skill graph.
 * Timings are expressed in vanilla ticks and mirror the source YAML.
 */
public final class HydraCombatController {
    // R16 movement-pressure attack. Once combat has started, every eligible player in the
    // Hydra dimension receives the slash telegraph under their feet. The authored FX is played
    // 2.5x faster, leaving only ~0.62 s of visual warning before the 3x3 area becomes lethal.
    private static final int PLAYER_SLASH_FIRST_DELAY_TICKS = 80;
    private static final int PLAYER_SLASH_INTERVAL_TICKS = 160;

    // R17 Tower Skeleton reinforcements. The source boss creates six summon holes in a radius-12
    // ring; Hydra adapts that mechanic to player count/health while enforcing a hard minion cap.
    private static final int SUMMON_FIRST_DELAY_TICKS = 200;      // 10 s after combat begins
    private static final int SUMMON_INTERVAL_TICKS = 480;         // then every 24 s
    private static final double SUMMON_PLAYER_RADIUS = 48.0;
    private static final double SUMMON_RING_MIN_RADIUS = 10.0;
    private static final double SUMMON_RING_MAX_RADIUS = 14.0;

    // R29/R39 anti-corner pressure. The native HydraOrbProjectile is reused for every barrage and
    // ranged pattern, preserving one bounded custom collision/impact implementation without the
    // vanilla Ender Dragon projectile renderer.
    private static final int DRAGON_FIREBALL_FIRST_DELAY_TICKS = 80;
    private static final int DRAGON_FIREBALL_INTERVAL_TICKS = 90;
    private static final double DRAGON_FIREBALL_MIN_PRESSURE_DISTANCE = 18.0;
    private static final double DRAGON_FIREBALL_MAX_TARGET_DISTANCE = 96.0;
    // R31 barrage: once anti-camp pressure triggers, the Hydra does not throw one lonely orb.
    // It paints at least ten distinct impact points across the active players. On small servers
    // those points fan out around the same player(s), creating a dodgeable dragon-breath barrage;
    // on larger servers the shots are distributed round-robin across different players first.
    private static final int DRAGON_FIREBALL_BARRAGE_MIN_SHOTS = 18;
    private static final int DRAGON_FIREBALL_BARRAGE_PHASE_TWO_SHOTS = 26;
    private static final int DRAGON_FIREBALL_BARRAGE_PHASE_THREE_SHOTS = 36;
    // R48 player scaling: very large raids add up to 12 more shots. At 80 eligible players this
    // produces 30/38/48-shot phase barrages while the hard live-projectile budget remains bounded.
    private static final int DRAGON_FIREBALL_PLAYER_SCALE_START = 8;
    private static final int DRAGON_FIREBALL_PLAYER_SCALE_STEP = 4;
    private static final int DRAGON_FIREBALL_PLAYER_SCALE_BONUS_CAP = 12;
    // Hard server-side projectile budget. Counted only when a volley starts, never every tick.
    private static final int MAX_LIVE_HYDRA_DRAGON_FIREBALLS = 48;
    private static final double DRAGON_FIREBALL_BARRAGE_SCATTER_MIN = 2.5;
    private static final double DRAGON_FIREBALL_BARRAGE_SCATTER_MAX = 7.0;

    // R36 additional ranged patterns. These reuse the existing head-1/head-4 flamethrower
    // animations and the custom HydraOrbProjectile entity: no new animation assets, projectile
    // physics or lingering-cloud logic are duplicated. The cadence is intentionally lower than
    // the anti-corner barrage so the boss gains variety without filling the arena every second.
    private static final int RANGED_PATTERN_FIRST_DELAY_TICKS = 190;
    private static final int RANGED_PATTERN_INTERVAL_TICKS = 260;
    private static final double RANGED_PATTERN_MIN_DISTANCE = 14.0;
    private static final double RANGED_PATTERN_MAX_DISTANCE = 84.0;
    private static final int RANGED_FAN_SHOTS = 7;
    private static final int RANGED_CROSSFIRE_SHOTS = 10;

    // The only Archivist mob ported in R29 is its actual Candle Warrior summon. These corrupted
    // purple adds appear around isolated/corner players and force them to leave safe geometry.
    private static final int CANDLE_AMBUSH_FIRST_DELAY_TICKS = 280;
    private static final int CANDLE_AMBUSH_INTERVAL_TICKS = 440;
    private static final int CANDLE_AMBUSH_BASE_COUNT = 2;
    private static final int CANDLE_AMBUSH_CAP = 12;
    private static final double CANDLE_AMBUSH_MIN_RADIUS = 4.0;
    private static final double CANDLE_AMBUSH_MAX_RADIUS = 7.0;

    // R16 scripted leap-turn trajectory. The animation already cues takeoff at tick 20 and
    // landing at tick 40, so the server moves the whole Hydra through a 20-block parabola over
    // exactly that interval. This keeps the model, multipart hurtboxes and attack rotation aligned.
    private static final int LEAP_TAKEOFF_TICK = 20;
    private static final int LEAP_LAND_TICK = 40;
    private static final double LEAP_APEX_HEIGHT = 20.0;

    // R49 unavoidable Expansive Explosion. Eligible players are snapshotted when the Hydra lands.
    // The visual front still travels outward, but its gameplay trigger uses each captured player's
    // ORIGINAL radial distance. Jumping, hiding, changing height or running outside the ring after
    // the cast has begun therefore cannot dodge the impact. SPACE x15 remains the escape mechanic.
    private static final double LANDING_WAVE_MAX_RADIUS = 64.0;
    private static final double LANDING_WAVE_SPEED = 1.25;
    private static final double LANDING_WAVE_THICKNESS = 1.60;
    private static final float LANDING_WAVE_DAMAGE = 12.0f;
    private static final double LANDING_WAVE_KNOCKBACK = 2.20;

    // R26 visual pass: the generic vanilla EXPLOSION/POOF/DUST cloud from R25 is gone. The
    // supplied Explosive Enhancement 1.3.2 JAR was inspected and its normal explosion stack was
    // adapted under the BossMystrix namespace: animated horizontal blastwave + animated fireball
    // + mushroom smoke + sparks. The source textures are recolored to an infected-purple palette.
    // Gameplay remains server-authoritative and still uses the moving R24 hit band.
    private static final int LANDING_WAVE_VISUAL_INTERVAL = 3;
    private static final double LANDING_WAVE_VISUAL_TRACKING_RADIUS_SQ = 320.0 * 320.0;
    private static final double LANDING_WAVE_INITIAL_POWER = 8.5;
    private static final double LANDING_WAVE_NODE_POWER = 3.45;
    private static final double LANDING_WAVE_MACRO_BURST_START_RADIUS = 7.0;
    private static final double LANDING_WAVE_MACRO_BURST_STEP = 7.0;
    private static final int LANDING_WAVE_MACRO_BURST_POINTS = 8;
    private static final double LANDING_WAVE_MACRO_POWER = 5.25;

    // R22 Blockbench-synchronized spotted roar. The spot_player animation itself is triggered
    // 10 ticks after startSpot(). In Blockbench the authored roar window is 1.25s -> 2.25s,
    // therefore the disruption starts 25 animation ticks later and lasts exactly 20 ticks (1s).
    private static final int SPOT_ANIMATION_DELAY_TICKS = 10;
    private static final int ROAR_LOCAL_START_TICKS = 25;   // 1.25 s
    private static final int ROAR_LOCAL_END_TICKS = 45;     // 2.25 s
    private static final int ROAR_DISRUPTION_DELAY_TICKS = SPOT_ANIMATION_DELAY_TICKS + ROAR_LOCAL_START_TICKS;
    private static final int ROAR_DISRUPTION_DURATION_TICKS = ROAR_LOCAL_END_TICKS - ROAR_LOCAL_START_TICKS;
    private static final int ROAR_INVENTORY_SHUFFLE_INTERVAL_TICKS = 4;

    // R72 smart tracker: recent attacker first, nearest eligible player otherwise.
    private static final int TRACKER_AGGRESSOR_MEMORY_TICKS = 100; // 5 seconds

    // R72 Repulsor anti-friction follow-through.
    private static final int REPULSOR_SUSTAIN_TICKS = 8;
    private static final double REPULSOR_GROUND_LIFT = 0.10;

    // R40 reusable roar variants. The authored spot_player animation/audio is shared; only the
    // server-authoritative consequence changes. Both special consequences are real MobEffects.
    private static final int ABYSSAL_ROAR_EFFECT_TICKS = 140;   // 7.0 s
    private static final int INVERTED_ROAR_EFFECT_TICKS = 100;  // 5.0 s
    private static final int SPECIAL_ROAR_FIRST_DELAY_TICKS = 420;
    private static final int SPECIAL_ROAR_INTERVAL_TICKS = 520;

    // R33 physical mouth-bite combat. Activation is measured from each living head's authored
    // jaw anchor rather than from the Hydra owner AABB, so a player has to actually be near a
    // mouth. The bite then uses the animated jaw samples for ticks 20..26; terrain blocks the
    // attack and each player can be damaged at most once by one bite timeline.
    private static final double BITE_TRIGGER_RADIUS = HydraScale.distance(7.0);
    private static final double BITE_TRIGGER_VERTICAL = HydraScale.distance(4.5);
    private static final double BITE_HIT_RADIUS = HydraScale.distance(3.15);
    private static final double BITE_HIT_VERTICAL = HydraScale.distance(3.0);
    private static final float BITE_DAMAGE = 14.0f;
    private static final double BITE_KNOCKBACK = 1.25;
    private static final double BITE_LIFT = 0.65;

    private final HydraEntity hydra;
    private final EnumMap<Action, Integer> cooldown = new EnumMap<>(Action.class);
    private final EnumMap<Head, HeadTimeline> headTimelines = new EnumMap<>(Head.class);
    private final Map<UUID, Double> threat = new HashMap<>();
    private final Set<UUID> tailVictims = new HashSet<>();
    private final Map<UUID, RepulsorPushState> repulsorPushes = new HashMap<>();

    private LivingEntity target;
    private UUID recentAggressorUuid;
    private long recentAggressorExpiresAt;
    private boolean adminTrackerLocked;
    private BodyAction bodyAction = BodyAction.NONE;
    private int bodyTick;
    private int globalCooldown;
    private int biteCenterLock, biteLeftLock, biteRightLock;
    private int tailSwipeLock, leapLock, flamethrowerLock, roarLock;
    private int growlClock;
    private int spotAnimationDelay;
    private int roarDisruptionDelay;
    private int roarDisruptionTicks;
    private RoarVariant roarVariant = RoarVariant.CHAOTIC;
    private int specialRoarCooldown = SPECIAL_ROAR_FIRST_DELAY_TICKS;
    private int playerSlashCooldown = PLAYER_SLASH_FIRST_DELAY_TICKS;
    private int summonCooldown = SUMMON_FIRST_DELAY_TICKS;
    private int dragonFireballCooldown = DRAGON_FIREBALL_FIRST_DELAY_TICKS;
    private int rangedPatternCooldown = RANGED_PATTERN_FIRST_DELAY_TICKS;
    private int candleAmbushCooldown = CANDLE_AMBUSH_FIRST_DELAY_TICKS;
    private GroundWave groundWave;
    private LandingShockwave landingShockwave;
    private double leapBaseY = Double.NaN;
    private int multipartHeadBreakStartTick = Integer.MIN_VALUE;

    public HydraCombatController(HydraEntity hydra) {
        this.hydra = hydra;
    }

    public void addThreat(Entity source, float amount) {
        if (source instanceof Player player) {
            threat.merge(player.getUUID(), (double)Math.max(1f, amount), Double::sum);
            recentAggressorUuid = player.getUUID();
            recentAggressorExpiresAt = hydra.level().getGameTime() + TRACKER_AGGRESSOR_MEMORY_TICKS;
            if (player.isAlive() && !player.isSpectator()) {
                target = player;
                hydra.setTarget(player);
            }
        }
    }

    public void tick(ServerLevel level) {
        tickCounters();
        tickGroundWave(level);
        tickHeadTimelines(level);
        tickBody(level);
        tickLandingShockwave(level);

        if (!hydra.isAlive()) {
            roarDisruptionDelay = 0;
            roarDisruptionTicks = 0;
            roarVariant = RoarVariant.CHAOTIC;
            landingShockwave = null;
            repulsorPushes.clear();
            return;
        }

        // R72 Repulsor sustain runs even if autonomous AI is paused.
        tickRepulsorPush(level);

        // R22: an already-authored roar window keeps running even if an OP pauses autonomous AI.
        // This preserves the exact Blockbench 1.25s -> 2.25s disruption timing.
        tickRoarDisruption(level);

        // R21 operator panel: PAUSE AI stops autonomous targeting/attack selection and timed
        // pressure waves, while already-started/forced animation timelines continue above.
        if (hydra.isAdminAiPaused()) return;

        tickPlayerSlashPressure(level);
        tickSummonPressure(level);
        tickDragonFireballPressure(level);
        tickRangedPatternPressure(level);
        tickCandleAmbush(level);
        // R42: ABISAL/INVERTIDO are director-only mechanics. They are triggered from the OP
        // panel and no longer selected randomly by autonomous AI.
        if ((hydra.tickCount % 10) == 0) selectTarget(level);
        if (target == null || !target.isAlive() || target.distanceToSqr(hydra) > HydraScale.distance(32.0) * HydraScale.distance(32.0)) return;

        hydra.setTarget(target);
        if (!hydra.isCombatStarted()) {
            hydra.setCombatStarted(true);
            if (ready(Action.SPOT)) startSpot(level, RoarVariant.CHAOTIC);
        }

        growlClock++;
        if (growlClock >= 60) {
            growlClock = 0;
            if (hydra.getRandom().nextFloat() < 0.5f)
                playSound(level, ModSounds.GROWL, 4f, .9f, 1.1f, "ambient_growl");
        }

        // Same cadence/order as the source skill list.
        if ((hydra.tickCount % 5) == 0) checkBites(level);
        if ((hydra.tickCount % 20) == 0) checkMajorAttacks(level);
        tickTurning();
    }

    private void tickPlayerSlashPressure(ServerLevel level) {
        if (!hydra.isCombatStarted()) {
            playerSlashCooldown = PLAYER_SLASH_FIRST_DELAY_TICKS;
            return;
        }

        if (playerSlashCooldown > 0) {
            playerSlashCooldown--;
            if (playerSlashCooldown > 0) return;
        }

        int spawned = 0;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            spawnPlayerSlash(level, player);
            spawned++;
        }

        // Do not burn the full cooldown if nobody is currently inside the encounter area.
        playerSlashCooldown = spawned > 0 ? PLAYER_SLASH_INTERVAL_TICKS : 20;
        if (spawned > 0) {
            HydraDiagnostics.event("PLAYER_SLASH", "Hydra #" + hydra.getId()
                + " spawned movement-pressure FX under " + spawned + " player(s)");
        }
    }

    private void spawnPlayerSlash(ServerLevel level, ServerPlayer player) {
        HydraPlayerSlashFxEntity slash = new HydraPlayerSlashFxEntity(ModEntities.PLAYER_SLASH_FX, level);
        slash.setPos(player.getX(), findGroundY(level, player), player.getZ());
        slash.setYRot(hydra.getRandom().nextFloat() * 360.0f);
        slash.setOwner(hydra);
        level.addFreshEntity(slash);

        // R16: the supplied magic_ground2.ogg is the reaction cue. It is emitted at the marker,
        // so every player receives an immediate positional warning exactly where danger spawned.
        level.playSound(null, slash.getX(), slash.getY(), slash.getZ(),
            ModSounds.PLAYER_SLASH_WARNING, SoundSource.HOSTILE, 2.5f, 1.0f);
    }

    /**
     * Resolve the actual floor below the player instead of using the world heightmap. This keeps
     * the telegraph on cave floors, slabs and indoor arenas and still works if the player jumps
     * at the instant the attack is spawned.
     */
    private static double findGroundY(ServerLevel level, ServerPlayer player) {
        return findGroundY(level, player.getX(), player.getY(), player.getZ());
    }

    private static double findGroundY(ServerLevel level, double x, double startY, double z) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(
            Mth.floor(x),
            Mth.floor(startY - 0.01),
            Mth.floor(z)
        );

        for (int depth = 0; depth < 24; depth++) {
            var state = level.getBlockState(cursor);
            var shape = state.getCollisionShape(level, cursor);
            if (!shape.isEmpty()) {
                return cursor.getY() + shape.max(Direction.Axis.Y) + 0.02;
            }
            cursor.move(Direction.DOWN);
        }

        // Rare fallback (void/flying/open shaft): keep the effect near the requested Y instead
        // of jumping to the overworld heightmap, which would be wrong inside underground arenas.
        return startY + 0.02;
    }

    private void tickSummonPressure(ServerLevel level) {
        if (!hydra.isCombatStarted()) {
            summonCooldown = SUMMON_FIRST_DELAY_TICKS;
            return;
        }

        if (summonCooldown > 0) {
            summonCooldown--;
            if (summonCooldown > 0) return;
        }

        int participants = 0;
        double radiusSq = SUMMON_PLAYER_RADIUS * SUMMON_PLAYER_RADIUS;
        for (ServerPlayer player : level.players()) {
            if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(hydra) <= radiusSq) participants++;
        }
        if (participants == 0) {
            summonCooldown = 20;
            return;
        }

        int phaseBonus = hydra.getHealth() <= hydra.getMaxHealth() * 0.50f ? 2
            : hydra.getHealth() <= hydra.getMaxHealth() * 0.75f ? 1 : 0;
        int requestedWave = Mth.clamp(3 + participants + phaseBonus, 4, 8);
        int minionCap = Mth.clamp(6 + participants * 2 + phaseBonus * 2, 8, 16);

        int active = level.getEntitiesOfClass(
            HydraSummonMinionEntity.class,
            hydra.getBoundingBox().inflate(80.0),
            minion -> minion.isAlive() && minion.isOwnedBy(hydra)
        ).size();

        int count = Math.min(requestedWave, Math.max(0, minionCap - active));
        if (count <= 0) {
            // Recheck sooner than a full wave interval once players clear some adds.
            summonCooldown = 80;
            return;
        }

        spawnSummonWave(level, count);
        summonCooldown = SUMMON_INTERVAL_TICKS;
        globalCooldown = Math.max(globalCooldown, 40); // readable two-second cast window
        roarLock = Math.max(roarLock, 40);
        playSound(level, ModSounds.SUMMON_CHANT, 7.0f, 0.95f, 1.05f, "tower_skeleton_summon_chant");
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
            hydra.getX(), hydra.getY() + 2.0, hydra.getZ(), 40, 2.0, 1.2, 2.0, 0.04);
        sendSummonCorruptionPulse(level, 46.0, 14, 0.48f);
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.SUMMON, 0, 34, 0.92f, 64.0);

        HydraDiagnostics.event("SUMMON_WAVE", "Hydra #" + hydra.getId()
            + " opened " + count + " Tower Skeleton summon holes"
            + " participants=" + participants + " active=" + active + "/" + minionCap
            + " phaseBonus=" + phaseBonus);
    }

    private void sendSummonCorruptionPulse(ServerLevel level, double radius, int durationTicks, float intensity) {
        double radiusSq = radius * radius;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            if (player.distanceToSqr(hydra) > radiusSq) continue;
            ServerPlayNetworking.send(player, HydraScreenFxPayload.corruption(durationTicks, intensity));
        }
    }

    private void spawnSummonWave(ServerLevel level, int count) {
        double baseAngle = hydra.getRandom().nextDouble() * Math.PI * 2.0;
        for (int i = 0; i < count; i++) {
            double spacing = (Math.PI * 2.0 * i) / count;
            double jitter = (hydra.getRandom().nextDouble() - 0.5) * 0.22;
            double angle = baseAngle + spacing + jitter;
            double radius = SUMMON_RING_MIN_RADIUS
                + hydra.getRandom().nextDouble() * (SUMMON_RING_MAX_RADIUS - SUMMON_RING_MIN_RADIUS);

            double x = hydra.getX() + Math.cos(angle) * radius;
            double z = hydra.getZ() + Math.sin(angle) * radius;
            double y = findGroundY(level, x, hydra.getY() + 4.0, z);

            HydraSummonHoleEntity hole = new HydraSummonHoleEntity(ModEntities.HYDRA_SUMMON_HOLE, level);
            hole.setPos(x, y, z);
            hole.setYRot((float)Math.toDegrees(angle) + 90.0f);
            hole.configure(hydra, HydraSummonHoleEntity.MIN_SPAWN_DELAY
                + hydra.getRandom().nextInt(HydraSummonHoleEntity.MAX_SPAWN_DELAY
                    - HydraSummonHoleEntity.MIN_SPAWN_DELAY + 1));
            level.addFreshEntity(hole);
        }
    }

    /**
     * Fire a custom HydraOrbProjectile barrage when somebody is exploiting distance, walls or a
     * corner. The projectile itself remains vanilla, so every successful impact creates the
     * Ender Dragon's real lingering dragon-breath cloud and obeys vanilla block collision.
     */
    private void tickDragonFireballPressure(ServerLevel level) {
        if (!hydra.isCombatStarted()) {
            dragonFireballCooldown = DRAGON_FIREBALL_FIRST_DELAY_TICKS;
            return;
        }
        if (dragonFireballCooldown > 0 && --dragonFireballCooldown > 0) return;

        List<ServerPlayer> pressure = pressureCandidates(level);
        // R48: orbs are now a core raid-pressure mechanic, not only an anti-corner fallback.
        // Campers still receive priority ordering, but a clean 80-player stack also gets barrages.
        List<ServerPlayer> targets = barrageTargets(level, pressure);
        if (targets.isEmpty()) {
            dragonFireballCooldown = 30;
            return;
        }
        int shots = dragonFireballBarrageShotCount(targets.size());
        int fired = launchDragonFireballBarrage(level, targets, shots, "automatic_pressure");
        if (fired <= 0) {
            dragonFireballCooldown = 30;
            return;
        }
        dragonFireballCooldown = DRAGON_FIREBALL_INTERVAL_TICKS;
        rangedPatternCooldown = Math.max(rangedPatternCooldown, 70);
    }

    private int dragonFireballBarrageShotCount(int targetCount) {
        float healthRatio = hydra.getHealth() / Math.max(1.0f, hydra.getMaxHealth());
        int base = healthRatio <= 0.25f
            ? DRAGON_FIREBALL_BARRAGE_PHASE_THREE_SHOTS
            : healthRatio <= 0.50f
                ? DRAGON_FIREBALL_BARRAGE_PHASE_TWO_SHOTS
                : DRAGON_FIREBALL_BARRAGE_MIN_SHOTS;
        int extraPlayers = Math.max(0, targetCount - DRAGON_FIREBALL_PLAYER_SCALE_START);
        int bonus = Math.min(DRAGON_FIREBALL_PLAYER_SCALE_BONUS_CAP,
            (extraPlayers + DRAGON_FIREBALL_PLAYER_SCALE_STEP - 1) / DRAGON_FIREBALL_PLAYER_SCALE_STEP);
        return Math.min(MAX_LIVE_HYDRA_DRAGON_FIREBALLS, base + bonus);
    }

    /**
     * Preserve pressure order, then append every other valid player in range. This means a
     * camper starts the mechanic, but the volley can pressure the whole team instead of stacking
     * all ten clouds on one person when several players are present.
     */
    private List<ServerPlayer> barrageTargets(ServerLevel level, List<ServerPlayer> preferred) {
        LinkedHashSet<ServerPlayer> ordered = new LinkedHashSet<>(preferred);
        double maxSq = DRAGON_FIREBALL_MAX_TARGET_DISTANCE * DRAGON_FIREBALL_MAX_TARGET_DISTANCE;
        level.players().stream()
            .filter(player -> player.isAlive() && !player.isSpectator())
            .filter(player -> player.distanceToSqr(hydra) <= maxSq)
            .sorted(Comparator.comparingDouble((ServerPlayer p) -> pressureScore(level, p)).reversed())
            .forEach(ordered::add);
        return new ArrayList<>(ordered);
    }

    private int launchDragonFireballBarrage(ServerLevel level, List<ServerPlayer> targets, int requestedShots, String reason) {
        if (targets == null || targets.isEmpty() || requestedShots <= 0) return 0;
        int shots = Math.max(DRAGON_FIREBALL_BARRAGE_MIN_SHOTS, requestedShots);
        shots = Math.min(shots, availableHydraFireballBudget(level));
        if (shots <= 0) return 0;
        int chargeHead = !hydra.isHeadMissing(1) ? 1 : 4;
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.FIREBALL_CHARGE, chargeHead, 28, 1.12f, 80.0);

        // R32: a short infected-purple post pulse warns every distinct player that this volley
        // is targeting. The projectile/cloud mechanics remain vanilla and server-authoritative.
        for (ServerPlayer warned : new LinkedHashSet<>(targets)) {
            if (warned.isAlive() && !warned.isSpectator()) {
                ServerPlayNetworking.send(warned, HydraScreenFxPayload.corruption(16, 0.62f));
            }
        }

        int fired = 0;
        for (int i = 0; i < shots; i++) {
            ServerPlayer victim = targets.get(i % targets.size());
            if (launchDragonFireball(level, victim, i, shots, targets.size())) fired++;
        }
        if (fired > 0) {
            HydraDiagnostics.event("DRAGON_FIREBALL_BARRAGE", "Hydra #" + hydra.getId()
                + " fired " + fired + " dragon fireballs across " + targets.size()
                + " player target(s), reason=" + reason);
        }
        return fired;
    }

    /**
     * Each shot gets a distinct ground-biased target point. If there are fewer than ten players,
     * subsequent shots form rings around the available players instead of sharing the exact same
     * vector; this produces multiple separate breath clouds and leaves real escape lanes.
     */
    private boolean launchDragonFireball(ServerLevel level, ServerPlayer victim, int shotIndex, int totalShots, int targetCount) {
        if (victim == null || !victim.isAlive() || victim.isSpectator()) return false;

        int head = (!hydra.isHeadMissing(1) && (shotIndex & 1) == 0) ? 1 : 4;
        Vec3 localOrigin = GeneratedCombatAnchors.flameJaw(head, 0);
        Vec3 origin = HydraMath.localToWorld(hydra, localOrigin);

        int safeTargetCount = Math.max(1, targetCount);
        int cycle = shotIndex / safeTargetCount;
        double angle = (Math.PI * 2.0 * shotIndex / Math.max(1, totalShots)) + cycle * 0.71;
        double layer = cycle <= 0 ? 0.0 : Math.min(1.0, (cycle - 1) / 2.0);
        double scatterRadius = cycle <= 0
            ? 0.75
            : Mth.lerp(layer, DRAGON_FIREBALL_BARRAGE_SCATTER_MIN, DRAGON_FIREBALL_BARRAGE_SCATTER_MAX);

        double leadTicks = 4.0 + Math.min(8.0, cycle * 1.5);
        Vec3 predictedGround = victim.position()
            .add(victim.getDeltaMovement().scale(leadTicks))
            .add(Math.cos(angle) * scatterRadius, 0.55, Math.sin(angle) * scatterRadius);
        Vec3 aim = predictedGround.subtract(origin);
        if (aim.lengthSqr() < 1.0e-6) aim = hydra.getLookAngle();

        HydraOrbProjectile fireball = new HydraOrbProjectile(level, hydra, aim.normalize());
        fireball.setPos(origin.x, origin.y, origin.z);
        if (!level.addFreshEntity(fireball)) return false;

        // Ten simultaneous full-volume dragon sounds become clipping/noise. Four spatial shoot
        // reports still sell the barrage while preserving the individual projectile visuals.
        if (shotIndex % 3 == 0) {
            level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 6.0f,
                0.86f + hydra.getRandom().nextFloat() * 0.16f);
        }
        level.sendParticles(ModParticles.HYDRA_FIREBALL,
            origin.x, origin.y, origin.z, 2, 0.12, 0.12, 0.12, 0.0);
        level.sendParticles(ModParticles.HYDRA_SPARK,
            origin.x, origin.y, origin.z, 8, 0.28, 0.28, 0.28, 0.035);

        // R36: do not log every individual projectile. The barrage already emits one aggregate
        // event and per-shot logging becomes noisy at 10-18 projectiles per volley.
        return true;
    }

    /**
     * Adds lower-frequency ranged variety while keeping the same custom HydraOrbProjectile gameplay.
     * Phase 1 favors a readable seven-orb fan; phases 2/3 increasingly use twin-head crossfire.
     */
    private void tickRangedPatternPressure(ServerLevel level) {
        if (!hydra.isCombatStarted()) {
            rangedPatternCooldown = RANGED_PATTERN_FIRST_DELAY_TICKS;
            return;
        }
        if (rangedPatternCooldown > 0 && --rangedPatternCooldown > 0) return;

        // Do not stomp on authored melee/flame/roar animations. A short retry is cheaper and
        // visually cleaner than forcing multiple head controllers to compete in the same tick.
        if (bodyAction != BodyAction.NONE || flamethrowerLock > 0 || leapLock > 0 || roarLock > 0) {
            rangedPatternCooldown = 24;
            return;
        }

        ServerPlayer victim = rangedPatternTarget(level);
        if (victim == null) {
            rangedPatternCooldown = 40;
            return;
        }

        float healthRatio = hydra.getHealth() / Math.max(1.0f, hydra.getMaxHealth());
        boolean crossfire = healthRatio <= 0.50f && (healthRatio <= 0.25f || hydra.getRandom().nextFloat() < 0.62f);
        int fired = crossfire
            ? launchPurpleCrossfire(level, victim, healthRatio <= 0.25f ? RANGED_CROSSFIRE_SHOTS + 2 : RANGED_CROSSFIRE_SHOTS, "automatic")
            : launchPurpleFan(level, victim, RANGED_FAN_SHOTS, "automatic");

        if (fired <= 0) {
            rangedPatternCooldown = 36;
            return;
        }

        // Keep the anti-corner barrage and the new pattern from firing almost on top of each
        // other. This is a cadence guard, not a per-tick network mechanic.
        dragonFireballCooldown = Math.max(dragonFireballCooldown, 80);
        rangedPatternCooldown = RANGED_PATTERN_INTERVAL_TICKS;
    }

    private ServerPlayer rangedPatternTarget(ServerLevel level) {
        double minSq = RANGED_PATTERN_MIN_DISTANCE * RANGED_PATTERN_MIN_DISTANCE;
        double maxSq = RANGED_PATTERN_MAX_DISTANCE * RANGED_PATTERN_MAX_DISTANCE;
        return level.players().stream()
            .filter(player -> player.isAlive() && !player.isSpectator())
            .filter(player -> {
                double d = player.distanceToSqr(hydra);
                return d >= minSq && d <= maxSq;
            })
            .max(Comparator.comparingDouble(player -> pressureScore(level, player)))
            .orElse(null);
    }

    /** Seven-orb horizontal fan that leads the player's motion and leaves dodge lanes. */
    private int launchPurpleFan(ServerLevel level, ServerPlayer victim, int requestedShots, String reason) {
        if (victim == null || !victim.isAlive() || victim.isSpectator()) return 0;
        int headIndex = !hydra.isHeadMissing(1) ? 1 : 4;
        int shots = Math.max(3, requestedShots | 1); // odd count keeps one center projectile
        shots = Math.min(shots, availableHydraFireballBudget(level));
        if (shots <= 0) return 0;
        Vec3 origin = HydraMath.localToWorld(hydra, GeneratedCombatAnchors.flameJaw(headIndex, 0));
        Vec3 predicted = victim.position().add(victim.getDeltaMovement().scale(6.0)).add(0.0, 0.85, 0.0);
        Vec3 forward = predicted.subtract(origin).multiply(1.0, 0.0, 1.0);
        if (forward.lengthSqr() < 1.0e-6) forward = hydra.getLookAngle().multiply(1.0, 0.0, 1.0);
        forward = forward.normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        // Reuse the authored flamethrower cast pose, then reserve the same head/body windows so
        // the normal AI cannot immediately overwrite it with a melee or real flame attack.
        hydra.triggerHead(headIndex, "head_" + headIndex + "_flamethrower");
        lockRangedCast(46);
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.FIREBALL_CHARGE, headIndex, 30, 1.20f, 84.0);
        HydraVfxDispatcher.screenNearby(hydra, HydraScreenFxPayload.corruption(12, 0.38f), 72.0);

        int fired = 0;
        double half = (shots - 1) * 0.5;
        for (int i = 0; i < shots; i++) {
            double lateral = (i - half) * 1.65;
            double depth = Math.abs(i - half) * 0.35;
            Vec3 aimPoint = predicted.add(right.scale(lateral)).add(forward.scale(depth));
            if (spawnPurpleDragonFireball(level, origin, aimPoint, i == 0)) fired++;
        }
        if (fired > 0) {
            HydraDiagnostics.event("PURPLE_FAN", "Hydra #" + hydra.getId() + " fired " + fired
                + " shader-lit Hydra orbs at " + victim.getGameProfile().getName() + " reason=" + reason);
        }
        return fired;
    }

    /**
     * Twin-head crossfire: alternating origins from heads 1 and 4 paint offset lines around the
     * predicted target. It reuses both flamethrower animations without starting flame timelines.
     */
    private int launchPurpleCrossfire(ServerLevel level, ServerPlayer victim, int requestedShots, String reason) {
        if (victim == null || !victim.isAlive() || victim.isSpectator()) return 0;
        int shots = Math.max(6, Math.min(14, requestedShots));
        shots = Math.min(shots, availableHydraFireballBudget(level));
        if (shots <= 0) return 0;
        boolean headOneAvailable = !hydra.isHeadMissing(1);
        int chargeHead = headOneAvailable ? 1 : 4;

        if (headOneAvailable) hydra.triggerHead(1, "head_1_flamethrower");
        hydra.triggerHead(4, "head_4_flamethrower");
        lockRangedCast(52);
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.FIREBALL_CHARGE, chargeHead, 34, 1.28f, 88.0);
        HydraVfxDispatcher.screenNearby(hydra, HydraScreenFxPayload.corruption(14, 0.44f), 76.0);

        Vec3 predicted = victim.position().add(victim.getDeltaMovement().scale(7.0)).add(0.0, 0.90, 0.0);
        Vec3 centerOrigin = HydraMath.localToWorld(hydra, GeneratedCombatAnchors.flameJaw(chargeHead, 0));
        Vec3 forward = predicted.subtract(centerOrigin).multiply(1.0, 0.0, 1.0);
        if (forward.lengthSqr() < 1.0e-6) forward = hydra.getLookAngle().multiply(1.0, 0.0, 1.0);
        forward = forward.normalize();
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        int fired = 0;
        for (int i = 0; i < shots; i++) {
            int headIndex = headOneAvailable && (i & 1) == 0 ? 1 : 4;
            Vec3 origin = HydraMath.localToWorld(hydra, GeneratedCombatAnchors.flameJaw(headIndex, 0));
            int laneIndex = i / 2;
            double lane = ((laneIndex % 5) - 2) * 2.15;
            double weave = ((i & 1) == 0 ? -0.85 : 0.85);
            Vec3 aimPoint = predicted.add(right.scale(lane + weave));
            if (spawnPurpleDragonFireball(level, origin, aimPoint, i < 2)) fired++;
        }
        if (fired > 0) {
            HydraDiagnostics.event("PURPLE_CROSSFIRE", "Hydra #" + hydra.getId() + " fired " + fired
                + " twin-head shader-lit Hydra orbs at " + victim.getGameProfile().getName() + " reason=" + reason);
        }
        return fired;
    }

    private int availableHydraFireballBudget(ServerLevel level) {
        int active = level.getEntitiesOfClass(
            HydraOrbProjectile.class,
            hydra.getBoundingBox().inflate(128.0),
            fireball -> !fireball.isRemoved() && fireball.getOwner() == hydra
        ).size();
        return Math.max(0, MAX_LIVE_HYDRA_DRAGON_FIREBALLS - active);
    }

    private void lockRangedCast(int ticks) {
        int lock = Math.max(20, ticks);
        globalCooldown = Math.max(globalCooldown, lock);
        flamethrowerLock = Math.max(flamethrowerLock, lock);
        tailSwipeLock = Math.max(tailSwipeLock, Math.min(lock, 36));
        leapLock = Math.max(leapLock, Math.min(lock, 36));
    }

    /** Gameplay remains custom HydraOrbProjectile; the client detects Hydra ownership and adds Veil VFX. */
    private boolean spawnPurpleDragonFireball(ServerLevel level, Vec3 origin, Vec3 aimPoint, boolean playLaunchSound) {
        Vec3 aim = aimPoint.subtract(origin);
        if (aim.lengthSqr() < 1.0e-6) aim = hydra.getLookAngle();
        HydraOrbProjectile fireball = new HydraOrbProjectile(level, hydra, aim.normalize());
        fireball.setPos(origin.x, origin.y, origin.z);
        if (!level.addFreshEntity(fireball)) return false;

        if (playLaunchSound) {
            level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 6.0f,
                0.80f + hydra.getRandom().nextFloat() * 0.18f);
        }
        level.sendParticles(ModParticles.HYDRA_FIREBALL,
            origin.x, origin.y, origin.z, 2, 0.10, 0.10, 0.10, 0.0);
        level.sendParticles(ModParticles.HYDRA_SPARK,
            origin.x, origin.y, origin.z, 7, 0.24, 0.24, 0.24, 0.030);
        return true;
    }

    /**
     * Spawn infected Archivist Candle Warriors around the highest-pressure player. The source
     * summon has a 50-tick movement lock; the native entity preserves that readable emergence.
     */
    private void tickCandleAmbush(ServerLevel level) {
        if (!hydra.isCombatStarted()) {
            candleAmbushCooldown = CANDLE_AMBUSH_FIRST_DELAY_TICKS;
            return;
        }
        if (candleAmbushCooldown > 0 && --candleAmbushCooldown > 0) return;

        List<ServerPlayer> candidates = pressureCandidates(level);
        if (candidates.isEmpty()) {
            candleAmbushCooldown = 40;
            return;
        }

        int active = level.getEntitiesOfClass(
            HydraCandleWarriorEntity.class,
            hydra.getBoundingBox().inflate(128.0),
            warrior -> warrior.isAlive() && warrior.isOwnedBy(hydra)
        ).size();
        int available = Math.max(0, CANDLE_AMBUSH_CAP - active);
        if (available <= 0) {
            candleAmbushCooldown = 80;
            return;
        }

        ServerPlayer victim = candidates.get(0);
        int phaseBonus = hydra.getHealth() <= hydra.getMaxHealth() * 0.50f ? 2 : 0;
        int count = Math.min(available, CANDLE_AMBUSH_BASE_COUNT + phaseBonus);
        spawnCandleAmbush(level, victim, count);
        candleAmbushCooldown = CANDLE_AMBUSH_INTERVAL_TICKS;
    }

    private int spawnCandleAmbush(ServerLevel level, ServerPlayer victim, int count) {
        if (victim == null || !victim.isAlive() || count <= 0) return 0;
        double baseAngle = hydra.getRandom().nextDouble() * Math.PI * 2.0;
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            double angle = baseAngle + (Math.PI * 2.0 * i) / count;
            double radius = CANDLE_AMBUSH_MIN_RADIUS
                + hydra.getRandom().nextDouble() * (CANDLE_AMBUSH_MAX_RADIUS - CANDLE_AMBUSH_MIN_RADIUS);
            double x = victim.getX() + Math.cos(angle) * radius;
            double z = victim.getZ() + Math.sin(angle) * radius;
            double y = findGroundY(level, x, victim.getY() + 5.0, z);

            HydraCandleWarriorEntity warrior = new HydraCandleWarriorEntity(ModEntities.HYDRA_CANDLE_WARRIOR, level);
            warrior.setPos(x, y, z);
            warrior.setYRot((float)Math.toDegrees(Math.atan2(victim.getZ() - z, victim.getX() - x)) - 90.0f);
            warrior.setOwner(hydra);
            warrior.setTarget(victim);
            if (level.addFreshEntity(warrior)) {
                spawned++;
                level.sendParticles(ParticleTypes.DRAGON_BREATH,
                    x, y + 0.8, z, 24, 0.55, 0.85, 0.55, 0.025);
            }
        }

        if (spawned > 0) {
            level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                ModSounds.SUMMON_CHANT, SoundSource.HOSTILE, 5.5f, 1.12f);
            ServerPlayNetworking.send(victim, HydraScreenFxPayload.corruption(22, 0.92f));
            HydraDiagnostics.event("CANDLE_AMBUSH", "Hydra #" + hydra.getId()
                + " spawned " + spawned + " infected Candle Warriors around "
                + victim.getGameProfile().getName());
        }
        return spawned;
    }

    private List<ServerPlayer> pressureCandidates(ServerLevel level) {
        List<ServerPlayer> candidates = new ArrayList<>();
        double maxSq = DRAGON_FIREBALL_MAX_TARGET_DISTANCE * DRAGON_FIREBALL_MAX_TARGET_DISTANCE;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            double distanceSq = player.distanceToSqr(hydra);
            if (distanceSq > maxSq) continue;
            int walls = horizontalWallCount(level, player);
            boolean hidden = !hydra.hasLineOfSight(player);
            double distance = Math.sqrt(distanceSq);
            if (distance < DRAGON_FIREBALL_MIN_PRESSURE_DISTANCE && walls < 2 && !hidden) continue;
            candidates.add(player);
        }
        candidates.sort(Comparator.comparingDouble((ServerPlayer p) -> pressureScore(level, p)).reversed());
        return candidates;
    }

    private double pressureScore(ServerLevel level, ServerPlayer player) {
        double distance = hydra.distanceTo(player);
        int walls = horizontalWallCount(level, player);
        double hiddenBonus = hydra.hasLineOfSight(player) ? 0.0 : 22.0;
        return distance + walls * 12.0 + hiddenBonus;
    }

    private static int horizontalWallCount(ServerLevel level, ServerPlayer player) {
        BlockPos base = player.blockPosition();
        int walls = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos feet = base.relative(direction);
            BlockPos head = feet.above();
            boolean blockedFeet = !level.getBlockState(feet).getCollisionShape(level, feet).isEmpty();
            boolean blockedHead = !level.getBlockState(head).getCollisionShape(level, head).isEmpty();
            if (blockedFeet || blockedHead) walls++;
        }
        return walls;
    }

    private void tickCounters() {
        cooldown.replaceAll((k,v) -> Math.max(0, v - 1));
        if (globalCooldown > 0) globalCooldown--;
        if (biteCenterLock > 0) biteCenterLock--;
        if (biteLeftLock > 0) biteLeftLock--;
        if (biteRightLock > 0) biteRightLock--;
        if (tailSwipeLock > 0) tailSwipeLock--;
        if (leapLock > 0) leapLock--;
        if (flamethrowerLock > 0) flamethrowerLock--;
        if (roarLock > 0) roarLock--;
        if (spotAnimationDelay > 0 && --spotAnimationDelay == 0) hydra.triggerBody("spot_player");
    }

    private void selectTarget(ServerLevel level) {
        LivingEntity previous = target;
        ServerPlayer aggressor = recentAggressor(level);
        if (aggressor != null) {
            target = aggressor;
        } else if (adminTrackerLocked && isValidCombatTracker(target, level)) {
            // Keep panel-selected tracker while valid. Autonomous AI is still fully active.
        } else {
            adminTrackerLocked = false;
            target = nearestCombatTarget(level);
        }
        if (previous != target) {
            HydraDiagnostics.event("TARGET", "Hydra #" + hydra.getId() + " smart tracker "
                + (previous == null ? "none" : previous.getName().getString() + "#" + previous.getId())
                + " -> " + (target == null ? "none" : target.getName().getString() + "#" + target.getId())
                + (aggressor != null ? " reason=RECENT_ATTACKER" : " reason=NEAREST_OR_LOCKED"));
        }
    }

    private boolean isValidCombatTracker(LivingEntity candidate, ServerLevel level) {
        double max = HydraScale.distance(32.0);
        return isValidAdminTarget(candidate, level)
            && candidate.distanceToSqr(hydra) <= max * max;
    }

    private ServerPlayer recentAggressor(ServerLevel level) {
        if (recentAggressorUuid == null || level.getGameTime() > recentAggressorExpiresAt) {
            recentAggressorUuid = null;
            return null;
        }
        double max = HydraScale.distance(32.0);
        double maxSq = max * max;
        for (ServerPlayer player : level.players()) {
            if (!player.getUUID().equals(recentAggressorUuid)) continue;
            if (!player.isAlive() || player.isSpectator() || player.distanceToSqr(hydra) > maxSq) return null;
            return player;
        }
        return null;
    }

    private ServerPlayer nearestCombatTarget(ServerLevel level) {
        ServerPlayer best = null;
        double bestDistance = Double.MAX_VALUE;
        double max = HydraScale.distance(32.0);
        double maxSq = max * max;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            double distance = player.distanceToSqr(hydra);
            if (distance <= maxSq && distance < bestDistance) {
                best = player;
                bestDistance = distance;
            }
        }
        return best;
    }

    private void startSpot(ServerLevel level, RoarVariant variant) {
        roarVariant = variant == null ? RoarVariant.CHAOTIC : variant;
        setCd(Action.SPOT, 200);
        globalCooldown = Math.max(globalCooldown, 80);
        roarLock = 100;
        spotAnimationDelay = SPOT_ANIMATION_DELAY_TICKS;

        // R23: restore the roar AUDIO immediately (R21 behavior) so pressing/triggering ROAR has
        // no perceived sound latency. Only the camera/inventory disruption remains synchronized
        // to the authored Blockbench 1.25s -> 2.25s window.
        playSound(level, ModSounds.SPOTTED_ROAR, 32f, .88f, 1.02f, "spot_roar_immediate");

        roarDisruptionDelay = ROAR_DISRUPTION_DELAY_TICKS;
        roarDisruptionTicks = 0;

        HydraDiagnostics.event("ROAR_DISRUPTION", "Hydra #" + hydra.getId()
            + " scheduled Blockbench roar window local=1.25s..2.25s startDelay="
            + ROAR_DISRUPTION_DELAY_TICKS + "t duration=" + ROAR_DISRUPTION_DURATION_TICKS
            + "t variant=" + roarVariant);
        HydraDiagnostics.event("ATTACK", "Hydra #" + hydra.getId() + " SPOT_PLAYER variant=" + roarVariant + " target="
            + (target == null ? "none" : target.getName().getString()));
    }

    private void tickRoarDisruption(ServerLevel level) {
        if (roarDisruptionDelay > 0) {
            roarDisruptionDelay--;
            if (roarDisruptionDelay == 0) beginRoarDisruption(level);
        }

        if (roarDisruptionTicks <= 0) return;

        int elapsed = ROAR_DISRUPTION_DURATION_TICKS - roarDisruptionTicks;
        if (roarVariant == RoarVariant.CHAOTIC
            && (elapsed % ROAR_INVENTORY_SHUFFLE_INTERVAL_TICKS) == 0) {
            int shuffled = 0;
            for (ServerPlayer player : level.players()) {
                if (!player.isAlive() || player.isSpectator()) continue;
                shuffleMainInventory(player);
                shuffled++;
            }
            HydraDiagnostics.event("ROAR_INVENTORY_PULSE", "Hydra #" + hydra.getId()
                + " roarTick=" + elapsed + "/" + ROAR_DISRUPTION_DURATION_TICKS
                + " shuffled=" + shuffled);
        }

        roarDisruptionTicks--;
        if (roarDisruptionTicks == 0) {
            HydraDiagnostics.event("ROAR_DISRUPTION", "Hydra #" + hydra.getId()
                + " completed exact 1.25s..2.25s roar disruption window");
        }
    }

    private void applyRepulsorInitial(ServerPlayer player, Vec3 away, double horizontalPower) {
        double vertical = player.getDeltaMovement().y;
        if (player.onGround()) vertical = Math.max(vertical, REPULSOR_GROUND_LIFT);
        player.setDeltaMovement(away.x * horizontalPower, vertical, away.z * horizontalPower);
        player.hurtMarked = true;
        player.resetFallDistance();
    }

    private void tickRepulsorPush(ServerLevel level) {
        if (repulsorPushes.isEmpty()) return;
        Iterator<Map.Entry<UUID, RepulsorPushState>> iterator = repulsorPushes.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, RepulsorPushState> entry = iterator.next();
            RepulsorPushState state = entry.getValue();
            ServerPlayer player = null;
            for (ServerPlayer candidate : level.players()) {
                if (candidate.getUUID().equals(entry.getKey())) { player = candidate; break; }
            }
            if (player == null || !player.isAlive() || player.isSpectator()) {
                iterator.remove();
                continue;
            }
            double phase = state.ticksRemaining / (double) REPULSOR_SUSTAIN_TICKS;
            double sustainedPower = state.power * (0.52 + 0.20 * phase);
            double vertical = player.getDeltaMovement().y;
            if (player.onGround()) vertical = Math.max(vertical, REPULSOR_GROUND_LIFT);
            player.setDeltaMovement(state.direction.x * sustainedPower, vertical, state.direction.z * sustainedPower);
            player.hurtMarked = true;
            player.resetFallDistance();
            if (--state.ticksRemaining <= 0) iterator.remove();
        }
    }

    private void beginRoarDisruption(ServerLevel level) {
        roarDisruptionTicks = ROAR_DISRUPTION_DURATION_TICKS;

        // Audio already started immediately in startSpot(). The same authored roar animation is
        // reused for every variant; only this server-side consequence changes.
        int affected = 0;
        int attackVariant = switch (roarVariant) {
            case CHAOTIC -> 0;
            case ABYSSAL -> 1;
            case INVERTED -> 2;
            case REPULSOR -> 3;
        };
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.ROAR, attackVariant, 24, 1.30f,
            roarVariant == RoarVariant.REPULSOR ? 240.0 : 144.0);

        if (roarVariant == RoarVariant.REPULSOR) {
            Vec3 pulse = hydra.position().add(0.0, HydraScale.distance(1.1), 0.0);
            sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE,
                pulse.x, pulse.y, pulse.z, 16.0, 0.0, 0.0);
            sendEncodedParticle(level, ParticleTypes.GUST_EMITTER_LARGE,
                pulse.x, pulse.y, pulse.z, 0.0, 0.0, 0.0);
        }

        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            if ((roarVariant == RoarVariant.ABYSSAL || roarVariant == RoarVariant.INVERTED)
                && player.distanceToSqr(hydra) > HydraScale.distance(96.0) * HydraScale.distance(96.0)) continue;

            // Keep the authored roar recoil/camera shake for all variants. Veil chooses the potion
            // visual locally as soon as the synchronized MobEffect reaches the client.
            ServerPlayNetworking.send(player, HydraRoarPayload.INSTANCE);

            if (roarVariant == RoarVariant.ABYSSAL) {
                player.removeEffect(ModEffects.INVERTED_REALITY);
                HydraAbyssalSlamManager.arm(player, hydra);
                player.addEffect(new MobEffectInstance(
                    ModEffects.ABYSSAL_DISORIENTATION, ABYSSAL_ROAR_EFFECT_TICKS, 0, false, false, true
                ), hydra);
            } else if (roarVariant == RoarVariant.INVERTED) {
                player.removeEffect(ModEffects.ABYSSAL_DISORIENTATION);
                player.addEffect(new MobEffectInstance(
                    ModEffects.INVERTED_REALITY, INVERTED_ROAR_EFFECT_TICKS, 0, false, false, true
                ), hydra);
            } else if (roarVariant == RoarVariant.REPULSOR) {
                // R72: same horizontal Repulsor strength whether the player is standing, running
                // or airborne. A tiny lift only defeats ground friction; it is not a catapult.
                player.removeEffect(ModEffects.ABYSSAL_DISORIENTATION);
                player.removeEffect(ModEffects.INVERTED_REALITY);
                Vec3 away = player.position().subtract(hydra.position()).multiply(1.0, 0.0, 1.0);
                if (away.lengthSqr() < 1.0e-6) {
                    away = hydra.getLookAngle().multiply(-1.0, 0.0, -1.0);
                }
                away = away.normalize();
                double distance = Math.sqrt(player.distanceToSqr(hydra));
                double peakImpulse = hydra.getRoarImpulse();
                double minimumImpulse = peakImpulse * 0.65;
                double horizontalPower = Mth.clamp(peakImpulse - distance * 0.0125, minimumImpulse, peakImpulse);
                applyRepulsorInitial(player, away, horizontalPower);
                repulsorPushes.put(player.getUUID(), new RepulsorPushState(away, horizontalPower, REPULSOR_SUSTAIN_TICKS));
                ServerPlayNetworking.send(player, HydraScreenFxPayload.impact(10, 0.72f));
            }
            affected++;
        }

        HydraDiagnostics.event("ROAR_DISRUPTION", "Hydra #" + hydra.getId()
            + " started roar variant=" + roarVariant + " for " + affected + " player(s)");
    }

    /**
     * Periodically reuses the spotted-roar animation after the opening roar. It never interrupts
     * an authored attack timeline; if the boss is busy it retries later instead of stacking VFX.
     */
    private void tickSpecialRoarPressure(ServerLevel level) {
        if (!hydra.isCombatStarted()) {
            specialRoarCooldown = SPECIAL_ROAR_FIRST_DELAY_TICKS;
            return;
        }
        if (specialRoarCooldown > 0 && --specialRoarCooldown > 0) return;

        if (roarLock > 0 || globalCooldown > 0 || bodyAction != BodyAction.NONE
            || flamethrowerLock > 0 || leapLock > 0 || !headTimelines.isEmpty()) {
            specialRoarCooldown = 40;
            return;
        }

        boolean hasEligiblePlayer = level.players().stream()
            .anyMatch(player -> player.isAlive() && !player.isSpectator()
                && player.distanceToSqr(hydra) <= 96.0 * 96.0);
        if (!hasEligiblePlayer) {
            specialRoarCooldown = 80;
            return;
        }

        float healthRatio = hydra.getHealth() / Math.max(1.0f, hydra.getMaxHealth());
        RoarVariant chosen;
        if (healthRatio <= 0.35f) {
            chosen = hydra.getRandom().nextFloat() < 0.58f ? RoarVariant.INVERTED : RoarVariant.ABYSSAL;
        } else {
            chosen = hydra.getRandom().nextFloat() < 0.62f ? RoarVariant.ABYSSAL : RoarVariant.INVERTED;
        }

        startSpot(level, chosen);
        specialRoarCooldown = SPECIAL_ROAR_INTERVAL_TICKS + hydra.getRandom().nextInt(81) - 40;
    }

    /**
     * Shuffle only the 36 normal inventory slots (hotbar + storage). Armor and offhand are left
     * untouched so the roar is disruptive without silently unequipping defensive gear.
     */
    private void shuffleMainInventory(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        List<ItemStack> shuffled = new ArrayList<>(inventory.items);

        // Fisher-Yates using the Hydra's server-side RNG: no duplication/deletion and no dependency
        // on java.util.Random (Minecraft uses RandomSource). Empty slots are intentionally shuffled
        // too, making the player's layout genuinely unpredictable.
        for (int i = shuffled.size() - 1; i > 0; i--) {
            int j = hydra.getRandom().nextInt(i + 1);
            ItemStack tmp = shuffled.get(i);
            shuffled.set(i, shuffled.get(j));
            shuffled.set(j, tmp);
        }

        for (int i = 0; i < inventory.items.size(); i++) {
            inventory.items.set(i, shuffled.get(i));
        }

        inventory.setChanged();
        player.containerMenu.broadcastChanges();
        if (player.inventoryMenu != player.containerMenu) player.inventoryMenu.broadcastChanges();

        HydraDiagnostics.event("ROAR_INVENTORY", "Hydra #" + hydra.getId() + " shuffled 36 slots for "
            + player.getGameProfile().getName());
    }

    private void checkBites(ServerLevel level) {
        if (globalCooldown > 0 || target == null || !target.isAlive()) return;

        Head bestHead = null;
        Vec3 bestMouth = null;
        double bestDistanceSq = Double.MAX_VALUE;
        Vec3 targetCenter = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);

        // Use the authored jaw position for each head. This makes the effective melee reach
        // independent of the owner's small physics AABB and matches what the player sees.
        for (Head head : Head.values()) {
            if (!canStartBite(head)) continue;
            Vec3 mouth = biteRestMouth(head);
            double dy = Math.abs(targetCenter.y - mouth.y);
            if (dy > BITE_TRIGGER_VERTICAL) continue;

            double dx = targetCenter.x - mouth.x;
            double dz = targetCenter.z - mouth.z;
            double horizontalSq = dx * dx + dz * dz;
            if (horizontalSq > BITE_TRIGGER_RADIUS * BITE_TRIGGER_RADIUS) continue;
            if (!biteHasClearPath(level, mouth, targetCenter)) continue;

            double distanceSq = horizontalSq + (dy * 0.45) * (dy * 0.45);
            if (distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq;
                bestHead = head;
                bestMouth = mouth;
            }
        }

        if (bestHead != null) startBite(bestHead, bestMouth);
    }

    private Vec3 biteRestMouth(Head head) {
        // GeneratedCombatAnchors.bite(...,20) is the first authored active-jaw sample and is a
        // much more accurate melee origin than hard-coded center/left/right boxes.
        return HydraMath.localToWorld(hydra, GeneratedCombatAnchors.bite(head.index, 20));
    }

    private boolean canStartBite(Head head) {
        if (hydra.isHeadMissing(head.index) || headTimelines.containsKey(head)) return false;
        Action action = biteAction(head);
        if (!ready(action)) return false;
        if ((head == Head.ONE || head == Head.FOUR) && flamethrowerLock > 0) return false;
        return switch (head) {
            case THREE -> biteLeftLock == 0;
            case FIVE -> biteRightLock == 0;
            default -> biteCenterLock == 0;
        };
    }

    private Action biteAction(Head head) {
        return switch (head) {
            case ONE -> Action.BITE_1;
            case TWO -> Action.BITE_2;
            case THREE -> Action.BITE_3;
            case FOUR -> Action.BITE_4;
            case FIVE -> Action.BITE_5;
        };
    }

    private boolean biteHasClearPath(ServerLevel level, Vec3 mouth, Vec3 targetCenter) {
        HitResult hit = level.clip(new ClipContext(
            mouth, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, hydra));
        if (hit.getType() == HitResult.Type.MISS) return true;
        // A collider essentially at/behind the target point should not cancel the bite.
        return hit.getLocation().distanceToSqr(mouth) + 0.20 >= targetCenter.distanceToSqr(mouth);
    }

    private void startBite(Head head, Vec3 zone) {
        Action a = biteAction(head);
        setCd(a, head == Head.THREE || head == Head.FIVE ? 60 : 100);
        if (head == Head.THREE) biteLeftLock = 40;
        else if (head == Head.FIVE) biteRightLock = 40;
        else biteCenterLock = 40;
        headTimelines.put(head, new HeadTimeline(HeadMove.BITE, 0, zone));
        hydra.triggerHead(head.index, "head_" + head.index + "_bite");
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.BITE, head.index, 30, 1.0f, 48.0);
        HydraDiagnostics.event("ATTACK", "Hydra #" + hydra.getId() + " BITE head=" + head.index
            + " target=" + (target == null ? "none" : target.getName().getString())
            + " triggerRadius=" + BITE_TRIGGER_RADIUS);
        HydraDiagnostics.event("HEAD" + head.index, "BITE start cooldown=" + cooldown.getOrDefault(a, 0)
            + " lock=" + (head == Head.THREE ? biteLeftLock : head == Head.FIVE ? biteRightLock : biteCenterLock));
    }

    private void tickHeadTimelines(ServerLevel level) {
        var it = headTimelines.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Head head = e.getKey(); HeadTimeline t = e.getValue();
            t.tick++;
            if (t.move == HeadMove.BITE) {
                if (t.tick == 10) playHeadSound(level, head, ModSounds.GRUNT, 4f, .9f, 1.1f, "grunt@10");
                if (t.tick == 15) playHeadSound(level, head, ModSounds.BITE, 2f, .9f, 1.1f, "bite@15");
                if (t.tick >= 20 && t.tick <= 26) {
                    Vec3 animatedJaw = HydraMath.localToWorld(hydra, GeneratedCombatAnchors.bite(head.index, t.tick));
                    damageBiteBox(level, head, t, animatedJaw);
                }
                int visualLength = head == Head.ONE ? 40 : 50;
                if (t.tick >= visualLength) it.remove();
            } else {
                int fireStart = head == Head.ONE ? 30 : 20;
                int fireLength = head == Head.ONE ? 45 : 40;
                if (t.tick == fireStart) {
                    playHeadSound(level, head, ModSounds.FLAMETHROWER_40, 4f, 1.0f, 1.1f, "flamethrower_40tick@" + fireStart);
                    HydraVfxDispatcher.screenNearby(hydra, HydraScreenFxPayload.heat(26, 0.48f), 36.0);
                }
                if (t.tick >= fireStart && t.tick < fireStart + fireLength && target != null) spawnFlame(level, head);
                int visualLength = head == Head.ONE ? 100 : 80;
                if (t.tick >= visualLength) it.remove();
            }
        }
    }

    private void checkMajorAttacks(ServerLevel level) {
        double distance = hydra.distanceTo(target);

        // Original YAML order: stomp R, stomp L, tail R, tail L, leap R, leap L, flame H1, flame H4.
        if (bodyAction == BodyAction.NONE && globalCooldown == 0 && distance < HydraScale.distance(32.0) && HydraMath.fov(hydra,target,130,-45) && ready(Action.STOMP_RIGHT)) {
            startStomp(false); return;
        }
        if (bodyAction == BodyAction.NONE && globalCooldown == 0 && distance < HydraScale.distance(32.0) && HydraMath.fov(hydra,target,130,45) && ready(Action.STOMP_LEFT)) {
            startStomp(true); return;
        }
        if (bodyAction == BodyAction.NONE && leapLock == 0 && tailSwipeLock == 0 && distance < HydraScale.distance(16.0) && HydraMath.fov(hydra,target,90,-160) && ready(Action.TAIL_RIGHT)) {
            startTail(false); return;
        }
        if (bodyAction == BodyAction.NONE && leapLock == 0 && tailSwipeLock == 0 && distance < HydraScale.distance(16.0) && HydraMath.fov(hydra,target,90,145) && ready(Action.TAIL_LEFT)) {
            startTail(true); return;
        }
        if (bodyAction == BodyAction.NONE && globalCooldown == 0 && tailSwipeLock == 0 && distance < HydraScale.distance(32.0) && HydraMath.fov(hydra,target,90,-170) && ready(Action.LEAP_RIGHT)) {
            startLeap(false); return;
        }
        if (bodyAction == BodyAction.NONE && globalCooldown == 0 && tailSwipeLock == 0 && distance < HydraScale.distance(32.0) && HydraMath.fov(hydra,target,90,170) && ready(Action.LEAP_LEFT)) {
            startLeap(true); return;
        }
        if (distance < HydraScale.distance(32.0) && flamethrowerLock == 0 && leapLock == 0 && roarLock == 0 && !hydra.isHeadMissing(1) && ready(Action.FLAME_1) && HydraMath.fov(hydra,target,145,0)) {
            startFlame(Head.ONE); return;
        }
        if (distance < HydraScale.distance(32.0) && flamethrowerLock == 0 && leapLock == 0 && roarLock == 0 && ready(Action.FLAME_4) && HydraMath.fov(hydra,target,145,0)) {
            startFlame(Head.FOUR);
        }
    }

    private void startStomp(boolean left) {
        bodyAction = left ? BodyAction.STOMP_LEFT : BodyAction.STOMP_RIGHT;
        bodyTick = 0; globalCooldown = 60;
        setCd(left ? Action.STOMP_LEFT : Action.STOMP_RIGHT, 200);
        setCd(left ? Action.STOMP_RIGHT : Action.STOMP_LEFT, 300);
        hydra.triggerBody(left ? "stomp_left" : "stomp_right");
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.STOMP, left ? 1 : 0, 46, 1.04f, 64.0);
        HydraDiagnostics.event("ATTACK", "Hydra #" + hydra.getId() + " " + (left ? "STOMP_LEFT" : "STOMP_RIGHT"));
    }

    private void startTail(boolean left) {
        bodyAction = left ? BodyAction.TAIL_LEFT : BodyAction.TAIL_RIGHT;
        bodyTick = 0; tailSwipeLock = 60; tailVictims.clear();
        setCd(left ? Action.TAIL_LEFT : Action.TAIL_RIGHT, 200);
        hydra.triggerBody(left ? "tail_swipe_left" : "tail_swipe_right");
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.TAIL, left ? 1 : 0, 38, 0.86f, 52.0);
        HydraDiagnostics.event("ATTACK", "Hydra #" + hydra.getId() + " " + (left ? "TAIL_LEFT" : "TAIL_RIGHT"));
    }

    private void startLeap(boolean left) {
        bodyAction = left ? BodyAction.LEAP_LEFT : BodyAction.LEAP_RIGHT;
        bodyTick = 0; globalCooldown = 60; leapLock = left ? 60 : 80;
        leapBaseY = Double.NaN;
        setCd(left ? Action.LEAP_LEFT : Action.LEAP_RIGHT, 100);
        hydra.triggerBody(left ? "leap_turn_left" : "leap_turn_right");
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.LEAP, left ? 1 : 0, 44, 0.92f, 64.0);
        HydraDiagnostics.event("ATTACK", "Hydra #" + hydra.getId() + " " + (left ? "LEAP_LEFT" : "LEAP_RIGHT"));
    }

    private void startFlame(Head head) {
        flamethrowerLock = 40;
        if (head == Head.ONE) { setCd(Action.FLAME_1, 400); setCd(Action.FLAME_4, 300); }
        else { setCd(Action.FLAME_4, 400); setCd(Action.FLAME_1, 300); }
        headTimelines.put(head, new HeadTimeline(HeadMove.FLAME, 0, Vec3.ZERO));
        hydra.triggerHead(head.index, "head_" + head.index + "_flamethrower");
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.FLAMETHROWER, head.index,
            head == Head.ONE ? 92 : 74, 1.18f, 64.0);
        HydraDiagnostics.event("ATTACK", "Hydra #" + hydra.getId() + " FLAMETHROWER head=" + head.index);
        HydraDiagnostics.event("HEAD" + head.index, "FLAMETHROWER start ownCd="
            + cooldown.getOrDefault(head == Head.ONE ? Action.FLAME_1 : Action.FLAME_4, 0)
            + " sharedFlameLock=" + flamethrowerLock);
    }

    private void tickBody(ServerLevel level) {
        if (bodyAction == BodyAction.NONE) return;
        bodyTick++;
        switch (bodyAction) {
            case STOMP_LEFT, STOMP_RIGHT -> {
                boolean left = bodyAction == BodyAction.STOMP_LEFT;
                if (bodyTick <= 20) hydra.setYRot(hydra.getYRot() + (left ? -1f : 1f));
                if (bodyTick == 35) {
                    hydra.pulseShake(24, 0.8f, 4);
                    Vec3 foot = HydraMath.localToWorld(hydra, GeneratedCombatAnchors.stompFoot(left));
                    // Source totem oS summons a ground-crack FX immediately at the foot.
                    spawnGroundCrack(level, foot);
                    // One short Veil post pulse at the actual foot impact. This is a state-change
                    // event, not a ground-wave tick packet.
                    HydraVfxDispatcher.screenNearby(hydra, HydraScreenFxPayload.impact(7, 0.42f), 30.0);
                    Vec3 dir = target == null ? hydra.getLookAngle() : target.position().subtract(foot).multiply(1,0,1).normalize();
                    groundWave = new GroundWave(foot, dir, 0, 0);
                }
                if (bodyTick >= 60) bodyAction = BodyAction.NONE;
            }
            case TAIL_LEFT, TAIL_RIGHT -> {
                boolean left = bodyAction == BodyAction.TAIL_LEFT;
                if (bodyTick == 20) playSound(level, ModSounds.GRUNT, 4f, .9f, 1.1f, "tail_grunt@20");
                if (bodyTick >= 20 && bodyTick < 30) tailSweep(level, left, bodyTick - 20);
                if (bodyTick >= 60) bodyAction = BodyAction.NONE;
            }
            case LEAP_LEFT, LEAP_RIGHT -> {
                boolean left = bodyAction == BodyAction.LEAP_LEFT;
                if (bodyTick == 15) playSound(level, ModSounds.GRUNT, 4f, .9f, 1.1f, "leap_grunt@15");
                if (bodyTick == LEAP_TAKEOFF_TICK) {
                    leapBaseY = hydra.getY();
                    playSound(level, ModSounds.LEAP, 5f, .9f, 1.1f, "leap@20");
                    HydraDiagnostics.event("LEAP_PHYSICS", "Hydra #" + hydra.getId()
                        + " takeoff baseY=" + String.format("%.2f", leapBaseY)
                        + " apex=" + LEAP_APEX_HEIGHT + " blocks");
                }

                // Exact parabola: h(t)=4*H*t*(1-t). At t=0.5 the Hydra is exactly 20 blocks
                // above takeoff; at t=1 it is back at the original Y. X/Z remain fixed so this
                // is a vertical evasive turn rather than a teleport toward/away from the player.
                if (bodyTick >= LEAP_TAKEOFF_TICK && bodyTick <= LEAP_LAND_TICK) {
                    if (Double.isNaN(leapBaseY)) leapBaseY = hydra.getY();
                    double t = (bodyTick - LEAP_TAKEOFF_TICK)
                        / (double)(LEAP_LAND_TICK - LEAP_TAKEOFF_TICK);
                    double height = 4.0 * LEAP_APEX_HEIGHT * t * (1.0 - t);
                    hydra.setPos(hydra.getX(), leapBaseY + height, hydra.getZ());
                    hydra.setDeltaMovement(Vec3.ZERO);
                }

                if (bodyTick == 25) hydra.pulseShake(32,.45f,4);
                if (bodyTick >= 25 && bodyTick < 45) hydra.setYRot(hydra.getYRot() + (left ? -8f : 8f));
                if (bodyTick == LEAP_LAND_TICK) {
                    hydra.setPos(hydra.getX(), leapBaseY, hydra.getZ());
                    hydra.setDeltaMovement(Vec3.ZERO);
                    playSound(level, ModSounds.LAND, 5f, .9f, 1.1f, "leap_land@40");
                    startLandingShockwave(level, hydra.position(), "leap_land@40");
                    HydraDiagnostics.event("LEAP_PHYSICS", "Hydra #" + hydra.getId() + " landed with fall damage suppressed");
                }
                if (bodyTick == 45) hydra.pulseShake(32,.85f,4);
                if (bodyTick >= 80) {
                    bodyAction = BodyAction.NONE;
                    leapBaseY = Double.NaN;
                }
            }
            default -> {}
        }
    }

    /**
     * R24: create a 360-degree expanding landing wave centered on the Hydra's feet. Only one
     * landing wave can be active per Hydra at once; a manual WAVE command restarts it cleanly.
     */
    private void startLandingShockwave(ServerLevel level, Vec3 origin, String reason) {
        double groundY = findGroundY(level, origin.x, origin.y + 3.0, origin.z);
        Vec3 center = new Vec3(origin.x, groundY, origin.z);
        LandingShockwave wave = new LandingShockwave(center);
        captureLandingWaveTargets(level, wave);
        landingShockwave = wave;

        // The center impact uses the same proportions decompiled from Explosive Enhancement
        // 1.3.2: blastwave = power*1.75, fireball = power*1.25, smoke launch = power*0.4.
        // Here power is intentionally larger than a TNT-like 4.0 because this is a boss landing.
        spawnPurpleEnhancedExplosion(level, center.x, center.y, center.z, LANDING_WAVE_INITIAL_POWER, true);
        playLandingExplosionSound(level, center);
        sendLandingImpactPulse(level, center);
        HydraVfxDispatcher.attackNearby(hydra, HydraAttackVfxPayload.LANDING, 0, 34, 1.30f, 240.0);
        hydra.pulseShake(192, 1.55f, 12);

        HydraDiagnostics.event("LANDING_WAVE", "Hydra #" + hydra.getId()
            + " started R49 UNAVOIDABLE purple 360deg shockwave reason=" + reason
            + " center=" + String.format("%.2f,%.2f,%.2f", center.x, center.y, center.z)
            + " maxRadius=" + LANDING_WAVE_MAX_RADIUS
            + " speed=" + LANDING_WAVE_SPEED
            + " captured=" + wave.targets.size()
            + " damage=" + hydra.scaleDamage(LANDING_WAVE_DAMAGE));
    }

    /**
     * Capture the encounter victims exactly once, at cast start. Their radial distance and launch
     * direction are immutable for this wave, so later movement/height/cover cannot invalidate the
     * hit. Spectators and already-dead players are never encounter victims.
     */
    private void captureLandingWaveTargets(ServerLevel level, LandingShockwave wave) {
        double maxSq = LANDING_WAVE_MAX_RADIUS * LANDING_WAVE_MAX_RADIUS;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;

            double dx = player.getX() - wave.center.x;
            double dz = player.getZ() - wave.center.z;
            double horizontalSq = dx * dx + dz * dz;
            if (horizontalSq > maxSq) continue;

            double triggerRadius = Math.sqrt(horizontalSq);
            double dirX;
            double dirZ;
            if (triggerRadius > 1.0e-5) {
                dirX = dx / triggerRadius;
                dirZ = dz / triggerRadius;
            } else {
                Vec3 fallback = hydra.getLookAngle().multiply(-1.0, 0.0, -1.0);
                if (fallback.lengthSqr() < 1.0e-6) fallback = new Vec3(1.0, 0.0, 0.0);
                fallback = fallback.normalize();
                dirX = fallback.x;
                dirZ = fallback.z;
            }

            wave.targets.put(player.getUUID(), new LandingWaveTarget(triggerRadius, dirX, dirZ));
        }

        HydraDiagnostics.event("LANDING_WAVE_CAPTURE", "Hydra #" + hydra.getId()
            + " snapshotted " + wave.targets.size() + " unavoidable target(s)");
    }

    private void tickLandingShockwave(ServerLevel level) {
        LandingShockwave wave = landingShockwave;
        if (wave == null) return;

        wave.age++;
        wave.radius = wave.age * LANDING_WAVE_SPEED;

        if (wave.radius > LANDING_WAVE_MAX_RADIUS + LANDING_WAVE_THICKNESS) {
            HydraDiagnostics.event("LANDING_WAVE", "Hydra #" + hydra.getId()
                + " shockwave completed hits=" + wave.hitPlayers.size()
                + "/" + wave.targets.size());
            landingShockwave = null;
            return;
        }

        while (wave.nextMacroBurstRadius <= LANDING_WAVE_MAX_RADIUS
            && wave.radius >= wave.nextMacroBurstRadius) {
            spawnLandingWaveMacroBurst(level, wave, wave.nextMacroBurstRadius);
            wave.nextMacroBurstRadius += LANDING_WAVE_MACRO_BURST_STEP;
            wave.macroBurstIndex++;
        }

        if ((wave.age % LANDING_WAVE_VISUAL_INTERVAL) == 0) {
            spawnLandingWaveParticles(level, wave);
        }
        damageLandingWave(level, wave);
    }

    /**
     * The moving front is intentionally made of fewer, much larger animated sprites instead of
     * the hundreds of tiny vanilla particles used by R25. Every sample gets a fireball volume;
     * alternating samples also get a horizontal blastwave and occasional smoke. The overlapping
     * animated sprites produce the rolling wall/explosion look from the supplied references.
     */
    private void spawnLandingWaveParticles(ServerLevel level, LandingShockwave wave) {
        double radius = Math.min(wave.radius, LANDING_WAVE_MAX_RADIUS);
        if (radius <= 0.05) return;

        int points = Mth.clamp((int)Math.ceil(radius * 0.68), 14, 30);
        double phase = wave.age * 0.075;

        for (int i = 0; i < points; i++) {
            double angle = phase + (Math.PI * 2.0 * i) / points;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double x = wave.center.x + cos * radius;
            double z = wave.center.z + sin * radius;
            double y = findGroundY(level, x, wave.center.y + 6.0, z);

            double variation = 0.88 + hydra.getRandom().nextDouble() * 0.24;
            double power = LANDING_WAVE_NODE_POWER * variation;
            sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL,
                x, y + 0.58, z, power * 1.25, 0.0, 0.0);

            if ((i & 1) == 0) {
                sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE,
                    x, y + 0.02, z, power * 1.75, 0.0, 0.0);
            }

            // A sparse inward smoke trail makes the front read as a continuous expanding mass
            // without carpeting the whole arena with long-lived particle entities.
            if ((i % 4) == 0) {
                double smokePower = power * 0.90;
                double inward = Math.max(0.0, radius - 0.65);
                double sx = wave.center.x + cos * inward;
                double sz = wave.center.z + sin * inward;
                double sy = findGroundY(level, sx, wave.center.y + 6.0, sz);
                sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
                    sx, sy + 0.10, sz, smokePower, smokePower * 0.28, 0.0);
            }
        }
    }

    /** Large six-point purple explosion clusters ride the front at radius milestones. */
    private void spawnLandingWaveMacroBurst(ServerLevel level, LandingShockwave wave, double radius) {
        double phase = wave.macroBurstIndex * 0.47 + wave.age * 0.018;

        // One positional boom per macro ring keeps the expanding wall audible without playing
        // eight overlapping explosion sounds at the same milestone.
        double boomX = wave.center.x + Math.cos(phase) * radius;
        double boomZ = wave.center.z + Math.sin(phase) * radius;
        double boomY = findGroundY(level, boomX, wave.center.y + 6.0, boomZ);
        float boomPitch = 0.72f + hydra.getRandom().nextFloat() * 0.16f;
        level.playSound(null, boomX, boomY, boomZ,
            SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.5f, boomPitch);

        for (int i = 0; i < LANDING_WAVE_MACRO_BURST_POINTS; i++) {
            double angle = phase + (Math.PI * 2.0 * i) / LANDING_WAVE_MACRO_BURST_POINTS;
            double x = wave.center.x + Math.cos(angle) * radius;
            double z = wave.center.z + Math.sin(angle) * radius;
            double y = findGroundY(level, x, wave.center.y + 6.0, z);
            double power = LANDING_WAVE_MACRO_POWER * (0.92 + hydra.getRandom().nextDouble() * 0.16);
            spawnPurpleEnhancedExplosion(level, x, y, z, power, false);
        }
    }

    /**
     * BossMystrix adaptation of Explosive Enhancement's 1.3.2 normal explosion stack.
     * No block explosion is created; these are visuals only. The actual shockwave damage is
     * evaluated separately by damageLandingWave().
     */
    private void spawnPurpleEnhancedExplosion(ServerLevel level, double x, double y, double z,
                                               double power, boolean fullMushroomCloud) {
        double blastwavePower = power * 1.75;
        double fireballPower = power * 1.25;
        double smokeVelocity = power * 0.40;

        sendEncodedParticle(level, ModParticles.HYDRA_BLASTWAVE,
            x, y, z, blastwavePower, 0.0, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL,
            x, y + 0.50, z, fireballPower, 0.0, 0.0);

        // Central rising smoke.
        sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
            x, y + 0.05, z, power, power * 0.25, 0.0);
        sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
            x, y + 0.08, z, power, smokeVelocity, 0.0);

        if (fullMushroomCloud) {
            // Four lateral plumes use the same +/-0.15 argument convention as the source mod.
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
                x, y + 0.08, z,  0.15, smokeVelocity, power);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
                x, y + 0.08, z, -0.15, smokeVelocity, power);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
                x, y + 0.08, z, power, smokeVelocity,  0.15);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
                x, y + 0.08, z, power, smokeVelocity, -0.15);
        } else {
            // Macro nodes only need two lateral plumes; full six-plume clouds at every node would
            // obscure players and cost significantly more client particle time.
            double direction = hydra.getRandom().nextBoolean() ? 0.15 : -0.15;
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
                x, y + 0.08, z, direction, smokeVelocity, power);
            sendEncodedParticle(level, ModParticles.HYDRA_SMOKE,
                x, y + 0.08, z, power, smokeVelocity, -direction);
        }
    }

    /**
     * R32: a short distance-scaled post-process punch accompanies the physical center impact.
     * This is separate from the later hit-ring pulse: the first cue sells the Hydra landing,
     * while the second only fires if/when the moving 64-block wave actually reaches a player.
     */
    private void sendLandingImpactPulse(ServerLevel level, Vec3 center) {
        double maxSq = LANDING_WAVE_MAX_RADIUS * LANDING_WAVE_MAX_RADIUS;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            double dx = player.getX() - center.x;
            double dz = player.getZ() - center.z;
            double distanceSq = dx * dx + dz * dz;
            if (distanceSq > maxSq) continue;
            double distance = Math.sqrt(distanceSq);
            float falloff = (float)Mth.clamp(1.0 - distance / LANDING_WAVE_MAX_RADIUS, 0.0, 1.0);
            float intensity = Mth.lerp(falloff, 0.32f, 1.02f);
            ServerPlayNetworking.send(player, HydraScreenFxPayload.impact(8, intensity));
        }
    }

    /**
     * R27: layered vanilla explosion audio at the exact shockwave origin. The low-pitch layer
     * gives the landing a heavy sub-boom while the brighter layer keeps the impact readable.
     * High volume intentionally extends attenuation range so distant players still hear the boss.
     */
    private void playLandingExplosionSound(ServerLevel level, Vec3 center) {
        level.playSound(null, center.x, center.y, center.z,
            SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 9.0f, 0.62f);
        level.playSound(null, center.x, center.y, center.z,
            SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 6.5f, 0.88f);
    }

    /**
     * ServerLevel#sendParticles uses count==0 as the exact-velocity form, so the three velocity
     * components arrive unchanged at our particle provider. R27 intentionally uses xSpeed as an
     * encoded scale parameter, matching Explosive Enhancement 1.3.2.
     */
    private void sendEncodedParticle(ServerLevel level, net.minecraft.core.particles.SimpleParticleType type,
                                     double x, double y, double z,
                                     double encodedX, double encodedY, double encodedZ) {
        // Vanilla's normal server particle path is distance-limited and made the 64-block Hydra
        // wave disappear for spectators/directors standing farther away. Send the exact-velocity
        // particle with longDistance=true to clients within encounter-view range instead.
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() && !player.isSpectator()) continue;
            double dx = player.getX() - x;
            double dy = player.getY() - y;
            double dz = player.getZ() - z;
            if (dx * dx + dy * dy + dz * dz > LANDING_WAVE_VISUAL_TRACKING_RADIUS_SQ) continue;
            level.sendParticles(player, type, true, x, y, z, 0,
                encodedX, encodedY, encodedZ, 1.0);
        }
    }

    private void damageLandingWave(ServerLevel level, LandingShockwave wave) {
        // R49: gameplay no longer samples the player's CURRENT position. A target becomes due when
        // the visual front reaches the radial distance captured at cast start. Once due, movement,
        // jump height, walls, shields or running beyond 64 blocks cannot cancel the mechanic.
        double reachedRadius = wave.radius + LANDING_WAVE_THICKNESS;

        for (Map.Entry<UUID, LandingWaveTarget> entry : wave.targets.entrySet()) {
            UUID playerId = entry.getKey();
            LandingWaveTarget target = entry.getValue();
            if (wave.hitPlayers.contains(playerId) || target.triggerRadius > reachedRadius) continue;

            // Resolve by UUID from the whole server rather than level.players(). This intentionally
            // prevents a captured player from dodging the cast by teleporting/running elsewhere.
            // Offline/dead/spectator players are considered resolved without receiving a new hit.
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
            if (player == null || !player.isAlive() || player.isSpectator()) {
                wave.hitPlayers.add(playerId);
                HydraDiagnostics.event("LANDING_WAVE_SKIP", "Hydra #" + hydra.getId()
                    + " captured target=" + playerId + " unavailable at impact");
                continue;
            }

            wave.hitPlayers.add(playerId);
            ServerPlayNetworking.send(player, HydraScreenFxPayload.impact(12, 1.08f));

            // R49 dedicated damage type: shield + hurt-cooldown bypass are data-driven, while armor,
            // Resistance and protection enchantments still mitigate normally. This makes the
            // mechanic unavoidable without silently turning it into true damage.
            boolean hurt = player.hurt(ModDamageTypes.expansiveExplosion(level, hydra),
                hydra.scaleDamage(LANDING_WAVE_DAMAGE));

            // Mechanical impact is guaranteed even if another protection mechanic mitigates the
            // health damage. The launch direction is the one captured at cast start, not a position
            // the player can manipulate after seeing the shockwave.
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(
                motion.x * 0.25 + target.dirX * (LANDING_WAVE_KNOCKBACK + 0.40),
                Math.max(2.10, motion.y + 1.75),
                motion.z * 0.25 + target.dirZ * (LANDING_WAVE_KNOCKBACK + 0.40)
            );
            player.hurtMarked = true;
            player.resetFallDistance();

            // The hit itself is unavoidable; player skill is expressed AFTER impact by escaping the
            // movement lock with 15 discrete SPACE presses. This stays server-authoritative.
            HydraStunManager.stun(player);

            // Only emit world-space particles when the victim is still in this dimension. The HUD,
            // damage, launch and QTE above are UUID-authoritative and do not depend on rendering.
            if (player.level() == level) {
                sendEncodedParticle(level, ModParticles.HYDRA_FIREBALL,
                    player.getX(), player.getY() + 0.75, player.getZ(), 2.35, 0.0, 0.0);
                for (int spark = 0; spark < 4; spark++) {
                    sendEncodedParticle(level, ModParticles.HYDRA_SPARK,
                        player.getX() + (hydra.getRandom().nextDouble() - 0.5) * 0.80,
                        player.getY() + 0.45 + hydra.getRandom().nextDouble() * 1.10,
                        player.getZ() + (hydra.getRandom().nextDouble() - 0.5) * 0.80,
                        2.10 + hydra.getRandom().nextDouble() * 1.20, 0.0, 0.0);
                }
            }

            HydraDiagnostics.event("LANDING_WAVE_HIT", "Hydra #" + hydra.getId()
                + " player=" + player.getGameProfile().getName()
                + " capturedRadius=" + String.format("%.2f", target.triggerRadius)
                + " currentDistance=" + String.format("%.2f", Math.sqrt(player.distanceToSqr(hydra)))
                + " damage=" + hydra.scaleDamage(LANDING_WAVE_DAMAGE)
                + " hurt=" + hurt
                + " unavoidable=true");
        }
    }

    private void tickGroundWave(ServerLevel level) {
        if (groundWave == null) return;
        groundWave.age++;

        // Original MythicMobs projectile: v=12 blocks/sec, i=7 ticks, mr=32.
        // oT is therefore evaluated once every 7 ticks, NOT every server tick.
        // R3 spawned ~53 GeckoLib crack entities per stomp; the source pack spawns ~8.
        if ((groundWave.age % 7) != 0) return;

        groundWave.distance += (12.0 / 20.0) * 7.0; // 4.2 blocks per projectile update
        if (groundWave.distance > 32.0) { groundWave = null; return; }

        Vec3 p = groundWave.start.add(groundWave.dir.scale(groundWave.distance));
        spawnGroundCrack(level, p);
    }

    private void spawnGroundCrack(ServerLevel level, Vec3 p) {
        var crack = new HydraGroundCrackEntity(ModEntities.GROUND_CRACK, level);
        crack.setPos(
            p.x,
            level.getHeightmapPos(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                net.minecraft.core.BlockPos.containing(p)
            ).getY() + .02,
            p.z
        );
        crack.setYRot(hydra.getRandom().nextFloat() * 360f);
        crack.setOwner(hydra);
        level.addFreshEntity(crack);
    }

    private void tailSweep(ServerLevel level, boolean left, int step) {
        // Exact sampled world positions from the original Blockbench animation.
        // Query entities ONCE for the whole swept volume, then test against each sampled tail bone.
        // This preserves the 14-bone hit shape while avoiding 14 spatial-index scans per tick.
        Vec3[] localBones = GeneratedCombatAnchors.tail(left, 20 + step);
        if (localBones.length == 0) return;

        Vec3[] worldBones = new Vec3[localBones.length];
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < localBones.length; i++) {
            Vec3 point = HydraMath.localToWorld(hydra, localBones[i]);
            worldBones[i] = point;
            minX = Math.min(minX, point.x); minY = Math.min(minY, point.y); minZ = Math.min(minZ, point.z);
            maxX = Math.max(maxX, point.x); maxY = Math.max(maxY, point.y); maxZ = Math.max(maxZ, point.z);
        }

        AABB broadPhase = new AABB(minX, minY, minZ, maxX, maxY, maxZ).inflate(HydraScale.distance(1.45), HydraScale.distance(1.25), HydraScale.distance(1.45));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, broadPhase, e -> e != hydra && e.isAlive() && !HydraFriendlyFire.isOwnedSummon(e, hydra))) {
            if (tailVictims.contains(e.getUUID())) continue;

            AABB victimBox = e.getBoundingBox();
            boolean touched = false;
            for (Vec3 point : worldBones) {
                if (victimBox.intersects(new AABB(point, point).inflate(HydraScale.distance(1.45), HydraScale.distance(1.25), HydraScale.distance(1.45)))) {
                    touched = true;
                    break;
                }
            }
            if (!touched || !tailVictims.add(e.getUUID())) continue;

            e.hurt(level.damageSources().mobAttack(hydra), hydra.scaleDamage(2f));
            Vec3 away = HydraMath.horizontalAway(hydra, e);
            e.setDeltaMovement(e.getDeltaMovement().add(away.scale(1.0)).add(0, .5, 0));
            e.hurtMarked = true;
            if (e instanceof ServerPlayer player) {
                // Tail victims are already deduplicated by tailVictims, so this cannot spam each tick.
                ServerPlayNetworking.send(player, HydraScreenFxPayload.impact(6, 0.36f));
            }
            HydraDiagnostics.event("HIT", "Hydra #" + hydra.getId() + " tail hit "
                + e.getName().getString() + "#" + e.getId() + " step=" + step);
        }
    }

    private void spawnFlame(ServerLevel level, Head head) {
        HeadTimeline timeline = headTimelines.get(head);
        if (timeline == null) return;

        Vec3 jawLocal = GeneratedCombatAnchors.flameJaw(head.index, timeline.tick);
        Vec3 targetLocal = GeneratedCombatAnchors.flameTarget(head.index, timeline.tick);
        Vec3 rawOrigin = HydraMath.localToWorld(hydra, jawLocal).add(0, -HydraScale.distance(1.0), 0); // giant-rig syo
        Vec3 modelTarget = HydraMath.localToWorld(hydra, targetLocal);
        Vec3 baseAim = modelTarget.subtract(rawOrigin);
        if (baseAim.lengthSqr() < 1.0e-6 && target != null)
            baseAim = target.position().add(0, target.getBbHeight() * .5, 0).subtract(rawOrigin);
        Vec3 baseDir = baseAim.lengthSqr() < 1.0e-6 ? hydra.getLookAngle() : baseAim.normalize();
        Vec3 side = new Vec3(-baseDir.z, 0, baseDir.x);
        if (side.lengthSqr() > 1.0e-6) side = side.normalize();
        Vec3 origin = rawOrigin.add(side.scale(HydraScale.distance(1.0))); // giant-rig sso
        Vec3 end = modelTarget.add(side.scale((hydra.getRandom().nextDouble() * 2.0 - 1.0) * HydraScale.WORLD)); // eso=-1..1
        Vec3 aim = end.subtract(origin);

        // Hydra is x3 now. Head 4 was visually ending near the jaw, so only H4 receives the
        // authored-range expansion requested for the giant rig: ~75 blocks of travel over the same
        // 20-tick flame packet lifetime. Head 1 intentionally keeps its existing shorter reach.
        double speed = head == Head.ONE ? 15.0 / 20.0 : 75.0 / 20.0;
        int fireStart = head == Head.ONE ? 30 : 20;
        if (((timeline.tick - fireStart) % 20) == 0)
            playHeadSound(level, head, ModSounds.FLAMETHROWER_LOOP, head == Head.ONE ? .75f : 1f,
                1.0f, 1.1f, "flamethrower_loop@" + timeline.tick);

        HydraFlameManager.spawn(level, hydra, origin, aim, speed, 0.0);
    }

    private void tickTurning() {
        if (target == null || globalCooldown > 0 || leapLock > 0 || bodyAction != BodyAction.NONE) {
            hydra.setTurnDirection(0); return;
        }
        float rel = HydraMath.relativeYaw(hydra, target);
        if (Math.abs(rel) < 8) { hydra.setTurnDirection(0); return; }
        int dir = rel > 0 ? 1 : -1;
        hydra.setTurnDirection(dir);
        hydra.setYRot(hydra.getYRot() + dir);
    }


    /**
     * Remove the selected head's server timeline when that head is severed. The original
     * ModelEngine part disappears immediately, so continuing to spawn bite/flame effects
     * from a now-missing chain is both visually wrong and can keep a GeckoLib overlay alive.
     */
    /** Start the body-helper phase used by animation.hydra.head_break. */
    public void startMultipartHeadBreak() {
        multipartHeadBreakStartTick = hydra.tickCount;
    }

    private int multipartHeadBreakTick() {
        if (multipartHeadBreakStartTick == Integer.MIN_VALUE) return -1;
        int elapsed = hydra.tickCount - multipartHeadBreakStartTick;
        if (elapsed > 40) {
            multipartHeadBreakStartTick = Integer.MIN_VALUE;
            return -1;
        }
        return Math.max(0, elapsed);
    }

    public void cancelHeadAction(int headIndex) {
        Head head = switch (headIndex) {
            case 1 -> Head.ONE;
            case 2 -> Head.TWO;
            case 3 -> Head.THREE;
            case 4 -> Head.FOUR;
            case 5 -> Head.FIVE;
            default -> null;
        };
        if (head != null && headTimelines.remove(head) != null)
            HydraDiagnostics.event("ANIMATION", "Hydra #" + hydra.getId() + " cancelled active head timeline for severed head " + headIndex);
    }

    public boolean tryBreakRandomHead(ServerLevel level) {
        if (hydra.getHealth() >= hydra.getMaxHealth() * .5f || globalCooldown > 0 || !ready(Action.HEAD_BREAK)) return false;
        int[] choices = {1, 5, 3};
        int head = choices[hydra.getRandom().nextInt(choices.length)];
        // randomskill itself enters its 20 s cooldown even when the selected child fails its missing-head condition.
        setCd(Action.HEAD_BREAK, 400);
        if (hydra.isHeadMissing(head)) return false;
        globalCooldown = 40;
        hydra.breakHead(level, head);
        return true;
    }

    private void damageBiteBox(ServerLevel level, Head head, HeadTimeline timeline, Vec3 center) {
        AABB box = new AABB(
            center.x - BITE_HIT_RADIUS, center.y - BITE_HIT_VERTICAL, center.z - BITE_HIT_RADIUS,
            center.x + BITE_HIT_RADIUS, center.y + BITE_HIT_VERTICAL, center.z + BITE_HIT_RADIUS);

        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, box,
            player -> player.isAlive() && !player.isSpectator())) {
            if (timeline.hitVictims.contains(player.getUUID())) continue;

            Vec3 playerCenter = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
            if (!biteHasClearPath(level, center, playerCenter)) continue;
            timeline.hitVictims.add(player.getUUID());

            player.hurt(level.damageSources().mobAttack(hydra), hydra.scaleDamage(BITE_DAMAGE));
            Vec3 away = HydraMath.horizontalAway(hydra, player);
            player.setDeltaMovement(player.getDeltaMovement()
                .add(away.scale(BITE_KNOCKBACK))
                .add(0.0, BITE_LIFT, 0.0));
            player.hurtMarked = true;
            // Victim-only micro pulse: no broadcast and at most once per victim per bite timeline.
            ServerPlayNetworking.send(player, HydraScreenFxPayload.corruption(6, 0.30f));

            HydraDiagnostics.event("BITE_HIT", "Hydra #" + hydra.getId() + " head=" + head.index
                + " hit " + player.getGameProfile().getName()
                + " damage=" + hydra.scaleDamage(BITE_DAMAGE)
                + " jaw=" + String.format("%.2f,%.2f,%.2f", center.x, center.y, center.z));
        }
    }

    private void damageBox(ServerLevel level, Vec3 center, double hr, double vr, float damage, double horizontal, double vertical, Set<UUID> once) {
        AABB box = new AABB(center.x-hr, center.y-vr, center.z-hr, center.x+hr, center.y+vr, center.z+hr);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != hydra && e.isAlive() && !HydraFriendlyFire.isOwnedSummon(e, hydra))) {
            if (once != null && !once.add(e.getUUID())) continue;
            e.hurt(level.damageSources().mobAttack(hydra), hydra.scaleDamage(damage));
            Vec3 away = HydraMath.horizontalAway(hydra,e);
            e.setDeltaMovement(e.getDeltaMovement().add(away.scale(horizontal)).add(0,vertical,0));
            e.hurtMarked = true;
            HydraDiagnostics.event("HIT", "Hydra #" + hydra.getId() + " hit " + e.getName().getString()
                + "#" + e.getId() + " damage=" + hydra.scaleDamage(damage) + " at=" + String.format("%.2f,%.2f,%.2f", center.x, center.y, center.z));
        }
    }

    private void playSound(ServerLevel level, SoundEvent sound, float volume, float minPitch, float maxPitch, String event) {
        float pitch = randomPitch(minPitch, maxPitch);
        level.playSound(null, hydra.getX(), hydra.getY(), hydra.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
        HydraDiagnostics.event("SOUND", "Hydra #" + hydra.getId() + " event=" + event
            + " sound=" + sound.getLocation() + " volume=" + volume + " pitch=" + String.format("%.3f", pitch));
    }

    private void playHeadSound(ServerLevel level, Head head, SoundEvent sound, float volume, float minPitch, float maxPitch, String event) {
        float pitch = randomPitch(minPitch, maxPitch);
        level.playSound(null, hydra.getX(), hydra.getY(), hydra.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
        HydraDiagnostics.event("HEAD" + head.index, "Hydra #" + hydra.getId() + " " + event
            + " sound=" + sound.getLocation() + " volume=" + volume + " pitch=" + String.format("%.3f", pitch));
    }

    /** R13 torso hurtbox state.
     *  0=passive, 1=turn-left, 2=turn-right, 3=stomp-left, 4=stomp-right,
     *  5=tail-left body contribution, 6=leap-left, 7=leap-right, 8=head-break.
     */
    public int multipartBodyMotion() {
        if (multipartHeadBreakTick() >= 0) return GeneratedMultipartHitboxes.BODY_HEAD_BREAK_MOTION;
        if (bodyTick <= 60) {
            if (bodyAction == BodyAction.LEAP_LEFT) return GeneratedMultipartHitboxes.BODY_LEAP_LEFT_MOTION;
            if (bodyAction == BodyAction.LEAP_RIGHT) return GeneratedMultipartHitboxes.BODY_LEAP_RIGHT_MOTION;
            if (bodyAction == BodyAction.STOMP_LEFT) return GeneratedMultipartHitboxes.BODY_STOMP_LEFT_MOTION;
            if (bodyAction == BodyAction.STOMP_RIGHT) return GeneratedMultipartHitboxes.BODY_STOMP_RIGHT_MOTION;
        }
        if (bodyAction == BodyAction.TAIL_LEFT && bodyTick <= 45) return GeneratedMultipartHitboxes.BODY_TAIL_LEFT_MOTION;
        int turn = hydra.getTurnDirection();
        if (turn < 0) return GeneratedMultipartHitboxes.BODY_TURN_LEFT_MOTION;
        if (turn > 0) return GeneratedMultipartHitboxes.BODY_TURN_RIGHT_MOTION;
        return GeneratedMultipartHitboxes.BODY_PASSIVE_MOTION;
    }

    public int multipartBodyTick() {
        int headBreakTick = multipartHeadBreakTick();
        return headBreakTick >= 0 ? headBreakTick : bodyTick;
    }

    /** R13 multipart visual state for the original ModelEngine head/neck OBB helpers.
     *  0=passive, 1=bite, 2=flame, 3=leap-left, 4=leap-right.
     */
    public int multipartHeadMotion(int headIndex) {
        // Leap is p9 in the original state stack and overrides the head-specific p2..p6 clips.
        if (bodyTick <= 60) {
            if (bodyAction == BodyAction.LEAP_LEFT) return 3;
            if (bodyAction == BodyAction.LEAP_RIGHT) return 4;
        }
        Head head = switch (headIndex) {
            case 1 -> Head.ONE; case 2 -> Head.TWO; case 3 -> Head.THREE;
            case 4 -> Head.FOUR; case 5 -> Head.FIVE; default -> null;
        };
        HeadTimeline timeline = head == null ? null : headTimelines.get(head);
        if (timeline == null) return 0;
        return timeline.move == HeadMove.BITE ? 1 : 2;
    }

    public int multipartHeadTick(int headIndex) {
        if ((bodyAction == BodyAction.LEAP_LEFT || bodyAction == BodyAction.LEAP_RIGHT) && bodyTick <= 60) return bodyTick;
        Head head = switch (headIndex) {
            case 1 -> Head.ONE; case 2 -> Head.TWO; case 3 -> Head.THREE;
            case 4 -> Head.FOUR; case 5 -> Head.FIVE; default -> null;
        };
        HeadTimeline timeline = head == null ? null : headTimelines.get(head);
        return timeline == null ? 0 : timeline.tick;
    }

    /** 0=passive, 1=left swipe, 2=right swipe, 3=leap-left, 4=leap-right. */
    public int multipartTailMotion() {
        if (bodyAction == BodyAction.LEAP_LEFT && bodyTick <= 60) return 3;
        if (bodyAction == BodyAction.LEAP_RIGHT && bodyTick <= 60) return 4;
        if (bodyTick > 45) return 0;
        return switch (bodyAction) {
            case TAIL_LEFT -> 1;
            case TAIL_RIGHT -> 2;
            default -> 0;
        };
    }

    public int multipartTailTick() { return bodyTick; }

    // -------------------------------------------------------------------------
    // R21 operator control panel API
    // -------------------------------------------------------------------------

    /** Force the full spotted-roar disruption immediately, ignoring normal cooldowns. */
    public boolean adminForceRoar(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        resetForAdminOverride(false);
        startSpot(level, RoarVariant.CHAOTIC);
        return true;
    }

    /** Force the desaturation + levitation potion roar. */
    public boolean adminForceAbyssalRoar(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        resetForAdminOverride(false);
        startSpot(level, RoarVariant.ABYSSAL);
        return true;
    }

    /** Force the 180-degree upside-down world-render potion roar. */
    public boolean adminForceInvertedRoar(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        resetForAdminOverride(false);
        startSpot(level, RoarVariant.INVERTED);
        return true;
    }

    /** Force the global radial push roar. */
    public boolean adminForceRepulsorRoar(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        resetForAdminOverride(false);
        startSpot(level, RoarVariant.REPULSOR);
        return true;
    }

    /** Spawn the fast 3x3 slash telegraph below every eligible player immediately. */
    public int adminForceGroundAttack(ServerLevel level) {
        if (!hydra.isAlive()) return 0;
        int spawned = 0;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            spawnPlayerSlash(level, player);
            spawned++;
        }
        if (spawned > 0) {
            HydraDiagnostics.event("ADMIN_GROUND", "Hydra #" + hydra.getId()
                + " forced movement-pressure FX under " + spawned + " player(s)");
        }
        return spawned;
    }

    /** Force one bounded reinforcement wave; never exceeds the existing 16-live-minion safety cap. */
    public int adminForceSummonWave(ServerLevel level) {
        if (!hydra.isAlive()) return 0;
        int active = level.getEntitiesOfClass(
            HydraSummonMinionEntity.class,
            hydra.getBoundingBox().inflate(96.0),
            minion -> minion.isAlive() && minion.isOwnedBy(hydra)
        ).size();
        int count = Math.min(6, Math.max(0, 16 - active));
        if (count <= 0) return 0;

        spawnSummonWave(level, count);
        playSound(level, ModSounds.SUMMON_CHANT, 7.0f, 0.95f, 1.05f, "admin_summon_chant");
        level.sendParticles(ParticleTypes.DRAGON_BREATH,
            hydra.getX(), hydra.getY() + 2.0, hydra.getZ(), 48, 2.0, 1.2, 2.0, 0.04);
        sendSummonCorruptionPulse(level, 46.0, 14, 0.48f);
        HydraDiagnostics.event("ADMIN_SUMMON", "Hydra #" + hydra.getId()
            + " forced summon wave count=" + count + " activeBefore=" + active);
        return count;
    }

    public boolean adminForceDragonFireball(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        List<ServerPlayer> pressure = pressureCandidates(level);
        List<ServerPlayer> targets = barrageTargets(level, pressure);
        if (targets.isEmpty()) {
            ServerPlayer fallback = nearestAdminTarget(level);
            if (fallback == null) return false;
            targets = List.of(fallback);
        }
        return launchDragonFireballBarrage(level, targets, dragonFireballBarrageShotCount(targets.size()), "admin_panel") > 0;
    }

    public boolean adminForcePurpleFan(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        ServerPlayer victim = nearestAdminTarget(level);
        if (victim == null) return false;
        resetForAdminOverride(false);
        return launchPurpleFan(level, victim, RANGED_FAN_SHOTS, "admin_panel") > 0;
    }

    public boolean adminForcePurpleCrossfire(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        ServerPlayer victim = nearestAdminTarget(level);
        if (victim == null) return false;
        resetForAdminOverride(false);
        return launchPurpleCrossfire(level, victim, RANGED_CROSSFIRE_SHOTS, "admin_panel") > 0;
    }

    public int adminForceCandleAmbush(ServerLevel level) {
        if (!hydra.isAlive()) return 0;
        List<ServerPlayer> candidates = pressureCandidates(level);
        ServerPlayer victim = !candidates.isEmpty() ? candidates.get(0) : nearestAdminTarget(level);
        if (victim == null) return 0;
        return spawnCandleAmbush(level, victim, 4);
    }

    public boolean adminForceStomp(boolean left) {
        if (!hydra.isAlive()) return false;
        resetForAdminOverride(false);
        startStomp(left);
        return true;
    }

    public boolean adminForceTail(boolean left) {
        if (!hydra.isAlive()) return false;
        resetForAdminOverride(false);
        startTail(left);
        return true;
    }

    public boolean adminForceLeap(boolean left) {
        if (!hydra.isAlive()) return false;
        resetForAdminOverride(false);
        startLeap(left);
        return true;
    }

    /** Trigger only the R24 landing shockwave, useful for OP testing without replaying the leap. */
    public boolean adminForceLandingWave(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        playSound(level, ModSounds.LAND, 5f, .9f, 1.1f, "admin_landing_wave");
        startLandingShockwave(level, hydra.position(), "admin_panel");
        return true;
    }

    /** Force a physical bite using the living head whose authored mouth is closest to TARGET. */
    public boolean adminForceBite(ServerLevel level) {
        if (!hydra.isAlive()) return false;
        if (!isValidAdminTarget(target, level)) {
            target = nearestAdminTarget(level);
            hydra.setTarget(target);
        }
        if (target == null) return false;

        resetForAdminOverride(false);
        Vec3 targetCenter = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
        Head bestHead = null;
        Vec3 bestMouth = null;
        double bestDistanceSq = Double.MAX_VALUE;

        for (Head head : Head.values()) {
            if (hydra.isHeadMissing(head.index)) continue;
            Vec3 mouth = biteRestMouth(head);
            double dy = Math.abs(targetCenter.y - mouth.y);
            double dx = targetCenter.x - mouth.x;
            double dz = targetCenter.z - mouth.z;
            double horizontalSq = dx * dx + dz * dz;
            if (dy > BITE_TRIGGER_VERTICAL || horizontalSq > BITE_TRIGGER_RADIUS * BITE_TRIGGER_RADIUS) continue;
            if (!biteHasClearPath(level, mouth, targetCenter)) continue;
            double d = horizontalSq + (dy * 0.45) * (dy * 0.45);
            if (d < bestDistanceSq) {
                bestDistanceSq = d;
                bestHead = head;
                bestMouth = mouth;
            }
        }

        if (bestHead == null) {
            HydraDiagnostics.event("ADMIN_BITE", "Hydra #" + hydra.getId()
                + " target=" + target.getName().getString() + " outside mouth reach " + BITE_TRIGGER_RADIUS);
            return false;
        }

        startBite(bestHead, bestMouth);
        return true;
    }

    public boolean adminForceFlame(ServerLevel level, int headIndex) {
        if (!hydra.isAlive()) return false;
        if (headIndex == 1 && hydra.isHeadMissing(1)) return false;
        if (headIndex != 1 && headIndex != 4) return false;

        // A manual flame command should work even before the normal combat AI has selected
        // anybody. Preserve an explicit TARGET NEXT selection when it is still valid; otherwise
        // fall back to the nearest eligible player in this dimension.
        if (!isValidAdminTarget(target, level)) {
            target = nearestAdminTarget(level);
            hydra.setTarget(target);
        }
        if (target == null) return false;

        resetForAdminOverride(false);
        startFlame(headIndex == 1 ? Head.ONE : Head.FOUR);
        return true;
    }

    private boolean isValidAdminTarget(LivingEntity candidate, ServerLevel level) {
        return candidate != null
            && candidate.isAlive()
            && !candidate.isRemoved()
            && candidate.level() == level
            && (!(candidate instanceof ServerPlayer player) || !player.isSpectator());
    }

    private ServerPlayer nearestAdminTarget(ServerLevel level) {
        ServerPlayer best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            double distance = player.distanceToSqr(hydra);
            if (distance < bestDistance) {
                best = player;
                bestDistance = distance;
            }
        }
        if (best != null) {
            threat.merge(best.getUUID(), 1.0, Double::sum);
            HydraDiagnostics.event("ADMIN_TARGET", "Hydra #" + hydra.getId()
                + " auto-targeted " + best.getName().getString() + "#" + best.getId()
                + " for forced flamethrower");
        }
        return best;
    }

    /** R72 smart tracker button: recent attacker first, nearest player otherwise. */
    public LivingEntity adminCycleTarget(ServerLevel level) {
        ServerPlayer aggressor = recentAggressor(level);
        ServerPlayer selected = aggressor != null ? aggressor : nearestCombatTarget(level);
        if (selected == null) {
            adminTrackerLocked = false;
            target = null;
            hydra.setTarget(null);
            return null;
        }
        target = selected;
        hydra.setTarget(selected);
        adminTrackerLocked = true;
        threat.merge(selected.getUUID(), 1.0, Double::sum);
        HydraDiagnostics.event("ADMIN_TARGET", "Hydra #" + hydra.getId()
            + " smart tracker=" + selected.getName().getString() + "#" + selected.getId()
            + " reason=" + (aggressor != null ? "RECENT_ATTACKER" : "NEAREST")
            + " ai=" + (hydra.isAdminAiPaused() ? "PAUSED" : "RUNNING"));
        return selected;
    }

    /** Remove this Hydra's active reinforcement entities only. */
    public int adminKillSummons(ServerLevel level) {
        AABB area = hydra.getBoundingBox().inflate(128.0);
        List<HydraSummonMinionEntity> minions = level.getEntitiesOfClass(
            HydraSummonMinionEntity.class, area, minion -> minion.isOwnedBy(hydra));
        List<HydraSummonHoleEntity> holes = level.getEntitiesOfClass(
            HydraSummonHoleEntity.class, area, hole -> hole.isOwnedBy(hydra));
        List<HydraCandleWarriorEntity> candles = level.getEntitiesOfClass(
            HydraCandleWarriorEntity.class, area, warrior -> warrior.isOwnedBy(hydra));
        minions.forEach(Entity::discard);
        holes.forEach(Entity::discard);
        candles.forEach(Entity::discard);
        int removed = minions.size() + holes.size() + candles.size();
        HydraDiagnostics.event("ADMIN_SUMMON_CLEAR", "Hydra #" + hydra.getId()
            + " removed summons minions=" + minions.size() + " holes=" + holes.size()
            + " candles=" + candles.size());
        return removed;
    }

    /** Cancel current attack timelines and restore the persistent idle/passive GeckoLib layers. */
    public void adminResetActions() {
        resetForAdminOverride(true);
        HydraDiagnostics.event("ADMIN_RESET", "Hydra #" + hydra.getId() + " reset active attack timelines");
    }

    private void resetForAdminOverride(boolean clearGroundWave) {
        if ((bodyAction == BodyAction.LEAP_LEFT || bodyAction == BodyAction.LEAP_RIGHT) && !Double.isNaN(leapBaseY)) {
            hydra.setPos(hydra.getX(), leapBaseY, hydra.getZ());
            hydra.setDeltaMovement(Vec3.ZERO);
        }
        bodyAction = BodyAction.NONE;
        bodyTick = 0;
        leapBaseY = Double.NaN;
        headTimelines.clear();
        tailVictims.clear();
        if (clearGroundWave) {
            groundWave = null;
            landingShockwave = null;
        }
        globalCooldown = 0;
        biteCenterLock = biteLeftLock = biteRightLock = 0;
        tailSwipeLock = leapLock = flamethrowerLock = roarLock = 0;
        spotAnimationDelay = 0;
        roarDisruptionDelay = 0;
        roarDisruptionTicks = 0;
        roarVariant = RoarVariant.CHAOTIC;
        repulsorPushes.clear();
        specialRoarCooldown = SPECIAL_ROAR_FIRST_DELAY_TICKS;
        dragonFireballCooldown = DRAGON_FIREBALL_FIRST_DELAY_TICKS;
        rangedPatternCooldown = RANGED_PATTERN_FIRST_DELAY_TICKS;
        candleAmbushCooldown = CANDLE_AMBUSH_FIRST_DELAY_TICKS;
        hydra.setTurnDirection(0);
        hydra.resetAnimationOverlays();
    }

    public String adminTargetName() {
        return target == null ? "none" : target.getName().getString();
    }

    public String adminActionName() {
        if (bodyAction != BodyAction.NONE) return bodyAction.name();
        if (!headTimelines.isEmpty()) return "HEAD_" + headTimelines.keySet().iterator().next().index;
        return "IDLE";
    }

    public String debugHeads() {
        StringBuilder out = new StringBuilder(1024);
        for (Head head : Head.values()) {
            Action bite = switch (head) {
                case ONE -> Action.BITE_1; case TWO -> Action.BITE_2; case THREE -> Action.BITE_3;
                case FOUR -> Action.BITE_4; case FIVE -> Action.BITE_5;
            };
            HeadTimeline timeline = headTimelines.get(head);
            out.append("HEAD ").append(head.index)
                .append(" missing=").append(hydra.isHeadMissing(head.index))
                .append(" biteCd=").append(cooldown.getOrDefault(bite, 0));
            if (head == Head.ONE) out.append(" flameCd=").append(cooldown.getOrDefault(Action.FLAME_1, 0));
            if (head == Head.FOUR) out.append(" flameCd=").append(cooldown.getOrDefault(Action.FLAME_4, 0));
            out.append(" timeline=").append(timeline == null ? "idle/passive" : timeline.move + "@" + timeline.tick).append('\n');
        }
        out.append("locks center=").append(biteCenterLock).append(" left=").append(biteLeftLock)
            .append(" right=").append(biteRightLock).append(" flame=").append(flamethrowerLock)
            .append(" roar=").append(roarLock).append(" global=").append(globalCooldown);
        return out.toString();
    }

    public String debugCompact() {
        return "body=" + bodyAction + " bodyTick=" + bodyTick + " globalCd=" + globalCooldown
            + " target=" + (target == null ? "none" : target.getName().getString())
            + " timelines=" + headTimelines.keySet();
    }

    public String debugSnapshot() {
        StringBuilder out = new StringBuilder(1536);
        out.append("Body action: ").append(bodyAction).append(" tick=").append(bodyTick).append('\n')
            .append("Target: ").append(target == null ? "none" : target.getName().getString() + "#" + target.getId()).append('\n')
            .append("Global cooldown: ").append(globalCooldown).append('\n')
            .append("Locks: centerBite=").append(biteCenterLock)
            .append(" leftBite=").append(biteLeftLock).append(" rightBite=").append(biteRightLock)
            .append(" tail=").append(tailSwipeLock).append(" leap=").append(leapLock)
            .append(" flame=").append(flamethrowerLock).append(" roar=").append(roarLock).append('\n')
            .append("Growl clock: ").append(growlClock).append(" spotDelay=").append(spotAnimationDelay)
            .append(" slashCd=").append(playerSlashCooldown).append(" summonCd=").append(summonCooldown)
            .append(" dragonFireballCd=").append(dragonFireballCooldown)
            .append(" rangedPatternCd=").append(rangedPatternCooldown)
            .append(" candleAmbushCd=").append(candleAmbushCooldown).append('\n')
            .append("Head timelines: ");
        if (headTimelines.isEmpty()) out.append("none\n");
        else {
            out.append('\n');
            headTimelines.forEach((head, timeline) -> out.append("  - head ").append(head.index)
                .append(" move=").append(timeline.move).append(" tick=").append(timeline.tick).append('\n'));
        }
        out.append("Cooldowns:\n");
        for (Action action : Action.values()) out.append("  - ").append(action).append('=').append(cooldown.getOrDefault(action, 0)).append('\n');
        out.append("Threat entries: ").append(threat.size()).append('\n');
        threat.forEach((uuid, value) -> out.append("  - ").append(uuid).append(" = ").append(String.format("%.2f", value)).append('\n'));
        out.append("Tail victims this swipe: ").append(tailVictims.size()).append('\n');
        out.append("Ground wave: ").append(groundWave == null ? "none"
            : "age=" + groundWave.age + " distance=" + String.format("%.2f", groundWave.distance)).append('\n');
        out.append("Landing shockwave: ").append(landingShockwave == null ? "none"
            : "age=" + landingShockwave.age + " radius=" + String.format("%.2f", landingShockwave.radius)
                + " hits=" + landingShockwave.hitPlayers.size()).append('\n');
        return out.toString();
    }

    private boolean ready(Action action) { return cooldown.getOrDefault(action, 0) <= 0; }
    private void setCd(Action action, int ticks) { cooldown.put(action, ticks); }
    private float randomPitch(float min, float max) { return min + hydra.getRandom().nextFloat()*(max-min); }

    public enum Head { ONE(1), TWO(2), THREE(3), FOUR(4), FIVE(5); final int index; Head(int i){index=i;} }
    private enum HeadMove { BITE, FLAME }
    private enum BodyAction { NONE, STOMP_LEFT, STOMP_RIGHT, TAIL_LEFT, TAIL_RIGHT, LEAP_LEFT, LEAP_RIGHT }
    private enum RoarVariant { CHAOTIC, ABYSSAL, INVERTED, REPULSOR }
    private enum Action { SPOT, BITE_1, BITE_2, BITE_3, BITE_4, BITE_5, STOMP_LEFT, STOMP_RIGHT, TAIL_LEFT, TAIL_RIGHT, LEAP_LEFT, LEAP_RIGHT, FLAME_1, FLAME_4, HEAD_BREAK }
    private static final class HeadTimeline {
        final HeadMove move;
        int tick;
        final Vec3 anchor;
        final Set<UUID> hitVictims = new HashSet<>();
        HeadTimeline(HeadMove m, int t, Vec3 a) { move = m; tick = t; anchor = a; }
    }
    private static final class RepulsorPushState {
        final Vec3 direction;
        final double power;
        int ticksRemaining;
        RepulsorPushState(Vec3 direction, double power, int ticksRemaining) {
            this.direction = direction;
            this.power = power;
            this.ticksRemaining = ticksRemaining;
        }
    }
    private static final class GroundWave { final Vec3 start,dir; int age; double distance; GroundWave(Vec3 s,Vec3 d,int a,double dist){start=s;dir=d;age=a;distance=dist;} }
    private static final class LandingWaveTarget {
        final double triggerRadius;
        final double dirX;
        final double dirZ;

        LandingWaveTarget(double triggerRadius, double dirX, double dirZ) {
            this.triggerRadius = triggerRadius;
            this.dirX = dirX;
            this.dirZ = dirZ;
        }
    }

    private static final class LandingShockwave {
        final Vec3 center;
        final Map<UUID, LandingWaveTarget> targets = new LinkedHashMap<>();
        final Set<UUID> hitPlayers = new HashSet<>();
        int age;
        double radius;
        double nextMacroBurstRadius = LANDING_WAVE_MACRO_BURST_START_RADIUS;
        int macroBurstIndex;
        LandingShockwave(Vec3 center) { this.center = center; }
    }
}
