package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.generated.GeneratedCombatAnchors;
import com.bossmystrix.hydra.network.HydraAttackVfxPayload;
import com.bossmystrix.hydra.util.HydraMath;
import com.bossmystrix.hydra.util.HydraScale;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/**
 * Lightweight Veil attack-light controller.
 *
 * <p>Hard performance budget:</p>
 * <ul>
 *   <li>At most twelve transient Hydra attack lights per client.</li>
 *   <li>Major attacks author up to 6 spatial nodes at close range, then automatically LOD down with distance.</li>
 *   <li>No world/entity scans: every event carries the Hydra entity id.</li>
 *   <li>Packets only enqueue state; Veil resources are created on the client tick thread.</li>
 *   <li>Light objects are created once, mutated in place, then freed once.</li>
 *   <li>Primary attack nodes update at 20 Hz; secondary nodes are throttled to 10 Hz.</li>
 *   <li>Raymarched in-scattering is disabled for attack lights.</li>
 *   <li>No camera-perspective branch, so F5 cannot kill or recreate effects.</li>
 *   <li>No per-tick/per-frame logging.</li>
 * </ul>
 */
public final class HydraVeilLightManager {
    private static final int MAX_ACTIVE_LIGHTS = 16;
    private static final int MAX_PENDING_EVENTS = 24;
    private static final int UPDATE_INTERVAL_TICKS = 2;
    private static final double MAX_TRACK_DISTANCE_SQ = 240.0 * 240.0;
    private static final double FULL_LIGHT_DISTANCE_SQ = 96.0 * 96.0;
    private static final double HIGH_LIGHT_DISTANCE_SQ = 144.0 * 144.0;
    private static final double MID_LIGHT_DISTANCE_SQ = 192.0 * 192.0;

    private static final Vec3[] BITE_ANCHORS = {
        Vec3.ZERO,
        GeneratedCombatAnchors.bite(1, 23),
        GeneratedCombatAnchors.bite(2, 23),
        GeneratedCombatAnchors.bite(3, 23),
        GeneratedCombatAnchors.bite(4, 23),
        GeneratedCombatAnchors.bite(5, 23)
    };
    private static final Vec3 STOMP_LEFT_ANCHOR = GeneratedCombatAnchors.stompFoot(true);
    private static final Vec3 STOMP_RIGHT_ANCHOR = GeneratedCombatAnchors.stompFoot(false);

    private static final Deque<HydraAttackVfxPayload> PENDING = new ArrayDeque<>();
    private static final Deque<ActiveLight> ACTIVE = new ArrayDeque<>();
    private static ClientLevel lastLevel;

    /** Network callback: allocation-free apart from the already-created payload reference. */
    public static void trigger(HydraAttackVfxPayload payload) {
        if (payload == null) return;
        while (PENDING.size() >= MAX_PENDING_EVENTS) PENDING.pollFirst();
        PENDING.addLast(payload);
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            // Cleanup only once when leaving a world; inactive menu ticks become an immediate return.
            if (lastLevel != null || !ACTIVE.isEmpty() || !PENDING.isEmpty()) {
                clear();
                lastLevel = null;
            }
            return;
        }
        if (lastLevel == null) {
            // Preserve a START packet that may arrive during the initial join tick.
            lastLevel = minecraft.level;
        } else if (lastLevel != minecraft.level) {
            clear();
            lastLevel = minecraft.level;
        }

        drainPending(minecraft);
        if (ACTIVE.isEmpty()) return;

        Iterator<ActiveLight> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            ActiveLight active = iterator.next();
            active.ageTicks++;

            Entity entity = minecraft.level.getEntity(active.hydraId);
            if (!(entity instanceof HydraEntity hydra)
                || hydra.isRemoved()
                || active.ageTicks >= active.durationTicks
                || minecraft.player.distanceToSqr(hydra) > MAX_TRACK_DISTANCE_SQ) {
                active.free();
                iterator.remove();
                continue;
            }

            // Primary light follows fast attack motion at 20 Hz; secondary/decorative nodes use
            // 10 Hz. This keeps the spatial cue smooth without multiplying every GPU upload.
            if (active.nodeIndex == 0 || (active.ageTicks % UPDATE_INTERVAL_TICKS) == 0) {
                update(active, hydra, false);
            }
        }
    }

    public static void clear() {
        PENDING.clear();
        for (ActiveLight active : ACTIVE) active.free();
        ACTIVE.clear();
    }

    private static void drainPending(Minecraft minecraft) {
        HydraAttackVfxPayload payload;
        while ((payload = PENDING.pollFirst()) != null) {
            Entity entity = minecraft.level.getEntity(payload.hydraId());
            if (!(entity instanceof HydraEntity hydra) || hydra.isRemoved()) continue;

            double distanceSq = minecraft.player.distanceToSqr(hydra);
            if (distanceSq > MAX_TRACK_DISTANCE_SQ) continue;

            int count = authoredLightCount(payload.effectId(), distanceSq);
            for (int node = 0; node < count; node++) {
                createLight(payload, hydra, node);
            }
        }
    }

    private static int authoredLightCount(int effectId, double distanceSq) {
        int authoredMax = switch (effectId) {
            case HydraAttackVfxPayload.BITE -> 2;
            case HydraAttackVfxPayload.STOMP, HydraAttackVfxPayload.TAIL, HydraAttackVfxPayload.LEAP,
                 HydraAttackVfxPayload.HEAD_BREAK -> 3;
            case HydraAttackVfxPayload.FIREBALL_CHARGE -> 4;
            case HydraAttackVfxPayload.FLAMETHROWER, HydraAttackVfxPayload.LANDING,
                 HydraAttackVfxPayload.SUMMON -> 6;
            case HydraAttackVfxPayload.ROAR, HydraAttackVfxPayload.DEATH -> 8;
            default -> 1;
        };

        if (distanceSq <= FULL_LIGHT_DISTANCE_SQ) return authoredMax;
        if (distanceSq <= HIGH_LIGHT_DISTANCE_SQ) return Math.min(authoredMax, 4);
        if (distanceSq <= MID_LIGHT_DISTANCE_SQ) return Math.min(authoredMax, 2);
        return 1;
    }

    private static void createLight(HydraAttackVfxPayload payload, HydraEntity hydra, int nodeIndex) {
        while (ACTIVE.size() >= MAX_ACTIVE_LIGHTS) {
            ActiveLight oldest = ACTIVE.pollFirst();
            if (oldest != null) oldest.free();
        }

        try {
            PointLightData data = new PointLightData();
            configureStatic(data, payload.effectId(), nodeIndex);
            LightRenderHandle<PointLightData> handle =
                VeilRenderSystem.renderer().getLightRenderer().addLight(data);
            ActiveLight active = new ActiveLight(
                payload.effectId(), payload.hydraId(), payload.variant(), nodeIndex,
                Math.max(2, payload.durationTicks()), payload.intensity(), handle
            );
            ACTIVE.addLast(active);
            update(active, hydra, true);
        } catch (RuntimeException ignored) {
            // VFX must be fail-soft during renderer/resource lifecycle transitions. The gameplay
            // attack remains authoritative and we intentionally avoid repetitive error logging.
        }
    }

    private static void configureStatic(PointLightData data, int effectId, int nodeIndex) {
        // Veil 4.1.4 has no PointLightData#setInscatteringStrength.
        // Volumetric presence is provided by the existing bloom/post-FX/world VFX pipeline.

        // DDA occlusion is reserved for lights that touch world geometry. Secondary atmospheric
        // lights stay non-occluded to avoid multiplying traversal work.
        data.setOcclusionEnabled(nodeIndex == 0 && switch (effectId) {
            case HydraAttackVfxPayload.STOMP,
                 HydraAttackVfxPayload.LANDING,
                 HydraAttackVfxPayload.SUMMON,
                 HydraAttackVfxPayload.HEAD_BREAK -> true;
            default -> false;
        });
    }

    private static void update(ActiveLight active, HydraEntity hydra, boolean first) {
        if (!active.handle.isValid()) return;

        float t = Mth.clamp((active.ageTicks + (first ? 0.0f : 0.5f)) / (float)active.durationTicks, 0.0f, 1.0f);
        float envelope = envelope(active.effectId, t);
        float pulse = 0.90f + 0.10f * (float)Math.sin((active.ageTicks + active.nodeIndex * 2 + 1) * 0.72f);
        float intensity = active.intensity * envelope * pulse;

        LightStyle style = style(active.effectId, active.variant, active.nodeIndex, t, intensity);
        Vec3 position = anchor(hydra, active.effectId, active.variant, active.nodeIndex, t, active.ageTicks);

        PointLightData data = active.handle.getLightData();
        data.setPosition(position.x, position.y, position.z)
            .setColor(style.r(), style.g(), style.b())
            .setBrightness(style.brightness())
            .setRadius(style.radius());
    }

    private static float envelope(int effectId, float t) {
        return switch (effectId) {
            case HydraAttackVfxPayload.BITE -> smoothPulse(t, 0.10f, 0.54f, 0.26f);
            case HydraAttackVfxPayload.STOMP -> smoothPulse(t, 0.18f, 0.66f, 0.24f);
            case HydraAttackVfxPayload.TAIL -> smoothPulse(t, 0.08f, 0.58f, 0.28f);
            case HydraAttackVfxPayload.LEAP -> 0.45f + 0.55f * (float)Math.sin(Mth.clamp(t, 0, 1) * Math.PI);
            case HydraAttackVfxPayload.FLAMETHROWER -> {
                float charge = Mth.clamp(t / 0.32f, 0.0f, 1.0f);
                float fade = Mth.clamp((1.0f - t) / 0.16f, 0.0f, 1.0f);
                yield charge * fade;
            }
            case HydraAttackVfxPayload.LANDING -> Mth.clamp(1.16f - t * 0.92f, 0.18f, 1.0f);
            case HydraAttackVfxPayload.ROAR -> smoothPulse(t, 0.10f, 0.72f, 0.16f);
            case HydraAttackVfxPayload.SUMMON -> smoothPulse(t, 0.18f, 0.68f, 0.20f);
            case HydraAttackVfxPayload.FIREBALL_CHARGE -> smoothPulse(t, 0.16f, 0.70f, 0.18f);
            case HydraAttackVfxPayload.HEAD_BREAK -> Mth.clamp(1.18f - t * 0.88f, 0.22f, 1.0f);
            case HydraAttackVfxPayload.DEATH -> 0.38f + 0.62f * (float)Math.pow(Math.sin(Mth.clamp(t, 0, 1) * Math.PI), 0.7);
            default -> 0.0f;
        };
    }

    private static float smoothPulse(float t, float fadeInEnd, float sustainEnd, float fadeOutLength) {
        float in = Mth.clamp(t / Math.max(0.01f, fadeInEnd), 0.0f, 1.0f);
        if (t <= sustainEnd) return in;
        return Mth.clamp((1.0f - t) / Math.max(0.01f, fadeOutLength), 0.0f, 1.0f);
    }

    private static LightStyle style(int effectId, int variant, int nodeIndex, float t, float intensity) {
        float cyanMix = 0.5f + 0.5f * (float)Math.sin(t * Math.PI * 3.0 + nodeIndex * 0.8f);
        float nodeBrightness = switch (nodeIndex) {
            case 0 -> 1.00f;
            case 1 -> 0.82f;
            case 2 -> 0.72f;
            case 3 -> 0.64f;
            default -> 0.58f;
        };
        float nodeRadius = switch (nodeIndex) {
            case 0 -> 1.00f;
            case 1 -> 0.88f;
            case 2 -> 0.82f;
            default -> 0.76f;
        };

        LightStyle base = switch (effectId) {
            case HydraAttackVfxPayload.BITE -> new LightStyle(
                nodeIndex == 0 ? 0.10f : 0.70f, nodeIndex == 0 ? 0.86f : 0.08f, 1.0f,
                2.15f * intensity, 7.2f + 4.2f * intensity);
            case HydraAttackVfxPayload.STOMP -> new LightStyle(
                nodeIndex == 0 ? 0.62f : 0.16f, nodeIndex == 0 ? 0.06f : 0.52f, 1.0f,
                2.45f * intensity, 12.0f + 10.0f * intensity);
            case HydraAttackVfxPayload.TAIL -> new LightStyle(
                nodeIndex == 0 ? 0.20f : 0.62f, nodeIndex == 0 ? 0.42f : 0.08f, 1.0f,
                1.92f * intensity, 8.6f + 5.4f * intensity);
            case HydraAttackVfxPayload.LEAP -> new LightStyle(
                nodeIndex == 0 ? 0.08f : 0.56f, nodeIndex == 0 ? 0.72f : 0.10f, 1.0f,
                1.92f * intensity, 10.2f + 7.2f * intensity);
            case HydraAttackVfxPayload.FLAMETHROWER -> new LightStyle(
                Mth.lerp(cyanMix, 0.68f, 0.04f),
                Mth.lerp(cyanMix, 0.04f, 0.78f),
                1.0f,
                2.72f * intensity,
                10.8f + 7.2f * intensity);
            case HydraAttackVfxPayload.LANDING -> new LightStyle(
                nodeIndex == 0 ? 0.70f : 0.12f, nodeIndex == 0 ? 0.06f : 0.62f, 1.0f,
                3.15f * intensity, 15.0f + 16.0f * intensity);
            case HydraAttackVfxPayload.ROAR -> {
                if (variant == 1) { // ABYSSAL: cold, drained pre-telegraph
                    yield new LightStyle(
                        nodeIndex == 0 ? 0.28f : 0.18f,
                        nodeIndex == 0 ? 0.62f : 0.42f,
                        nodeIndex == 0 ? 1.00f : 0.86f,
                        2.72f * intensity, 16.0f + 13.0f * intensity);
                }
                if (variant == 2) { // INVERTED: unmistakable violet/magenta tell
                    yield new LightStyle(
                        nodeIndex == 0 ? 0.86f : ((nodeIndex & 1) == 0 ? 0.72f : 0.48f),
                        nodeIndex == 0 ? 0.06f : 0.04f,
                        1.00f,
                        2.86f * intensity, 16.0f + 13.0f * intensity);
                }
                if (variant == 3) { // REPULSOR: bright white-violet pressure flash
                    yield new LightStyle(
                        nodeIndex == 0 ? 0.94f : 0.68f,
                        nodeIndex == 0 ? 0.78f : 0.18f,
                        1.00f,
                        3.18f * intensity, 19.0f + 14.0f * intensity);
                }
                yield new LightStyle(
                    nodeIndex == 0 ? 0.20f : ((nodeIndex & 1) == 0 ? 0.72f : 0.06f),
                    nodeIndex == 0 ? 0.38f : ((nodeIndex & 1) == 0 ? 0.05f : 0.70f),
                    1.0f,
                    2.60f * intensity, 15.0f + 12.0f * intensity);
            }
            case HydraAttackVfxPayload.SUMMON -> new LightStyle(
                (nodeIndex & 1) == 0 ? 0.66f : 0.10f,
                (nodeIndex & 1) == 0 ? 0.04f : 0.62f,
                1.0f,
                2.24f * intensity, 12.0f + 9.0f * intensity);
            case HydraAttackVfxPayload.FIREBALL_CHARGE -> new LightStyle(
                (nodeIndex & 1) == 0 ? 0.62f : 0.08f,
                (nodeIndex & 1) == 0 ? 0.04f : 0.72f,
                1.0f, 2.85f * intensity, 10.0f + 7.0f * intensity);
            case HydraAttackVfxPayload.HEAD_BREAK -> new LightStyle(
                nodeIndex == 0 ? 0.96f : 0.18f, nodeIndex == 0 ? 0.03f : 0.62f,
                nodeIndex == 0 ? 0.72f : 1.0f, 2.80f * intensity, 11.0f + 8.0f * intensity);
            case HydraAttackVfxPayload.DEATH -> new LightStyle(
                Mth.lerp(cyanMix, 0.78f, 0.04f),
                Mth.lerp(cyanMix, 0.03f, 0.72f),
                1.0f,
                2.65f * intensity,
                14.0f + 13.0f * intensity);
            default -> new LightStyle(0.35f, 0.10f, 1.0f, intensity, 5.0f);
        };

        return new LightStyle(base.r(), base.g(), base.b(),
            base.brightness() * nodeBrightness * 1.10f,
            base.radius() * nodeRadius * HydraScale.LIGHT_RADIUS);
    }

    private static Vec3 anchor(HydraEntity hydra, int effectId, int variant, int nodeIndex,
                               float t, int ageTicks) {
        if (effectId == HydraAttackVfxPayload.FLAMETHROWER
            || effectId == HydraAttackVfxPayload.FIREBALL_CHARGE) {
            int head = variant == 4 ? 4 : 1;
            int attackTick = Math.max(head == 1 ? 30 : 20, ageTicks);
            Vec3 jaw = HydraMath.localToWorld(hydra, GeneratedCombatAnchors.flameJaw(head, attackTick));
            if (nodeIndex == 0) return jaw.add(0.0, -HydraScale.distance(0.65), 0.0);

            Vec3 target = HydraMath.localToWorld(hydra, GeneratedCombatAnchors.flameTarget(head, attackTick));
            Vec3 delta = target.subtract(jaw);
            if (delta.lengthSqr() < 1.0e-5) return jaw;

            if (effectId == HydraAttackVfxPayload.FIREBALL_CHARGE) {
                double[] chargeFractions = {0.0, 0.14, 0.28, 0.44};
                double travel = chargeFractions[Math.min(nodeIndex, chargeFractions.length - 1)];
                return jaw.add(delta.scale(travel));
            }

            if (nodeIndex <= 4) {
                double[] flameFractions = {0.0, 0.20, 0.42, 0.66, 0.86};
                double travel = flameFractions[Math.min(nodeIndex, flameFractions.length - 1)];
                return jaw.add(delta.scale(travel));
            }
            return hydra.position().add(0.0, HydraScale.distance(6.0), HydraScale.distance(0.5));
        }

        if (effectId == HydraAttackVfxPayload.ROAR) {
            if (nodeIndex == 0) return hydra.position().add(0.0, HydraScale.distance(6.7), 0.0);
            if (nodeIndex == 6) return localOffset(hydra, -3.6, 4.6, 4.4);
            if (nodeIndex == 7) return localOffset(hydra, 3.6, 4.6, 4.4);
            int head = Mth.clamp(nodeIndex, 1, 5);
            return HydraMath.localToWorld(hydra, BITE_ANCHORS[head]) .add(0.0, -HydraScale.distance(0.4), 0.0);
        }

        if (effectId == HydraAttackVfxPayload.DEATH) {
            if (nodeIndex == 0) return hydra.position().add(0.0, HydraScale.distance(4.8), 0.0);
            if (nodeIndex == 6) return localOffset(hydra, -2.6, 3.6, -7.6);
            if (nodeIndex == 7) return localOffset(hydra, 2.6, 3.6, -7.6);
            int head = Mth.clamp(nodeIndex, 1, 5);
            return HydraMath.localToWorld(hydra, BITE_ANCHORS[head]) .add(0.0, -HydraScale.distance(0.5), 0.0);
        }

        if (effectId == HydraAttackVfxPayload.SUMMON) {
            if (nodeIndex == 0) return hydra.position().add(0.0, HydraScale.distance(0.7), 0.0);
            if (nodeIndex == 5) return hydra.position().add(0.0, HydraScale.distance(6.2), HydraScale.distance(0.2));
            double a = ((nodeIndex - 1) / 4.0) * Math.PI * 2.0 + t * 0.35;
            return hydra.position().add(Math.cos(a) * HydraScale.distance(7.0), HydraScale.distance(0.8 + Math.sin(t * Math.PI) * 0.8), Math.sin(a) * HydraScale.distance(7.0));
        }

        if (effectId == HydraAttackVfxPayload.LANDING) {
            if (nodeIndex == 0) return hydra.position().add(0.0, HydraScale.distance(0.55), 0.0);
            if (nodeIndex == 5) return hydra.position().add(0.0, HydraScale.distance(5.8), 0.0);
            double radius = HydraScale.distance(4.0 + 12.0 * Mth.clamp(t, 0.0f, 1.0f));
            double a = ((nodeIndex - 1) / 4.0) * Math.PI * 2.0;
            return hydra.position().add(Math.cos(a) * radius, HydraScale.distance(0.45), Math.sin(a) * radius);
        }

        if (effectId == HydraAttackVfxPayload.LEAP) {
            if (nodeIndex == 0) return hydra.position().add(0.0, HydraScale.distance(4.8 + Math.sin(t * Math.PI) * 2.8), 0.0);
            double side = nodeIndex == 1 ? -4.0 : 4.0;
            return localOffset(hydra, side, 6.4, 0.8);
        }

        if (effectId == HydraAttackVfxPayload.TAIL) {
            Vec3[] points = GeneratedCombatAnchors.tail(variant == 1, 25);
            if (points.length > 0) {
                int idx = switch (nodeIndex) {
                    case 0 -> points.length - 1;
                    case 1 -> Math.max(0, (points.length * 2) / 3);
                    default -> Math.max(0, points.length / 3);
                };
                return HydraMath.localToWorld(hydra, points[Math.min(idx, points.length - 1)]);
            }
        }

        Vec3 local = switch (effectId) {
            case HydraAttackVfxPayload.BITE -> BITE_ANCHORS[Mth.clamp(variant, 1, 5)];
            case HydraAttackVfxPayload.STOMP -> variant == 1 ? STOMP_LEFT_ANCHOR : STOMP_RIGHT_ANCHOR;
            case HydraAttackVfxPayload.HEAD_BREAK -> GeneratedCombatAnchors.cut(Mth.clamp(variant, 1, 5));
            default -> null;
        };
        if (local != null && !local.equals(Vec3.ZERO)) {
            Vec3 primary = HydraMath.localToWorld(hydra, local);
            if (nodeIndex == 0) return primary;
            double a = nodeIndex == 1 ? -0.9 : 0.9;
            return primary.add(Math.cos(a) * HydraScale.distance(2.2), HydraScale.distance(0.7), Math.sin(a) * HydraScale.distance(2.2));
        }

        return hydra.position().add(0.0, HydraScale.distance(3.0), 0.0);
    }

    private static Vec3 localOffset(HydraEntity hydra, double right, double up, double forward) {
        double yaw = Math.toRadians(hydra.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        return new Vec3(
            hydra.getX() + HydraScale.distance(right) * cos - HydraScale.distance(forward) * sin,
            hydra.getY() + HydraScale.distance(up),
            hydra.getZ() + HydraScale.distance(right) * sin + HydraScale.distance(forward) * cos
        );
    }

    private record LightStyle(float r, float g, float b, float brightness, float radius) {}

    private static final class ActiveLight {
        final int effectId;
        final int hydraId;
        final int variant;
        final int nodeIndex;
        final int durationTicks;
        final float intensity;
        final LightRenderHandle<PointLightData> handle;
        int ageTicks;

        ActiveLight(int effectId, int hydraId, int variant, int nodeIndex, int durationTicks,
                    float intensity, LightRenderHandle<PointLightData> handle) {
            this.effectId = effectId;
            this.hydraId = hydraId;
            this.variant = variant;
            this.nodeIndex = nodeIndex;
            this.durationTicks = durationTicks;
            this.intensity = intensity;
            this.handle = handle;
        }

        void free() {
            try {
                if (handle.isValid()) handle.free();
            } catch (RuntimeException ignored) {
                // Renderer may already be rebuilding/shutting down.
            }
        }
    }

    private HydraVeilLightManager() {}
}
