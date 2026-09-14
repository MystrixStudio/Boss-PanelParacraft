package com.bossmystrix.hydra.entity;

import com.bossmystrix.hydra.combat.HydraCombatController;
import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.generated.GeneratedMultipartHitboxes;
import com.bossmystrix.hydra.registry.ModEntities;
import com.bossmystrix.hydra.util.HydraMath;
import com.bossmystrix.hydra.util.HydraScale;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.Map;

/**
 * Owns the child hurtbox entities that replace ModelEngine's original ob_* multipart OBB system.
 * The helpers are noSave/noSummon entities and are recreated from the Hydra each time it loads.
 */
public final class HydraMultipartController {
    private final HydraEntity hydra;
    private final HydraCombatController combat;
    private final EnumMap<HydraPartType, HydraPartEntity> parts = new EnumMap<>(HydraPartType.class);
    private long lastRepairLogTick = Long.MIN_VALUE;
    private int lastTurnDirection;
    private int turnAnimationTick;

    public HydraMultipartController(HydraEntity hydra, HydraCombatController combat) {
        this.hydra = hydra;
        this.combat = combat;
    }

    public void tick(ServerLevel level) {
        if (!hydra.isAlive() || hydra.isRemoved()) {
            removeAll();
            return;
        }

        int passiveTick = hydra.tickCount;
        updateTurnClock();
        for (HydraPartType type : HydraPartType.values()) {
            if (!shouldExist(type)) {
                remove(type);
                continue;
            }

            HydraPartEntity part = ensure(level, type);
            Vec3 local;
            if (type.isBody()) {
                int bodyMotion = combat.multipartBodyMotion();
                int phaseTick = (bodyMotion == GeneratedMultipartHitboxes.BODY_TURN_LEFT_MOTION
                    || bodyMotion == GeneratedMultipartHitboxes.BODY_TURN_RIGHT_MOTION)
                    ? turnAnimationTick : passiveTick;
                local = GeneratedMultipartHitboxes.body(type.segment(), phaseTick, bodyMotion,
                    combat.multipartBodyTick());
            } else if (type.isTail()) {
                local = GeneratedMultipartHitboxes.tail(type.segment(), passiveTick,
                    combat.multipartTailMotion(), combat.multipartTailTick());
            } else {
                local = GeneratedMultipartHitboxes.head(type.head(), type.segment(), passiveTick,
                    combat.multipartHeadMotion(type.head()), combat.multipartHeadTick(type.head()));
            }
            Vec3 world = HydraMath.localToWorld(hydra, local);
            part.setYRot(hydra.getYRot());
            part.setCenter(world);
        }
    }

    private void updateTurnClock() {
        int direction = hydra.getTurnDirection();
        if (direction == 0) {
            lastTurnDirection = 0;
            turnAnimationTick = 0;
            return;
        }
        if (direction != lastTurnDirection) {
            lastTurnDirection = direction;
            turnAnimationTick = 0;
        } else {
            turnAnimationTick++;
        }
    }

    private boolean shouldExist(HydraPartType type) {
        return !type.isHeadPart() || !hydra.isHeadMissing(type.head());
    }

    private HydraPartEntity ensure(ServerLevel level, HydraPartType type) {
        HydraPartEntity current = parts.get(type);
        if (current != null && !current.isRemoved() && current.level() == level) return current;

        HydraPartEntity replacement = new HydraPartEntity(ModEntities.HYDRA_PART, level);
        replacement.configure(hydra, type);
        // Spawn close to the owner so the first tracker packet never exposes (0,0,0).
        replacement.setCenter(hydra.position().add(0, hydra.getBbHeight() * .5, 0));
        level.addFreshEntity(replacement);
        parts.put(type, replacement);

        if (level.getGameTime() - lastRepairLogTick > 5) {
            lastRepairLogTick = level.getGameTime();
            HydraDiagnostics.event("HITBOX", "Hydra #" + hydra.getId() + " spawned/repaired multipart hurtbox "
                + type.debugName() + " entity#" + replacement.getId());
        }
        return replacement;
    }

    public void removeHead(int head) {
        for (HydraPartType type : HydraPartType.values())
            if (type.head() == head) remove(type);
    }

    private void remove(HydraPartType type) {
        HydraPartEntity part = parts.remove(type);
        if (part != null && !part.isRemoved()) part.discard();
    }

    public void removeAll() {
        for (HydraPartEntity part : parts.values())
            if (part != null && !part.isRemoved()) part.discard();
        parts.clear();
    }

    public int activeCount() {
        int count = 0;
        for (HydraPartEntity part : parts.values())
            if (part != null && !part.isRemoved()) count++;
        return count;
    }

    public int expectedCount() {
        int count = 0;
        for (HydraPartType type : HydraPartType.values()) if (shouldExist(type)) count++;
        return count;
    }

    public String debugSnapshot() {
        StringBuilder out = new StringBuilder(4096);
        out.append("R43 x3 multipart hurtboxes scale=").append(HydraScale.MODEL).append(" active=").append(activeCount())
            .append(" expected=").append(expectedCount()).append('\n');
        out.append("BODY: original ob_torso 56x68x135 px, reconstructed as 3 animated longitudinal proxies\n");
        out.append("HEAD/NECK: original helpers ob_neck_{7,5,2}_head_# + ob_head_head_#\n");
        out.append("TAIL: original helpers ob_tail_2..7\n");
        for (Map.Entry<HydraPartType, HydraPartEntity> entry : parts.entrySet()) {
            HydraPartEntity part = entry.getValue();
            if (part != null && !part.isRemoved()) out.append("  - ").append(part.debugPart()).append('\n');
        }
        return out.toString();
    }
}
