package com.bossmystrix.hydra.combat;

import com.mojang.math.Transformation;
import com.bossmystrix.hydra.HydraBootstrap;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.util.HydraScale;
import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.mixin.DisplayAccessor;
import com.bossmystrix.hydra.mixin.TextDisplayAccessor;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Recreates the MythicMobs TextDisplay projectile: 10 bitmap frames, two ticks per frame. */
public final class HydraFlameManager {
    private static final String[] GLYPHS = {"⛿","⛾","⛽","⛼","⛻","⛺","⛹","⛸","🁉","🁊"};
    private static final Style FLAME_STYLE = Style.EMPTY.withFont(HydraBootstrap.id("flamethrower"));
    private static final Map<UUID, Flame> FLAMES = new HashMap<>();

    public static void spawn(ServerLevel level, HydraEntity owner, Vec3 origin, Vec3 direction, double speed, double sideOffset) {
        Vec3 dir = direction.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        Vec3 pos = origin.add(side.scale(sideOffset));

        Display.TextDisplay display = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        display.setPos(pos.x, pos.y, pos.z);
        display.setNoGravity(true);
        display.addTag("bossmystrix_hydra_flame");

        ((DisplayAccessor)(Object)display).hydra$setBillboard(Display.BillboardConstraints.CENTER);
        ((DisplayAccessor)(Object)display).hydra$setBrightness(new Brightness(15, 15));
        ((DisplayAccessor)(Object)display).hydra$setViewRange(2.0f);
        ((DisplayAccessor)(Object)display).hydra$setShadowRadius(0f);
        ((DisplayAccessor)(Object)display).hydra$setShadowStrength(0f);
        ((DisplayAccessor)(Object)display).hydra$setTeleportDuration(1);
        ((TextDisplayAccessor)(Object)display).hydra$setBackgroundColor(0);
        ((TextDisplayAccessor)(Object)display).hydra$setTextOpacity((byte)-1);
        ((TextDisplayAccessor)(Object)display).hydra$setFlags((byte)0);
        setFrame(display, 0);
        Vector3f jitter = new Vector3f(
            (level.random.nextFloat() * .30f) - .15f,
            (level.random.nextFloat() * .30f) - .15f,
            (level.random.nextFloat() * .30f) - .15f
        );
        applyTransform(display, jitter, 0f);

        if (level.addFreshEntity(display)) {
            FLAMES.put(display.getUUID(), new Flame(level.dimension(), display.getUUID(), owner.getUUID(), dir.scale(speed), jitter));
        }
    }

    public static void tick(MinecraftServer server) {
        long started = System.nanoTime();
        for (Flame flame : new ArrayList<>(FLAMES.values())) {
            ServerLevel level = server.getLevel(flame.dimension);
            if (level == null) {
                FLAMES.remove(flame.displayId);
                continue;
            }

            Entity raw = level.getEntity(flame.displayId);
            if (!(raw instanceof Display.TextDisplay display)) {
                FLAMES.remove(flame.displayId);
                continue;
            }

            Entity ownerRaw = level.getEntity(flame.ownerId);
            HydraEntity owner = ownerRaw instanceof HydraEntity h ? h : null;
            if (owner == null || !owner.isAlive()) {
                display.discard();
                FLAMES.remove(flame.displayId);
                continue;
            }

            try {
                tickOne(level, owner, display, flame);
            } catch (Exception ex) {
                display.discard();
                FLAMES.remove(flame.displayId);
                HydraDiagnostics.error("FLAME_TICK", "Flamethrower projectile tick failed; projectile was removed.", ex, owner);
            }
        }
        HydraDiagnostics.performance("HydraFlameManager.tick(active=" + FLAMES.size() + ")", System.nanoTime() - started, null);
    }

    private static void tickOne(ServerLevel level, HydraEntity owner, Display.TextDisplay display, Flame flame) {
        flame.age++;
        if (flame.age >= 20) {
            display.discard();
            FLAMES.remove(flame.displayId);
            return;
        }

        Vec3 start = display.position();
        Vec3 end = start.add(flame.velocity);
        var blockHit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        if (blockHit.getType() != HitResult.Type.MISS) {
            // R31: flamethrower packets must never ricochet or visually render through terrain.
            // The previous implementation reflected the velocity at the collision plane, which
            // could move the oversized TextDisplay to the far side of thin walls/corners. Stop the
            // packet at the first solid collider instead, exactly like a blocked projectile.
            Vec3 impact = blockHit.getLocation();
            level.sendParticles(ParticleTypes.SMOKE,
                impact.x, impact.y, impact.z, 6, 0.12, 0.12, 0.12, 0.015);
            level.sendParticles(ParticleTypes.FLAME,
                impact.x, impact.y, impact.z, 3, 0.08, 0.08, 0.08, 0.01);
            HydraDiagnostics.event("FLAME_BLOCKED", "Hydra #" + owner.getId()
                + " flame stopped by block at " + blockHit.getBlockPos());
            display.discard();
            FLAMES.remove(flame.displayId);
            return;
        }

        AABB sweep = new AABB(start, end).inflate(HydraScale.distance(1.0));
        List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, sweep,
            e -> e.isAlive() && e != owner && !e.isAlliedTo(owner) && !HydraFriendlyFire.isOwnedSummon(e, owner));
        if (!victims.isEmpty()) {
            LivingEntity victim = victims.getFirst();
            victim.hurt(level.damageSources().mobAttack(owner), owner.scaleDamage(1.0f));
            victim.setRemainingFireTicks(Math.max(victim.getRemainingFireTicks(), 60));
            HydraDiagnostics.event("FLAME_HIT", "Hydra #" + owner.getId() + " flame hit "
                + victim.getName().getString() + "#" + victim.getId() + " age=" + flame.age);
            display.discard();
            FLAMES.remove(flame.displayId);
            return;
        }

        display.setPos(end.x, end.y, end.z);
        setFrame(display, Math.min(9, flame.age / 2));
        // Source ModelEngine skill uses action=add every tick: preserve cumulative random rotation.
        flame.rotationDegrees += randomRotationStep(level);
        applyTransform(display, flame.jitter, flame.rotationDegrees);
        flame.velocity = flame.velocity.scale(0.98).add(0, -0.02, 0);
    }

    private static void setFrame(Display.TextDisplay display, int frame) {
        ((TextDisplayAccessor)(Object)display).hydra$setText(Component.literal(GLYPHS[frame]).setStyle(FLAME_STYLE));
    }

    private static float randomRotationStep(ServerLevel level) {
        return 25f + level.random.nextFloat() * 20f;
    }

    private static void applyTransform(Display.TextDisplay display, Vector3f translation, float degrees) {
        Quaternionf rightRotation = new Quaternionf().rotationZ((float)Math.toRadians(degrees));
        Transformation transformation = new Transformation(
            new Vector3f(translation),
            new Quaternionf(),
            new Vector3f(8f * HydraScale.MODEL, 8f * HydraScale.MODEL, 8f * HydraScale.MODEL),
            rightRotation
        );
        ((DisplayAccessor)(Object)display).hydra$setTransformation(transformation);
    }

    private static final class Flame {
        final ResourceKey<Level> dimension;
        final UUID displayId;
        final UUID ownerId;
        Vec3 velocity;
        final Vector3f jitter;
        int age;
        float rotationDegrees;
        Flame(ResourceKey<Level> dimension, UUID displayId, UUID ownerId, Vec3 velocity, Vector3f jitter) {
            this.dimension = dimension;
            this.displayId = displayId;
            this.ownerId = ownerId;
            this.velocity = velocity;
            this.jitter = new Vector3f(jitter);
        }
    }

    public static int activeCount() { return FLAMES.size(); }

    private HydraFlameManager() {}
}
