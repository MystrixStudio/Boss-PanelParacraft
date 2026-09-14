package com.bossmystrix.hydra.util;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class HydraMath {
    /**
     * Converts a GeckoLib/Bedrock model-space point into Minecraft world space.
     * Entity models face -Z, while Minecraft yaw 0 faces +Z, so the renderer effectively
     * contributes a 180 degree Y rotation before the entity yaw. Gameplay anchors must match it.
     */
    public static Vec3 localToWorld(Entity e, Vec3 local) {
        Vec3 scaled = HydraScale.local(local);
        double modelX = -scaled.x;
        double modelZ = -scaled.z;
        double rad = Math.toRadians(e.getYRot());
        double cos = Math.cos(rad), sin = Math.sin(rad);
        double x = modelX * cos - modelZ * sin;
        double z = modelX * sin + modelZ * cos;
        return e.position().add(x, scaled.y, z);
    }

    public static float yawTo(Entity from, Entity to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        return (float)(Mth.atan2(-dx, dz) * (180.0 / Math.PI));
    }

    public static float relativeYaw(Entity from, Entity to) {
        return Mth.wrapDegrees(yawTo(from, to) - from.getYRot());
    }

    public static boolean fov(Entity from, Entity to, float angle, float offset) {
        return Math.abs(Mth.wrapDegrees(relativeYaw(from, to) - offset)) <= angle * 0.5f;
    }

    public static Vec3 horizontalAway(Entity source, Entity victim) {
        Vec3 v = victim.position().subtract(source.position());
        Vec3 h = new Vec3(v.x, 0, v.z);
        return h.lengthSqr() < 1.0e-6 ? new Vec3(0,0,1) : h.normalize();
    }

    private HydraMath() {}
}
