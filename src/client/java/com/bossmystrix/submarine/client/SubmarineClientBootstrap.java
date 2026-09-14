package com.bossmystrix.submarine.client;

import com.bossmystrix.submarine.client.render.SubmarineRenderer;
import com.bossmystrix.submarine.client.screen.SubmarineStorageScreen;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import com.bossmystrix.submarine.network.SubmarineControlPayload;
import com.bossmystrix.submarine.network.SubmarineStorageOpenPayload;
import com.bossmystrix.submarine.registry.SubmarineEntities;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/** Client-only rendering and input bridge for the independent transport entity. */
public final class SubmarineClientBootstrap {
    public static void init() {
        EntityRendererRegistry.register(SubmarineEntities.SUBMARINE, SubmarineRenderer::new);
        EntityRendererRegistry.register(SubmarineEntities.SUBMARINE_CAPSULE_PROJECTILE,
            context -> new ThrownItemRenderer<>(context, 1.0f, true));

        // Entity-synchronized Veil lighting: every client that tracks a submarine creates the
        // same local light rig. No per-tick S2C lighting packets are required.
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof SubmarineEntity submarine) SubmarineVeilLightManager.onEntityLoad(submarine);
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof SubmarineEntity submarine) SubmarineVeilLightManager.onEntityUnload(submarine);
        });

        ClientPlayNetworking.registerGlobalReceiver(SubmarineStorageOpenPayload.TYPE, (payload, context) ->
            context.client().setScreen(new SubmarineStorageScreen(payload.submarineId())));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            sendRiderControls(client);
            SubmarineVeilLightManager.tick(client);
        });
    }

    private static void sendRiderControls(Minecraft client) {
        if (client.player == null || !(client.player.getVehicle() instanceof SubmarineEntity submarine)) return;
        /*
         * Read the physical W/S/A/D state directly. While riding a custom non-LivingEntity,
         * vanilla can transform/suppress LocalPlayer.input before a Fabric tick callback.
         * ModelEngine's meta controller is driven by the rider's directional input itself,
         * so deriving the signed front/side values from the actual keys is both deterministic
         * and faithful to skill.meg:front / skill.meg:side.
         */
        float forward = (client.options.keyUp.isDown() ? 1.0f : 0.0f)
            - (client.options.keyDown.isDown() ? 1.0f : 0.0f);
        float turn = (client.options.keyLeft.isDown() ? 1.0f : 0.0f)
            - (client.options.keyRight.isDown() ? 1.0f : 0.0f);
        boolean jump = client.options.keyJump.isDown();

        /*
         * The source uses a custom sneak metaskill and waits 7 ticks before dismountmodel.
         * Vanilla would otherwise dismount immediately as soon as Shift reaches LocalPlayer's
         * ride tick. Capture the physical key for our packet, then consume it for this vehicle.
         */
        boolean sneak = client.options.keyShift.isDown();
        if (sneak) client.options.keyShift.setDown(false);

        ClientPlayNetworking.send(SubmarineControlPayload.of(
            submarine.getId(),
            forward,
            turn,
            jump,
            sneak,
            client.player.getXRot()
        ));
    }

    private SubmarineClientBootstrap() {}
}
