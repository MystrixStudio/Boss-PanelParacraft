package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.generated.GeneratedCombatAnchors;
import com.bossmystrix.hydra.util.HydraMath;
import com.bossmystrix.hydra.util.HydraScale;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Persistent Hydra presence rig.
 *
 * <p>Goal: make the whole Hydra silhouette feel dominant instead of only the jaw/ground.
 * The close-range rig covers heads, chest, flanks, hips and tail base with a hard cap so the
 * creature reads as a final boss across almost the entire model.</p>
 */
public final class HydraPresenceLightManager {
    private static final double FULL_DISTANCE_SQ = 96.0 * 96.0;
    private static final double MID_DISTANCE_SQ = 144.0 * 144.0;
    private static final double FAR_DISTANCE_SQ = 192.0 * 192.0;
    private static final int MAX_TOTAL_LIGHTS = 20;
    private static final int UPDATE_INTERVAL_TICKS = 2;

    private static final Map<Integer, Rig> RIGS = new HashMap<>();
    private static ClientLevel lastLevel;
    private static int updateTicker;
    private static int allocatedLights;

    public static void onEntityLoad(HydraEntity hydra) {
        if (hydra == null) return;
        Rig old = RIGS.put(hydra.getId(), new Rig(hydra));
        if (old != null) old.free();
    }

    public static void onEntityUnload(HydraEntity hydra) {
        if (hydra == null) return;
        Rig rig = RIGS.remove(hydra.getId());
        if (rig != null) rig.free();
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            if (lastLevel != null || !RIGS.isEmpty()) clear();
            lastLevel = null;
            return;
        }
        if (lastLevel == null) lastLevel = minecraft.level;
        else if (lastLevel != minecraft.level) {
            clear();
            lastLevel = minecraft.level;
            return;
        }

        if (++updateTicker < UPDATE_INTERVAL_TICKS) return;
        updateTicker = 0;

        RIGS.values().removeIf(rig -> {
            HydraEntity hydra = rig.hydra;
            if (hydra.isRemoved() || hydra.level() != minecraft.level) {
                rig.free();
                return true;
            }
            double distanceSq = minecraft.player.distanceToSqr(hydra);
            int desired = distanceSq <= FULL_DISTANCE_SQ ? 12
                : distanceSq <= MID_DISTANCE_SQ ? 7
                : distanceSq <= FAR_DISTANCE_SQ ? 3 : 0;
            rig.ensureCount(desired);
            rig.update();
            return false;
        });
    }

    public static void clear() {
        for (Rig rig : RIGS.values()) rig.free();
        RIGS.clear();
        allocatedLights = 0;
        updateTicker = 0;
    }

    private static final class Rig {
        final HydraEntity hydra;
        final List<LightRenderHandle<PointLightData>> lights = new ArrayList<>(12);

        Rig(HydraEntity hydra) {
            this.hydra = hydra;
        }

        void ensureCount(int desired) {
            for (int i = lights.size() - 1; i >= 0; i--) {
                LightRenderHandle<PointLightData> handle = lights.get(i);
                if (handle == null || !handle.isValid()) {
                    lights.remove(i);
                    allocatedLights = Math.max(0, allocatedLights - 1);
                }
            }
            while (lights.size() > desired) {
                releaseHandle(lights.remove(lights.size() - 1));
            }
            while (lights.size() < desired && allocatedLights < MAX_TOTAL_LIGHTS) {
                LightRenderHandle<PointLightData> handle = create();
                if (handle == null) break;
                lights.add(handle);
                allocatedLights++;
            }
        }

        void update() {
            if (lights.isEmpty()) return;
            float health = hydra.getMaxHealth() <= 0.0f ? 1.0f : Mth.clamp(hydra.getHealth() / hydra.getMaxHealth(), 0.0f, 1.0f);
            float rage = 1.12f + (1.0f - health) * 0.46f;
            float pulse = 0.95f + 0.09f * (float) Math.sin((hydra.tickCount + hydra.getId()) * (0.17f + (1.0f - health) * 0.08f));

            for (int i = 0; i < lights.size(); i++) {
                LightRenderHandle<PointLightData> handle = lights.get(i);
                if (handle == null || !handle.isValid()) continue;
                Vec3 p = anchor(hydra, i);
                Palette palette = palette(i, health, pulse);
                handle.getLightData()
                    .setPosition(p.x, p.y, p.z)
                    .setColor(palette.r, palette.g, palette.b)
                    .setBrightness(palette.brightness * rage)
                    .setRadius(palette.radius * HydraScale.LIGHT_RADIUS * (0.94f + 0.06f * pulse));
            }
        }

        void free() {
            while (!lights.isEmpty()) releaseHandle(lights.remove(lights.size() - 1));
        }
    }

    private static LightRenderHandle<PointLightData> create() {
        try {
            PointLightData data = new PointLightData()
                .setOcclusionEnabled(false);
            return VeilRenderSystem.renderer().getLightRenderer().addLight(data);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static Vec3 anchor(HydraEntity hydra, int node) {
        // 0: core/chest. 1-5: heads. 6-11: body coverage.
        return switch (node) {
            case 0 -> hydra.position().add(0.0, HydraScale.distance(6.2), HydraScale.distance(1.0));
            case 1, 2, 3, 4, 5 -> {
                int head = node;
                Vec3 local = GeneratedCombatAnchors.bite(head, 23);
                Vec3 world = HydraMath.localToWorld(hydra, local);
                yield world.add(0.0, -HydraScale.distance(0.35), 0.0);
            }
            case 6 -> localOffset(hydra, -4.2, 4.8, 5.8);   // shoulder/front left
            case 7 -> localOffset(hydra,  4.2, 4.8, 5.8);   // shoulder/front right
            case 8 -> localOffset(hydra, -3.6, 3.8, -1.8);  // mid torso left
            case 9 -> localOffset(hydra,  3.6, 3.8, -1.8);  // mid torso right
            case 10 -> localOffset(hydra, -1.8, 3.2, -10.4); // hind/tail base left
            case 11 -> localOffset(hydra,  1.8, 3.2, -10.4); // hind/tail base right
            default -> hydra.position().add(0.0, HydraScale.distance(4.0), 0.0);
        };
    }

    private static Palette palette(int node, float health, float pulse) {
        boolean core = node == 0;
        boolean head = node >= 1 && node <= 5;
        float rageMix = 1.0f - health;

        if (core) {
            return new Palette(0.08f, 0.78f, 1.00f,
                1.85f * pulse,
                22.0f + 4.0f * rageMix);
        }

        if (head) {
            boolean cyan = (node & 1) == 1;
            return cyan
                ? new Palette(0.10f, 0.84f, 1.00f, 1.18f * pulse, 12.6f + 1.8f * rageMix)
                : new Palette(0.78f, 0.08f, 1.00f, 1.04f * pulse, 12.0f + 1.6f * rageMix);
        }

        // Body coverage nodes: keep mostly abyssal cyan with a bit of infected purple so the
        // entire creature reads as lit without becoming a uniform glowing blob.
        boolean cyan = (node & 1) == 0;
        return cyan
            ? new Palette(0.10f, 0.66f, 1.00f, 0.94f * pulse, 11.4f + 1.2f * rageMix)
            : new Palette(0.56f, 0.10f, 1.00f, 0.88f * pulse, 10.8f + 1.0f * rageMix);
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

    private static void releaseHandle(LightRenderHandle<?> handle) {
        try {
            if (handle != null && handle.isValid()) handle.free();
        } catch (RuntimeException ignored) {
        } finally {
            allocatedLights = Math.max(0, allocatedLights - 1);
        }
    }

    private static final class Palette {
        final float r, g, b, brightness, radius;

        private Palette(float r, float g, float b, float brightness, float radius) {
            this.r = r;
            this.g = g;
            this.b = b;
            this.brightness = brightness;
            this.radius = radius;
        }
    }

    private HydraPresenceLightManager() {}
}
