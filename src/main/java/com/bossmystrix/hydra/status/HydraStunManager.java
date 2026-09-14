package com.bossmystrix.hydra.status;

import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.network.HydraStunStatePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative mash-to-escape stun used by the 64-block landing shockwave.
 *
 * <p>The server owns the progress counter and the movement lock. The client merely reports one
 * discrete SPACE press at a time and renders the prompt. While stunned, X/Z are pinned to the
 * impact location and horizontal velocity is cancelled, but Y physics is intentionally preserved
 * so the R29 explosion launch still throws the player high into the air.</p>
 */
public final class HydraStunManager {
    public static final int REQUIRED_SPACE_PRESSES = 15;

    private static final Map<UUID, StunState> ACTIVE = new HashMap<>();

    public static void stun(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return;

        StunState existing = ACTIVE.get(player.getUUID());
        if (existing != null) {
            // Do not erase hard-earned mash progress if overlapping waves hit during the same stun.
            existing.lockX = player.getX();
            existing.lockZ = player.getZ();
            existing.dimension = player.level().dimension();
            send(player, existing);
            return;
        }

        StunState state = new StunState(
            player.level().dimension(), player.getX(), player.getZ(), 0, REQUIRED_SPACE_PRESSES, Long.MIN_VALUE);
        ACTIVE.put(player.getUUID(), state);
        send(player, state);
        HydraDiagnostics.event("STUN_START", "Shockwave stunned " + player.getGameProfile().getName()
            + " presses=0/" + state.requiredPresses);
    }

    public static void onMash(ServerPlayer player) {
        if (player == null) return;
        StunState state = ACTIVE.get(player.getUUID());
        if (state == null) return;

        // Accept at most one mash per server tick. The normal client already sends only physical
        // SPACE down-edges; this extra gate prevents a modified client from releasing a stun by
        // dumping 15 packets into the same tick.
        long gameTime = player.level().getGameTime();
        if (state.lastAcceptedMashTick == gameTime) {
            send(player, state);
            return;
        }
        state.lastAcceptedMashTick = gameTime;

        state.presses = Math.min(state.requiredPresses, state.presses + 1);
        if (state.presses >= state.requiredPresses) {
            release(player, state, "escaped");
            return;
        }
        send(player, state);
    }

    public static boolean isStunned(ServerPlayer player) {
        return player != null && ACTIVE.containsKey(player.getUUID());
    }

    public static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, StunState>> iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, StunState> entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            StunState state = entry.getValue();

            if (player == null) {
                iterator.remove();
                continue;
            }
            if (!player.isAlive() || player.isSpectator() || !player.level().dimension().equals(state.dimension)) {
                ServerPlayNetworking.send(player, HydraStunStatePayload.released(state.requiredPresses));
                iterator.remove();
                continue;
            }

            // Keep the violent vertical launch/gravity, but fully reject walking/strafe displacement.
            Vec3 velocity = player.getDeltaMovement();
            player.setSprinting(false);
            player.setPos(state.lockX, player.getY(), state.lockZ);
            // Preserve the shockwave launch and gravity while airborne. Once grounded, positive
            // vertical motion is also rejected so repeatedly jumping cannot substitute for mashing.
            double vertical = player.onGround() ? Math.min(0.0, velocity.y) : velocity.y;
            player.setDeltaMovement(0.0, vertical, 0.0);
            player.hurtMarked = true;
        }
    }

    public static void clearAll(MinecraftServer server) {
        for (Map.Entry<UUID, StunState> entry : ACTIVE.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                ServerPlayNetworking.send(player, HydraStunStatePayload.released(entry.getValue().requiredPresses));
            }
        }
        ACTIVE.clear();
    }

    private static void release(ServerPlayer player, StunState state, String reason) {
        ACTIVE.remove(player.getUUID());
        ServerPlayNetworking.send(player, HydraStunStatePayload.released(state.requiredPresses));
        HydraDiagnostics.event("STUN_END", "Shockwave stun ended for " + player.getGameProfile().getName()
            + " reason=" + reason + " presses=" + state.presses + "/" + state.requiredPresses);
    }

    private static void send(ServerPlayer player, StunState state) {
        ServerPlayNetworking.send(player, HydraStunStatePayload.active(state.presses, state.requiredPresses));
    }

    private static final class StunState {
        ResourceKey<Level> dimension;
        double lockX;
        double lockZ;
        int presses;
        final int requiredPresses;
        long lastAcceptedMashTick;

        StunState(ResourceKey<Level> dimension, double lockX, double lockZ, int presses, int requiredPresses,
                  long lastAcceptedMashTick) {
            this.dimension = dimension;
            this.lockX = lockX;
            this.lockZ = lockZ;
            this.presses = presses;
            this.requiredPresses = requiredPresses;
            this.lastAcceptedMashTick = lastAcceptedMashTick;
        }
    }

    private HydraStunManager() {}
}
