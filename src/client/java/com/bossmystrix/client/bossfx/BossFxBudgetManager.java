package com.bossmystrix.client.bossfx;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Centralized GPU budget. It deliberately prioritizes nearby, high-impact effects instead of
 * letting every boss manager allocate lights independently until the renderer is saturated.
 */
public final class BossFxBudgetManager {
    private static BossVisualQuality quality = BossVisualQuality.fromProperty();
    private static int activeLights;

    public static BossVisualQuality quality() {
        return quality;
    }

    public static void setQuality(BossVisualQuality next) {
        if (next != null) quality = next;
    }

    public static int activeLights() {
        return activeLights;
    }

    public static boolean visible(Minecraft mc, Vec3 position, boolean major) {
        if (mc == null || mc.player == null || position == null) return false;
        double max = quality.maxDistance * (major ? 1.25 : 1.0);
        return mc.player.position().distanceToSqr(position) <= max * max;
    }

    public static int recommendedSamples(double distance, boolean major) {
        int base = switch (quality.lightDetail) {
            case 0 -> 1;
            case 1 -> major ? 3 : 2;
            case 2 -> major ? 5 : 3;
            default -> major ? 8 : 5;
        };
        if (distance > 180.0) return 1;
        if (distance > 120.0) return Math.min(base, 2);
        if (distance > 72.0) return Math.min(base, 3);
        return base;
    }

    public static boolean reserveLight() {
        if (activeLights >= quality.maxLights) return false;
        activeLights++;
        return true;
    }

    public static void releaseLight() {
        if (activeLights > 0) activeLights--;
    }

    public static void reset() {
        activeLights = 0;
    }

    private BossFxBudgetManager() {}
}
