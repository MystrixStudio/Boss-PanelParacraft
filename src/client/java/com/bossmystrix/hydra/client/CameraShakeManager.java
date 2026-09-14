package com.bossmystrix.hydra.client;

import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.entity.HydraGroundCrackEntity;
import com.bossmystrix.hydra.entity.HydraSeveredHeadEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Client-side reproduction of MythicMobs' recoil mechanic used by the original Hydra pack.
 *
 * The source pack does NOT use a smooth sinusoidal camera shake. It executes four relative
 * recoil operations one tick apart. The recoil amount (r) is 10 for the normal sequence and
 * 20 for the big sequence. Pitch values in the YAML are multiplied by that recoil amount.
 *
 * We intentionally modify the local player's rotation, not only the render Camera. That is
 * closer to MythicMobs' implementation and makes the kick visible in first- and third-person.
 */
public final class CameraShakeManager {
    private static final Map<Integer, Integer> LAST_SERIAL = new HashMap<>();
    private static final Set<Integer> SEEN_GROUND_CRACKS = new HashSet<>();
    private static final Map<Integer, Integer> HEAD_LAND_SERIAL = new HashMap<>();
    private static final List<Recoil> ACTIVE = new ArrayList<>();

    // LR_HYDRA_recoil: r=10; pitch=-.4, +.3, -.2, +.1
    private static final float[] SMALL_PITCH = {-4.0f, 3.0f, -2.0f, 1.0f};
    // LR_HYDRA_recoil_big: r=20; pitch=-.8, +.6, -.4, +.2
    private static final float[] BIG_PITCH = {-16.0f, 12.0f, -8.0f, 4.0f};

    // R22 global spotted-roar pulse. Exactly 20 client ticks = 1.00 s, matching the authored
    // Blockbench interval 1.25s -> 2.25s. Each axis sums to zero to avoid permanent view drift.
    private static final float[] ROAR_PITCH = {
        -7.0f, 7.0f, -6.5f, 6.5f, -6.0f, 6.0f, -5.5f, 5.5f, -5.0f, 5.0f,
        -4.5f, 4.5f, -4.0f, 4.0f, -3.5f, 3.5f, -3.0f, 3.0f, -2.5f, 2.5f
    };
    private static final float[] ROAR_YAW = {
         5.0f,-5.0f,  6.0f,-6.0f,  4.5f,-4.5f,  5.5f,-5.5f,  4.0f,-4.0f,
         4.5f,-4.5f,  3.5f,-3.5f,  3.0f,-3.0f,  2.5f,-2.5f,  2.0f,-2.0f
    };
    private static int roarStep = -1;

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            LAST_SERIAL.clear();
            SEEN_GROUND_CRACKS.clear();
            HEAD_LAND_SERIAL.clear();
            ACTIVE.clear();
            roarStep = -1;
            return;
        }

        // Synced Hydra data is only an event transport. Actual recoil is applied locally below.
        for (HydraEntity hydra : mc.level.getEntitiesOfClass(
            HydraEntity.class,
            mc.player.getBoundingBox().inflate(80.0)
        )) {
            int current = hydra.getShakeSerial();
            Integer previous = LAST_SERIAL.put(hydra.getId(), current);

            // If the Hydra entered tracking after the server already emitted its first recoil,
            // current can already be > 0. Treat that as a real event instead of silently losing it.
            if ((previous == null && current > 0) || (previous != null && current != previous)) {
                ACTIVE.add(new Recoil(
                    hydra.position(),
                    hydra.getShakeRadius(),
                    hydra.getShakePower() >= 0.75f
                ));
            }
        }

        // Ground-crack recoil is centered on each crack entity in the original pack, not on the Hydra.
        // Detecting the newly tracked crack client-side gives us the correct origin without extra packets.
        for (HydraGroundCrackEntity crack : mc.level.getEntitiesOfClass(
            HydraGroundCrackEntity.class,
            mc.player.getBoundingBox().inflate(32.0)
        )) {
            if (SEEN_GROUND_CRACKS.add(crack.getId()))
                ACTIVE.add(new Recoil(crack.position(), 24.0f, false));
        }

        // Detached head: the original runs land + recoil every 10 ticks while ?onground,
        // not only on the first collision. The server increments a synced event serial for every
        // allowed pulse; the client converts each edge into the exact radius-12 recoil sequence.
        for (HydraSeveredHeadEntity head : mc.level.getEntitiesOfClass(
            HydraSeveredHeadEntity.class,
            mc.player.getBoundingBox().inflate(20.0)
        )) {
            int current = head.getLandEventSerial();
            Integer previous = HEAD_LAND_SERIAL.put(head.getId(), current);
            if ((previous == null && current > 0) || (previous != null && current != previous))
                ACTIVE.add(new Recoil(head.position(), 12.0f, false));
        }

        // Remove ids for entities that are no longer present so entity-id reuse is safe.
        LAST_SERIAL.keySet().removeIf(id -> mc.level.getEntity(id) == null);
        SEEN_GROUND_CRACKS.removeIf(id -> mc.level.getEntity(id) == null);
        HEAD_LAND_SERIAL.keySet().removeIf(id -> mc.level.getEntity(id) == null);

        float pitchDelta = 0.0f;
        float yawDelta = 0.0f;
        Vec3 playerPos = mc.player.position();

        Iterator<Recoil> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Recoil recoil = iterator.next();

            if (playerPos.distanceToSqr(recoil.origin) <= recoil.radius * recoil.radius) {
                float[] pitchSequence = recoil.big ? BIG_PITCH : SMALL_PITCH;
                pitchDelta += pitchSequence[recoil.step];

                // The source YAML leaves yaw unspecified. MythicMobs' documented default yaw range
                // is -0.25..0.25, multiplied by recoil amount (10/20), so preserve that lateral kick.
                float recoilAmount = recoil.big ? 20.0f : 10.0f;
                yawDelta += (float)ThreadLocalRandom.current().nextDouble(-0.25, 0.25) * recoilAmount;
            }

            recoil.step++;
            if (recoil.step >= 4) iterator.remove();
        }

        if (roarStep >= 0) {
            pitchDelta += ROAR_PITCH[roarStep];
            yawDelta += ROAR_YAW[roarStep];
            roarStep++;
            if (roarStep >= ROAR_PITCH.length) roarStep = -1;
        }

        if (pitchDelta != 0.0f || yawDelta != 0.0f) {
            mc.player.setXRot(Mth.clamp(mc.player.getXRot() + pitchDelta, -90.0f, 90.0f));
            mc.player.setYRot(mc.player.getYRot() + yawDelta);
        }
    }

    /** Triggered at Blockbench local 1.25s and runs for the full authored 1.00-second roar window. */
    public static void triggerGlobalRoar() {
        roarStep = 0;
    }

    /**
     * Kept for binary/source compatibility with the old CameraMixin. R4 no longer uses it.
     */
    public static float[] sample(Vec3 cameraPos, float partialTick) {
        return new float[]{0.0f, 0.0f};
    }

    private static final class Recoil {
        final Vec3 origin;
        final float radius;
        final boolean big;
        int step;

        Recoil(Vec3 origin, float radius, boolean big) {
            this.origin = origin;
            this.radius = Math.max(0.0f, radius);
            this.big = big;
        }
    }

    private CameraShakeManager() {}
}
