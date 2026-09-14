package com.bossmystrix.hydra.util;

import net.minecraft.world.phys.Vec3;

/** Central scale contract for the giant Hydra. */
public final class HydraScale {
    /** Visual/model, authored anchors and multipart hurtboxes are all scaled uniformly. */
    public static final float MODEL = 3.0f;
    public static final double WORLD = 3.0;

    /** Veil light radius follows the visual size so the full silhouette remains illuminated. */
    public static final float LIGHT_RADIUS = 3.0f;

    public static Vec3 local(Vec3 value) {
        return value.scale(WORLD);
    }

    public static double distance(double value) {
        return value * WORLD;
    }

    public static float distance(float value) {
        return value * MODEL;
    }

    private HydraScale() {}
}
