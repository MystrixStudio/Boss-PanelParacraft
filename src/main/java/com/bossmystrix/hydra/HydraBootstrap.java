package com.bossmystrix.hydra;

import com.bossmystrix.hydra.combat.HydraFlameManager;
import com.bossmystrix.hydra.config.HydraServerStatsProfile;
import com.bossmystrix.hydra.combat.HydraBreathFieldManager;
import com.bossmystrix.hydra.control.HydraControlAction;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.debug.HydraDebugCommands;
import com.bossmystrix.hydra.debug.HydraDiagnostics;
import com.bossmystrix.hydra.registry.ModEntities;
import com.bossmystrix.hydra.registry.ModSounds;
import com.bossmystrix.hydra.registry.ModParticles;
import com.bossmystrix.hydra.registry.ModEffects;
import com.bossmystrix.hydra.network.HydraRoarPayload;
import com.bossmystrix.hydra.network.HydraAttackVfxPayload;
import com.bossmystrix.hydra.network.HydraProjectileVfxPayload;
import com.bossmystrix.hydra.network.HydraScreenFxPayload;
import com.bossmystrix.hydra.network.HydraControlActionPayload;
import com.bossmystrix.hydra.network.HydraControlOpenPayload;
import com.bossmystrix.hydra.network.HydraControlStatPayload;
import com.bossmystrix.hydra.network.HydraStunMashPayload;
import com.bossmystrix.hydra.network.HydraStunStatePayload;
import com.bossmystrix.hydra.status.HydraStunManager;
import com.bossmystrix.hydra.status.HydraAbyssalSlamManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;

/** Common bootstrap for the native Fabric Hydra implementation. */
public final class HydraBootstrap {
    public static final String MOD_ID = "bossmystrix";
    public static final String HYDRA_PORT_REVISION = "R49";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static void init() {
        HydraDiagnostics.init();
        ModSounds.init();
        ModParticles.init();
        ModEffects.init();
        ModEntities.init();
        PayloadTypeRegistry.playS2C().register(HydraRoarPayload.TYPE, HydraRoarPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HydraAttackVfxPayload.TYPE, HydraAttackVfxPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HydraProjectileVfxPayload.TYPE, HydraProjectileVfxPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HydraScreenFxPayload.TYPE, HydraScreenFxPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HydraControlOpenPayload.TYPE, HydraControlOpenPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HydraStunStatePayload.TYPE, HydraStunStatePayload.CODEC);
        PayloadTypeRegistry.playC2S().register(HydraControlActionPayload.TYPE, HydraControlActionPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(HydraControlStatPayload.TYPE, HydraControlStatPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(HydraStunMashPayload.TYPE, HydraStunMashPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(HydraControlActionPayload.TYPE, (payload, context) -> {
            var player = context.player();
            if (!player.hasPermissions(2)) {
                HydraDiagnostics.warn("ADMIN_PANEL", "Rejected Hydra panel packet from non-OP "
                    + player.getGameProfile().getName());
                return;
            }

            var entity = player.level().getEntity(payload.hydraId());
            if (!(entity instanceof HydraEntity hydra) || hydra.isRemoved()) {
                HydraDiagnostics.warn("ADMIN_PANEL", "Rejected action for missing Hydra id=" + payload.hydraId()
                    + " from " + player.getGameProfile().getName());
                return;
            }

            HydraControlAction action = HydraControlAction.fromNetworkId(payload.actionId());
            if (action == null) {
                HydraDiagnostics.warn("ADMIN_PANEL", "Rejected unknown action id=" + payload.actionId()
                    + " from " + player.getGameProfile().getName());
                return;
            }

            hydra.handleAdminAction(player, action);
        });
        ServerPlayNetworking.registerGlobalReceiver(HydraControlStatPayload.TYPE, (payload, context) -> {
            var player = context.player();
            if (!player.hasPermissions(2)) return;
            var entity = player.level().getEntity(payload.hydraId());
            if (!(entity instanceof HydraEntity hydra) || hydra.isRemoved()) return;

            float value = payload.value();
            boolean changed = switch (payload.statId()) {
                case HydraControlStatPayload.MAX_HEALTH_HEARTS -> {
                    hydra.setMaxHealthHearts(value, false);
                    yield true;
                }
                case HydraControlStatPayload.CURRENT_HEALTH_HEARTS -> {
                    hydra.setCurrentHealthHearts(value);
                    yield true;
                }
                case HydraControlStatPayload.BASE_DAMAGE_HEARTS -> {
                    hydra.setBaseDamageHearts(value);
                    yield true;
                }
                case HydraControlStatPayload.SUMMON_HEALTH_SCALE -> {
                    hydra.setSummonHealthScale(value);
                    yield true;
                }
                case HydraControlStatPayload.SUMMON_DAMAGE_SCALE -> {
                    hydra.setSummonDamageScale(value);
                    yield true;
                }
                case HydraControlStatPayload.SUMMON_ARMOR_SCALE -> {
                    hydra.setSummonArmorScale(value);
                    yield true;
                }
                case HydraControlStatPayload.ROAR_IMPULSE -> {
                    hydra.setRoarImpulse(value);
                    yield true;
                }
                default -> false;
            };
            if (changed) {
                // CURRENT_HEALTH remains fight-local. Every other ESTADISTICAS field becomes the
                // persistent default for future Hydra spawns in this server world.
                HydraServerStatsProfile.capturePersistentStat(player.serverLevel().getServer(), payload.statId(), hydra);
                HydraDiagnostics.event("ADMIN_STATS", player.getGameProfile().getName()
                    + " -> Hydra #" + hydra.getId() + " stat=" + payload.statId()
                    + " value=" + String.format("%.3f", value));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(HydraStunMashPayload.TYPE, (payload, context) ->
            HydraStunManager.onMash(context.player()));
        HydraDebugCommands.register();
        ServerTickEvents.END_SERVER_TICK.register(HydraFlameManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(HydraBreathFieldManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(HydraStunManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(HydraAbyssalSlamManager::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(HydraDiagnostics::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            HydraStunManager.clearAll(server);
            HydraAbyssalSlamManager.clearAll();
            HydraBreathFieldManager.clearAll();
            HydraServerStatsProfile.clear(server);
            HydraDiagnostics.onServerStopping(server);
        });
        HydraDiagnostics.info("STARTUP", "Hydra port " + HYDRA_PORT_REVISION + " registered: R48 persists operator stats per server world and upgrades high-player-count dragon-orb pressure with x2 visual breath fields.");
    }

    private HydraBootstrap() {}
}
