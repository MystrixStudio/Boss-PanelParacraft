package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import com.bossmystrix.dragon.network.CrystalArenaVfxPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * R56 abrupt recoil model. The first frame is intentionally violent, the second frame rebounds,
 * then the kick decays. This feels like mass/impact rather than the old smooth sinusoidal shake.
 */
public final class DragonCameraShakeManager {
    private static final int MAX_ACTIVE = 8;
    private static final Deque<Shake> ACTIVE = new ArrayDeque<>();
    // R75: keep impacts readable without fighting the player's aim.
    private static final float PLAYABLE_SHAKE_SCALE = 0.22f;
    private static final float MAX_PITCH_PER_TICK = 2.6f;
    private static final float MAX_YAW_PER_TICK = 1.7f;

    public static void trigger(Minecraft minecraft, DragonAttackVfxPayload payload) {
        if (minecraft.level == null || minecraft.player == null || payload == null) return;
        if (!supported(payload.effectId())) return;

        Entity entity = minecraft.level.getEntity(payload.dragonId());
        if (!(entity instanceof AbstractDragonBossEntity dragon) || dragon.isRemoved()) return;

        double maxDistance = switch (payload.effectId()) {
            case DragonAttackVfxPayload.GROUND_WALK -> 46.0;
            case DragonAttackVfxPayload.GROUND_SPRINT -> 68.0;
            case DragonAttackVfxPayload.FOOTSTEP_WALK -> 38.0;
            case DragonAttackVfxPayload.FOOTSTEP_SPRINT -> 58.0;
            case DragonAttackVfxPayload.STOMP_BURST -> 72.0;
            case DragonAttackVfxPayload.CHARGE_CONTACT -> 54.0;
            case DragonAttackVfxPayload.DIVE_IMPACT -> 96.0;
            case DragonAttackVfxPayload.BARRAGE_CHARGE -> 110.0;
            case DragonAttackVfxPayload.BARRAGE_VOLLEY -> 120.0;
            case DragonAttackVfxPayload.REPULSION -> 82.0;
            case DragonAttackVfxPayload.METEOR_AFTERSHOCK -> 112.0;
            case DragonAttackVfxPayload.MEGA_STOMP -> 86.0;
            case DragonAttackVfxPayload.METEOR_STORM -> 132.0;
            case DragonAttackVfxPayload.CROSSFIRE -> 118.0;
            case DragonAttackVfxPayload.CARPET_BOMB -> 124.0;
            case DragonAttackVfxPayload.HUNTER_BURST -> 104.0;
            case DragonAttackVfxPayload.CRYSTAL_NOVA -> 106.0;
            case DragonAttackVfxPayload.SPIRAL_STORM -> 128.0;
            case DragonAttackVfxPayload.SKYFALL_BARRAGE, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                 DragonAttackVfxPayload.SECTOR_COLLAPSE, DragonAttackVfxPayload.CLOSING_RING,
                 DragonAttackVfxPayload.FAULT_LINES, DragonAttackVfxPayload.ROTATING_CROSS,
                 DragonAttackVfxPayload.MOVING_WALL, DragonAttackVfxPayload.GRID_EXECUTION,
                 DragonAttackVfxPayload.CRYSTAL_MINES -> 148.0;
            case DragonAttackVfxPayload.CATACLYSM -> 176.0;
            case DragonAttackVfxPayload.THUNDER_RUN_STEP -> 52.0;
            case DragonAttackVfxPayload.THUNDER_METEOR -> 108.0;
            case DragonAttackVfxPayload.THUNDER_LANDING -> 132.0;
            case DragonAttackVfxPayload.THUNDER_BEAM -> 94.0;
            case DragonAttackVfxPayload.THUNDER_MULTISHOT -> 112.0;
            case DragonAttackVfxPayload.THUNDER_RAGE -> 150.0;
            case DragonAttackVfxPayload.THUNDER_REALITY -> 142.0;
            case DragonAttackVfxPayload.THUNDER_SKY_RAIN -> 148.0;
            case DragonAttackVfxPayload.THUNDER_REALITY_CROWN -> 156.0;
            default -> 0.0;
        };
        double distance = minecraft.player.distanceTo(dragon);
        if (distance > maxDistance) return;

        float falloff = Mth.clamp((float)(1.0 - distance / maxDistance), 0.08f, 1.0f);
        float baseStrength = switch (payload.effectId()) {
            case DragonAttackVfxPayload.GROUND_WALK -> 0.92f;
            case DragonAttackVfxPayload.GROUND_SPRINT -> 1.72f;
            case DragonAttackVfxPayload.FOOTSTEP_WALK -> 0.78f;
            case DragonAttackVfxPayload.FOOTSTEP_SPRINT -> 1.48f;
            case DragonAttackVfxPayload.STOMP_BURST -> 2.15f;
            case DragonAttackVfxPayload.CHARGE_CONTACT -> 2.65f;
            case DragonAttackVfxPayload.DIVE_IMPACT -> 3.55f;
            case DragonAttackVfxPayload.BARRAGE_CHARGE -> 0.72f;
            case DragonAttackVfxPayload.BARRAGE_VOLLEY -> 1.55f;
            case DragonAttackVfxPayload.REPULSION -> 2.85f;
            case DragonAttackVfxPayload.METEOR_AFTERSHOCK -> 2.60f;
            case DragonAttackVfxPayload.MEGA_STOMP -> 2.90f;
            case DragonAttackVfxPayload.METEOR_STORM -> 1.95f;
            case DragonAttackVfxPayload.CROSSFIRE -> 1.72f;
            case DragonAttackVfxPayload.CARPET_BOMB -> 1.88f;
            case DragonAttackVfxPayload.HUNTER_BURST -> 1.64f;
            case DragonAttackVfxPayload.CRYSTAL_NOVA -> 3.15f;
            case DragonAttackVfxPayload.SPIRAL_STORM -> 1.92f;
            case DragonAttackVfxPayload.SKYFALL_BARRAGE, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                 DragonAttackVfxPayload.SECTOR_COLLAPSE, DragonAttackVfxPayload.CLOSING_RING,
                 DragonAttackVfxPayload.FAULT_LINES, DragonAttackVfxPayload.ROTATING_CROSS,
                 DragonAttackVfxPayload.MOVING_WALL, DragonAttackVfxPayload.GRID_EXECUTION,
                 DragonAttackVfxPayload.CRYSTAL_MINES -> 2.05f;
            case DragonAttackVfxPayload.CATACLYSM -> 3.45f;
            case DragonAttackVfxPayload.THUNDER_RUN_STEP -> 0.34f;
            case DragonAttackVfxPayload.THUNDER_METEOR -> 1.65f;
            case DragonAttackVfxPayload.THUNDER_LANDING -> 2.85f;
            case DragonAttackVfxPayload.THUNDER_BEAM -> 0.42f;
            case DragonAttackVfxPayload.THUNDER_MULTISHOT -> 0.62f;
            case DragonAttackVfxPayload.THUNDER_RAGE -> 0.88f;
            case DragonAttackVfxPayload.THUNDER_REALITY -> 2.25f;
            case DragonAttackVfxPayload.THUNDER_SKY_RAIN -> 0.82f;
            case DragonAttackVfxPayload.THUNDER_REALITY_CROWN -> 1.48f;
            default -> 0.0f;
        };
        int duration = switch (payload.effectId()) {
            case DragonAttackVfxPayload.FOOTSTEP_WALK -> 5;
            case DragonAttackVfxPayload.GROUND_WALK -> 6;
            case DragonAttackVfxPayload.FOOTSTEP_SPRINT -> 6;
            case DragonAttackVfxPayload.GROUND_SPRINT -> 7;
            case DragonAttackVfxPayload.STOMP_BURST -> 8;
            case DragonAttackVfxPayload.CHARGE_CONTACT -> 9;
            case DragonAttackVfxPayload.DIVE_IMPACT -> 12;
            case DragonAttackVfxPayload.BARRAGE_CHARGE -> 10;
            case DragonAttackVfxPayload.BARRAGE_VOLLEY -> 7;
            case DragonAttackVfxPayload.REPULSION -> 10;
            case DragonAttackVfxPayload.METEOR_AFTERSHOCK -> 9;
            case DragonAttackVfxPayload.MEGA_STOMP -> 10;
            case DragonAttackVfxPayload.METEOR_STORM -> 10;
            case DragonAttackVfxPayload.CROSSFIRE -> 8;
            case DragonAttackVfxPayload.CARPET_BOMB -> 9;
            case DragonAttackVfxPayload.HUNTER_BURST -> 7;
            case DragonAttackVfxPayload.CRYSTAL_NOVA -> 11;
            case DragonAttackVfxPayload.SPIRAL_STORM -> 9;
            case DragonAttackVfxPayload.SKYFALL_BARRAGE, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                 DragonAttackVfxPayload.SECTOR_COLLAPSE, DragonAttackVfxPayload.CLOSING_RING,
                 DragonAttackVfxPayload.FAULT_LINES, DragonAttackVfxPayload.ROTATING_CROSS,
                 DragonAttackVfxPayload.MOVING_WALL, DragonAttackVfxPayload.GRID_EXECUTION,
                 DragonAttackVfxPayload.CRYSTAL_MINES -> 9;
            case DragonAttackVfxPayload.CATACLYSM -> 13;
            case DragonAttackVfxPayload.THUNDER_RUN_STEP -> 4;
            case DragonAttackVfxPayload.THUNDER_METEOR -> 8;
            case DragonAttackVfxPayload.THUNDER_LANDING -> 11;
            case DragonAttackVfxPayload.THUNDER_BEAM -> 4;
            case DragonAttackVfxPayload.THUNDER_MULTISHOT -> 5;
            case DragonAttackVfxPayload.THUNDER_RAGE -> 7;
            case DragonAttackVfxPayload.THUNDER_REALITY -> 10;
            case DragonAttackVfxPayload.THUNDER_SKY_RAIN -> 6;
            case DragonAttackVfxPayload.THUNDER_REALITY_CROWN -> 8;
            default -> 5;
        };
        float strength = baseStrength * falloff * Mth.clamp(payload.intensity(), 0.45f, 2.40f);
        while (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.pollFirst();
        ACTIVE.addLast(new Shake(strength, duration, payload.effectId()));
    }

    private static boolean supported(int effect) {
        return effect == DragonAttackVfxPayload.GROUND_WALK
            || effect == DragonAttackVfxPayload.GROUND_SPRINT
            || effect == DragonAttackVfxPayload.FOOTSTEP_WALK
            || effect == DragonAttackVfxPayload.FOOTSTEP_SPRINT
            || effect == DragonAttackVfxPayload.STOMP_BURST
            || effect == DragonAttackVfxPayload.CHARGE_CONTACT
            || effect == DragonAttackVfxPayload.DIVE_IMPACT
            || effect == DragonAttackVfxPayload.BARRAGE_CHARGE
            || effect == DragonAttackVfxPayload.BARRAGE_VOLLEY
            || effect == DragonAttackVfxPayload.REPULSION
            || effect == DragonAttackVfxPayload.METEOR_AFTERSHOCK
            || effect == DragonAttackVfxPayload.MEGA_STOMP
            || effect == DragonAttackVfxPayload.METEOR_STORM
            || effect == DragonAttackVfxPayload.CROSSFIRE
            || effect == DragonAttackVfxPayload.CARPET_BOMB
            || effect == DragonAttackVfxPayload.HUNTER_BURST
            || effect == DragonAttackVfxPayload.CRYSTAL_NOVA
            || effect == DragonAttackVfxPayload.SPIRAL_STORM
            || effect == DragonAttackVfxPayload.SKYFALL_BARRAGE
            || effect == DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE
            || effect == DragonAttackVfxPayload.SECTOR_COLLAPSE
            || effect == DragonAttackVfxPayload.CLOSING_RING
            || effect == DragonAttackVfxPayload.FAULT_LINES
            || effect == DragonAttackVfxPayload.ROTATING_CROSS
            || effect == DragonAttackVfxPayload.MOVING_WALL
            || effect == DragonAttackVfxPayload.GRID_EXECUTION
            || effect == DragonAttackVfxPayload.CRYSTAL_MINES
            || effect == DragonAttackVfxPayload.CATACLYSM
            || effect == DragonAttackVfxPayload.THUNDER_RUN_STEP
            || effect == DragonAttackVfxPayload.THUNDER_METEOR
            || effect == DragonAttackVfxPayload.THUNDER_LANDING
            || effect == DragonAttackVfxPayload.THUNDER_BEAM
            || effect == DragonAttackVfxPayload.THUNDER_MULTISHOT
            || effect == DragonAttackVfxPayload.THUNDER_RAGE
            || effect == DragonAttackVfxPayload.THUNDER_REALITY
            || effect == DragonAttackVfxPayload.THUNDER_SKY_RAIN
            || effect == DragonAttackVfxPayload.THUNDER_REALITY_CROWN;
    }


    /** Camera response to position-aware arena telegraphs. Warnings are subtle; impacts are abrupt. */
    public static void triggerArena(Minecraft minecraft, CrystalArenaVfxPayload payload) {
        if (minecraft == null || minecraft.player == null || payload == null) return;
        double dx = minecraft.player.getX() - payload.x();
        double dy = minecraft.player.getY() - payload.y();
        double dz = minecraft.player.getZ() - payload.z();
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double max = Math.max(18.0, Math.min(96.0, payload.radius() * 3.0 + 24.0));
        if (distance > max) return;
        float falloff = Mth.clamp((float)(1.0 - distance / max), 0.08f, 1.0f);
        float base;
        int duration;
        if (payload.stage() == CrystalArenaVfxPayload.IMPACT) {
            base = payload.effectId() == DragonAttackVfxPayload.CATACLYSM ? 4.0f : 2.35f;
            duration = payload.effectId() == DragonAttackVfxPayload.CATACLYSM ? 13 : 9;
        } else if (payload.stage() == CrystalArenaVfxPayload.SAFE) {
            base = 0.16f;
            duration = 4;
        } else {
            base = 0.38f;
            duration = 5;
        }
        while (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.pollFirst();
        ACTIVE.addLast(new Shake(base * payload.intensity() * falloff, duration, payload.effectId()));
    }

    /** Local impact recoil used by physical Crystal Barrage orbs. */
    public static void triggerLocalBarrageImpact(int variant, float falloff) {
        float base = switch (variant) {
            case 2 -> 3.25f;
            case 1 -> 1.85f;
            default -> 0.92f;
        };
        int duration = variant == 2 ? 11 : variant == 1 ? 8 : 5;
        while (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.pollFirst();
        ACTIVE.addLast(new Shake(base * Mth.clamp(falloff, 0.10f, 1.0f), duration, DragonAttackVfxPayload.BARRAGE_VOLLEY));
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            ACTIVE.clear();
            return;
        }
        if (ACTIVE.isEmpty()) return;

        float pitch = 0.0f;
        float yaw = 0.0f;
        var iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Shake shake = iterator.next();
            float impulse;
            if (shake.age == 0) impulse = 1.0f;
            else if (shake.age == 1) impulse = -0.62f;
            else if (shake.age == 2) impulse = 0.36f;
            else {
                float remain = 1.0f - shake.age / (float)Math.max(1, shake.duration);
                float sign = (shake.age & 1) == 0 ? 1.0f : -1.0f;
                impulse = sign * 0.24f * remain;
            }
            float directionBias = (shake.effect & 1) == 0 ? 1.0f : -1.0f;
            pitch += impulse * shake.strength * 3.55f * PLAYABLE_SHAKE_SCALE;
            yaw += impulse * shake.strength * 2.25f * PLAYABLE_SHAKE_SCALE * directionBias;
            shake.age++;
            if (shake.age >= shake.duration) iterator.remove();
        }

        // Strong and abrupt, but bounded so overlapping raid events cannot spin the player around.
        pitch = Mth.clamp(pitch, -MAX_PITCH_PER_TICK, MAX_PITCH_PER_TICK);
        yaw = Mth.clamp(yaw, -MAX_YAW_PER_TICK, MAX_YAW_PER_TICK);
        if (Math.abs(pitch) > 0.001f || Math.abs(yaw) > 0.001f) {
            minecraft.player.setXRot(Mth.clamp(minecraft.player.getXRot() + pitch, -90.0f, 90.0f));
            minecraft.player.setYRot(minecraft.player.getYRot() + yaw);
        }
    }

    private static final class Shake {
        final float strength;
        final int duration;
        final int effect;
        int age;

        Shake(float strength, int duration, int effect) {
            this.strength = strength;
            this.duration = duration;
            this.effect = effect;
        }
    }

    private DragonCameraShakeManager() {}
}
