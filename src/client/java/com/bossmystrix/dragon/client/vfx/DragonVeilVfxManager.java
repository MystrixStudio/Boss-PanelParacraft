package com.bossmystrix.dragon.client.vfx;

import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.network.DragonAttackVfxPayload;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * R56 Veil light rig for Dragon bosses.
 *
 * <p>Crystal ground techniques no longer use a single point light glued to the entity. Heavy
 * footfalls, sprint and impacts allocate a tiny capped cluster (body + ground satellites) so the
 * arena actually flashes under the x2 boss. Everything is event-driven and strictly bounded.</p>
 */
public final class DragonVeilVfxManager {
    private static final int MAX_ACTIVE_GROUPS = 8;
    private static final int MAX_PENDING = 20;
    private static final double MAX_DISTANCE_SQ = 208.0 * 208.0;
    private static final Deque<DragonAttackVfxPayload> PENDING = new ArrayDeque<>();
    private static final Deque<ActiveLight> ACTIVE = new ArrayDeque<>();
    private static ClientLevel lastLevel;

    public static void trigger(DragonAttackVfxPayload payload) {
        if (payload == null) return;
        while (PENDING.size() >= MAX_PENDING) PENDING.pollFirst();
        PENDING.addLast(payload);
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            if (lastLevel != null || !ACTIVE.isEmpty() || !PENDING.isEmpty()) clear();
            lastLevel = null;
            return;
        }
        if (lastLevel == null) lastLevel = minecraft.level;
        else if (lastLevel != minecraft.level) {
            clear();
            lastLevel = minecraft.level;
        }

        DragonAttackVfxPayload payload;
        while ((payload = PENDING.pollFirst()) != null) create(minecraft, payload);

        Iterator<ActiveLight> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            ActiveLight active = iterator.next();
            active.age++;
            Entity entity = minecraft.level.getEntity(active.dragonId);
            if (!(entity instanceof AbstractDragonBossEntity dragon) || dragon.isRemoved()
                || active.age >= active.duration || minecraft.player.distanceToSqr(dragon) > MAX_DISTANCE_SQ) {
                active.free();
                iterator.remove();
                continue;
            }
            update(active, dragon);
        }
    }

    public static void clear() {
        PENDING.clear();
        for (ActiveLight light : ACTIVE) light.free();
        ACTIVE.clear();
    }

    private static void create(Minecraft minecraft, DragonAttackVfxPayload payload) {
        Entity entity = minecraft.level.getEntity(payload.dragonId());
        if (!(entity instanceof AbstractDragonBossEntity dragon) || dragon.isRemoved()) return;
        if (minecraft.player.distanceToSqr(dragon) > MAX_DISTANCE_SQ) return;
        while (ACTIVE.size() >= MAX_ACTIVE_GROUPS) {
            ActiveLight oldest = ACTIVE.pollFirst();
            if (oldest != null) oldest.free();
        }
        try {
            int count = lightCount(payload.effectId());
            List<LightRenderHandle<PointLightData>> handles = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                PointLightData data = new PointLightData();
                // Veil 4.1.4: in-scattering is not exposed on PointLightData.
                data.setOcclusionEnabled(false);
                handles.add(VeilRenderSystem.renderer().getLightRenderer().addLight(data));
            }
            ActiveLight light = new ActiveLight(payload.dragonId(), payload.dragonKind(), payload.effectId(),
                payload.durationTicks(), payload.intensity(), handles);
            ACTIVE.addLast(light);
            update(light, dragon);
        } catch (RuntimeException ignored) {
            // Enhancement only: a renderer rebuild may invalidate handles for one frame.
        }
    }

    private static int lightCount(int effect) {
        return switch (effect) {
            case DragonAttackVfxPayload.GROUND_SPRINT,
                 DragonAttackVfxPayload.FOOTSTEP_SPRINT,
                 DragonAttackVfxPayload.STOMP_BURST,
                 DragonAttackVfxPayload.CHARGE_CONTACT -> 3;
            case DragonAttackVfxPayload.DIVE_IMPACT,
                 DragonAttackVfxPayload.BARRAGE_CHARGE,
                 DragonAttackVfxPayload.BARRAGE_VOLLEY,
                 DragonAttackVfxPayload.REPULSION,
                 DragonAttackVfxPayload.METEOR_AFTERSHOCK,
                 DragonAttackVfxPayload.MEGA_STOMP,
                 DragonAttackVfxPayload.METEOR_STORM,
                 DragonAttackVfxPayload.CROSSFIRE,
                 DragonAttackVfxPayload.CARPET_BOMB,
                 DragonAttackVfxPayload.CRYSTAL_NOVA,
                 DragonAttackVfxPayload.SPIRAL_STORM,
                 DragonAttackVfxPayload.SKYFALL_BARRAGE,
                 DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                 DragonAttackVfxPayload.SECTOR_COLLAPSE,
                 DragonAttackVfxPayload.CLOSING_RING,
                 DragonAttackVfxPayload.FAULT_LINES,
                 DragonAttackVfxPayload.ROTATING_CROSS,
                 DragonAttackVfxPayload.MOVING_WALL,
                 DragonAttackVfxPayload.GRID_EXECUTION,
                 DragonAttackVfxPayload.CRYSTAL_MINES,
                 DragonAttackVfxPayload.CATACLYSM -> 4;
            case DragonAttackVfxPayload.HUNTER_BURST -> 2;
            case DragonAttackVfxPayload.GROUND_WALK,
                 DragonAttackVfxPayload.FOOTSTEP_WALK -> 2;
            default -> 1;
        };
    }

    private static void update(ActiveLight active, AbstractDragonBossEntity dragon) {
        float t = Mth.clamp(active.age / (float)Math.max(1, active.duration), 0.0f, 1.0f);
        float envelope = (float)Math.sin(Math.PI * Math.min(1.0f, t));
        if (active.effect == DragonAttackVfxPayload.BREATH) envelope = Math.min(1.0f, t * 5.0f) * (1.0f - t * 0.35f);
        if (active.effect == DragonAttackVfxPayload.STOMP_BURST || active.effect == DragonAttackVfxPayload.CHARGE_CONTACT
            || active.effect == DragonAttackVfxPayload.DIVE_IMPACT
            || active.effect == DragonAttackVfxPayload.BARRAGE_VOLLEY
            || active.effect == DragonAttackVfxPayload.REPULSION
            || active.effect == DragonAttackVfxPayload.METEOR_AFTERSHOCK
            || active.effect == DragonAttackVfxPayload.MEGA_STOMP
            || active.effect == DragonAttackVfxPayload.METEOR_STORM
            || active.effect == DragonAttackVfxPayload.CROSSFIRE
            || active.effect == DragonAttackVfxPayload.CARPET_BOMB
            || active.effect == DragonAttackVfxPayload.HUNTER_BURST
            || active.effect == DragonAttackVfxPayload.CRYSTAL_NOVA
            || active.effect == DragonAttackVfxPayload.SPIRAL_STORM
            || active.effect == DragonAttackVfxPayload.SKYFALL_BARRAGE
            || active.effect == DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE
            || active.effect == DragonAttackVfxPayload.SECTOR_COLLAPSE
            || active.effect == DragonAttackVfxPayload.CLOSING_RING
            || active.effect == DragonAttackVfxPayload.FAULT_LINES
            || active.effect == DragonAttackVfxPayload.ROTATING_CROSS
            || active.effect == DragonAttackVfxPayload.MOVING_WALL
            || active.effect == DragonAttackVfxPayload.GRID_EXECUTION
            || active.effect == DragonAttackVfxPayload.CRYSTAL_MINES
            || active.effect == DragonAttackVfxPayload.CATACLYSM) {
            envelope = Mth.clamp(1.16f - t * 0.92f, 0.16f, 1.16f);
        }
        float pulse = 0.84f + 0.16f * (float)Math.sin((active.age + 1) * 0.82f);
        float power = active.intensity * Math.max(0.13f, envelope) * pulse;

        float r, g, b;
        if (active.kind == 1) {
            r = 0.30f; g = 0.68f; b = 1.0f;
        } else {
            r = 0.72f; g = 0.22f; b = 1.0f;
        }

        float radius = switch (active.effect) {
            case DragonAttackVfxPayload.WAKE -> 15.0f;
            case DragonAttackVfxPayload.BREATH -> 11.0f;
            case DragonAttackVfxPayload.PROJECTILE -> 10.0f;
            case DragonAttackVfxPayload.BITE -> 7.5f;
            case DragonAttackVfxPayload.SPECIAL -> 16.0f;
            case DragonAttackVfxPayload.DIVE -> 20.0f;
            case DragonAttackVfxPayload.GROUND_WALK -> 11.0f;
            case DragonAttackVfxPayload.GROUND_SPRINT -> 17.0f;
            case DragonAttackVfxPayload.DIVE_IMPACT -> 28.0f;
            case DragonAttackVfxPayload.FOOTSTEP_WALK -> 9.0f;
            case DragonAttackVfxPayload.FOOTSTEP_SPRINT -> 14.0f;
            case DragonAttackVfxPayload.STOMP_BURST -> 22.0f;
            case DragonAttackVfxPayload.CHARGE_CONTACT -> 24.0f;
            case DragonAttackVfxPayload.BARRAGE_CHARGE -> 25.0f;
            case DragonAttackVfxPayload.BARRAGE_VOLLEY -> 30.0f;
            case DragonAttackVfxPayload.REPULSION -> 27.0f;
            case DragonAttackVfxPayload.METEOR_AFTERSHOCK -> 31.0f;
            case DragonAttackVfxPayload.MEGA_STOMP -> 26.0f;
            case DragonAttackVfxPayload.METEOR_STORM -> 34.0f;
            case DragonAttackVfxPayload.CROSSFIRE -> 29.0f;
            case DragonAttackVfxPayload.CARPET_BOMB -> 30.0f;
            case DragonAttackVfxPayload.HUNTER_BURST -> 18.0f;
            case DragonAttackVfxPayload.CRYSTAL_NOVA -> 33.0f;
            case DragonAttackVfxPayload.SPIRAL_STORM -> 32.0f;
            case DragonAttackVfxPayload.SKYFALL_BARRAGE, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                 DragonAttackVfxPayload.SECTOR_COLLAPSE, DragonAttackVfxPayload.CLOSING_RING,
                 DragonAttackVfxPayload.FAULT_LINES, DragonAttackVfxPayload.ROTATING_CROSS,
                 DragonAttackVfxPayload.MOVING_WALL, DragonAttackVfxPayload.GRID_EXECUTION,
                 DragonAttackVfxPayload.CRYSTAL_MINES -> 36.0f;
            case DragonAttackVfxPayload.CATACLYSM -> 44.0f;
            default -> 8.0f;
        };
        float brightness = switch (active.effect) {
            case DragonAttackVfxPayload.DIVE_IMPACT -> 7.4f;
            case DragonAttackVfxPayload.STOMP_BURST -> 5.3f;
            case DragonAttackVfxPayload.CHARGE_CONTACT -> 6.2f;
            case DragonAttackVfxPayload.GROUND_SPRINT -> 3.8f;
            case DragonAttackVfxPayload.FOOTSTEP_SPRINT -> 4.4f;
            case DragonAttackVfxPayload.GROUND_WALK -> 2.1f;
            case DragonAttackVfxPayload.FOOTSTEP_WALK -> 2.8f;
            case DragonAttackVfxPayload.SPECIAL, DragonAttackVfxPayload.DIVE -> 3.2f;
            case DragonAttackVfxPayload.BREATH -> 2.6f;
            case DragonAttackVfxPayload.PROJECTILE -> 2.9f;
            case DragonAttackVfxPayload.BARRAGE_CHARGE -> 4.1f;
            case DragonAttackVfxPayload.BARRAGE_VOLLEY -> 6.0f;
            case DragonAttackVfxPayload.REPULSION -> 6.6f;
            case DragonAttackVfxPayload.METEOR_AFTERSHOCK -> 6.8f;
            case DragonAttackVfxPayload.MEGA_STOMP -> 6.1f;
            case DragonAttackVfxPayload.METEOR_STORM -> 6.6f;
            case DragonAttackVfxPayload.CROSSFIRE -> 5.8f;
            case DragonAttackVfxPayload.CARPET_BOMB -> 5.6f;
            case DragonAttackVfxPayload.HUNTER_BURST -> 4.8f;
            case DragonAttackVfxPayload.CRYSTAL_NOVA -> 7.1f;
            case DragonAttackVfxPayload.SPIRAL_STORM -> 6.3f;
            case DragonAttackVfxPayload.SKYFALL_BARRAGE, DragonAttackVfxPayload.SAFE_ZONE_COLLAPSE,
                 DragonAttackVfxPayload.SECTOR_COLLAPSE, DragonAttackVfxPayload.CLOSING_RING,
                 DragonAttackVfxPayload.FAULT_LINES, DragonAttackVfxPayload.ROTATING_CROSS,
                 DragonAttackVfxPayload.MOVING_WALL, DragonAttackVfxPayload.GRID_EXECUTION,
                 DragonAttackVfxPayload.CRYSTAL_MINES -> 6.8f;
            case DragonAttackVfxPayload.CATACLYSM -> 8.4f;
            default -> 2.0f;
        } * power;

        Vec3 forward = dragon.getLookAngle().multiply(1.0, 0.0, 1.0);
        if (forward.lengthSqr() < 1.0e-5) forward = new Vec3(0.0, 0.0, 1.0);
        else forward = forward.normalize();
        Vec3 lateral = new Vec3(-forward.z, 0.0, forward.x);
        boolean groundFx = active.effect == DragonAttackVfxPayload.GROUND_WALK
            || active.effect == DragonAttackVfxPayload.GROUND_SPRINT
            || active.effect == DragonAttackVfxPayload.FOOTSTEP_WALK
            || active.effect == DragonAttackVfxPayload.FOOTSTEP_SPRINT
            || active.effect == DragonAttackVfxPayload.STOMP_BURST
            || active.effect == DragonAttackVfxPayload.CHARGE_CONTACT
            || active.effect == DragonAttackVfxPayload.DIVE_IMPACT
            || active.effect == DragonAttackVfxPayload.REPULSION
            || active.effect == DragonAttackVfxPayload.METEOR_AFTERSHOCK
            || active.effect == DragonAttackVfxPayload.MEGA_STOMP
            || active.effect == DragonAttackVfxPayload.CRYSTAL_NOVA;
        Vec3 base = groundFx
            ? dragon.position().add(0.0, 0.45, 0.0)
            : dragon.position().add(0.0, dragon.getBbHeight() * 0.62, 0.0);

        int count = active.handles.size();
        for (int i = 0; i < count; i++) {
            LightRenderHandle<PointLightData> handle = active.handles.get(i);
            if (!handle.isValid()) continue;
            Vec3 pos = base;
            if (count == 2 && i == 1) {
                pos = base.add(forward.scale(dragon.getBbWidth() * 0.34));
            } else if (count == 3 && i > 0) {
                double side = i == 1 ? -1.0 : 1.0;
                pos = base.add(forward.scale(dragon.getBbWidth() * 0.22))
                    .add(lateral.scale(side * dragon.getBbWidth() * 0.30));
            } else if (count == 4 && i > 0) {
                double angle = (Math.PI * 2.0 * (i - 1) / 3.0) + active.age * 0.09;
                pos = base.add(Math.cos(angle) * 5.0, 0.22, Math.sin(angle) * 5.0);
            }
            float satellite = i == 0 ? 1.0f : 0.70f;
            PointLightData data = handle.getLightData();
            data.setPosition(pos.x, pos.y, pos.z)
                .setColor(r, g, b)
                .setBrightness(brightness * satellite)
                .setRadius(radius * satellite * (0.78f + 0.30f * power));
        }
    }

    private static final class ActiveLight {
        final int dragonId;
        final int kind;
        final int effect;
        final int duration;
        final float intensity;
        final List<LightRenderHandle<PointLightData>> handles;
        int age;

        ActiveLight(int dragonId, int kind, int effect, int duration, float intensity,
                    List<LightRenderHandle<PointLightData>> handles) {
            this.dragonId = dragonId;
            this.kind = kind;
            this.effect = effect;
            this.duration = duration;
            this.intensity = intensity;
            this.handles = handles;
        }

        void free() {
            for (LightRenderHandle<PointLightData> handle : handles) {
                if (handle.isValid()) handle.free();
            }
        }
    }

    private DragonVeilVfxManager() {}
}
