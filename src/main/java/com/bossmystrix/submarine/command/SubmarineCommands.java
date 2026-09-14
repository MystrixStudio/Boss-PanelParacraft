package com.bossmystrix.submarine.command;

import com.bossmystrix.submarine.config.SubmarineSpeedConfigManager;
import com.bossmystrix.submarine.entity.SubmarineEntity;
import com.bossmystrix.submarine.ui.SubmarineMessages;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Administrative submarine recovery and global movement tuning. OP level 2+ only. */
public final class SubmarineCommands {
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("submarino")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("limpiar").executes(ctx -> clearAll(ctx.getSource())))
                .then(Commands.literal("uso")
                    .executes(ctx -> showUsage(ctx.getSource()))
                    .then(Commands.literal("estado").executes(ctx -> showUsage(ctx.getSource())))
                    .then(Commands.literal("activar").executes(ctx -> setUsage(ctx.getSource(), true)))
                    .then(Commands.literal("desactivar").executes(ctx -> setUsage(ctx.getSource(), false))))
                .then(Commands.literal("activar").executes(ctx -> setUsage(ctx.getSource(), true)))
                .then(Commands.literal("desactivar").executes(ctx -> setUsage(ctx.getSource(), false)))
                .then(Commands.literal("velocidad")
                    .executes(ctx -> showSpeed(ctx.getSource()))
                    // Fast path for OPs: /submarino velocidad 0.10 sets global horizontal speed.
                    .then(Commands.argument("valor", DoubleArgumentType.doubleArg(0.005, 1.50))
                        .executes(ctx -> setHorizontal(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "valor"))))
                    .then(Commands.literal("ver").executes(ctx -> showSpeed(ctx.getSource())))
                    .then(Commands.literal("horizontal")
                        .then(Commands.argument("valor", DoubleArgumentType.doubleArg(0.005, 1.50))
                            .executes(ctx -> setHorizontal(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "valor")))))
                    .then(Commands.literal("vertical")
                        .then(Commands.argument("valor", DoubleArgumentType.doubleArg(0.01, 1.00))
                            .executes(ctx -> setVertical(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "valor")))))
                    .then(Commands.literal("aceleracion")
                        .then(Commands.argument("valor", DoubleArgumentType.doubleArg(0.001, 0.20))
                            .executes(ctx -> setAcceleration(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "valor")))))
                    .then(Commands.literal("limite_horizontal")
                        .then(Commands.argument("valor", DoubleArgumentType.doubleArg(0.05, 3.00))
                            .executes(ctx -> setHorizontalLimit(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "valor")))))
                    .then(Commands.literal("elevacion_spawn")
                        .then(Commands.argument("valor", DoubleArgumentType.doubleArg(0.0, 0.25))
                            .executes(ctx -> setSpawnLift(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "valor")))))
                    .then(Commands.literal("recargar").executes(ctx -> reloadSpeed(ctx.getSource())))
                    .then(Commands.literal("reset").executes(ctx -> resetSpeed(ctx.getSource())))
                    .then(Commands.literal("ruta").executes(ctx -> configPath(ctx.getSource()))))));
    }

    private static int showUsage(CommandSourceStack source) {
        boolean enabled = SubmarineSpeedConfigManager.isUsageEnabled();
        source.sendSuccess(() -> SubmarineMessages.state("Uso global", enabled), false);
        return 1;
    }

    private static int setUsage(CommandSourceStack source, boolean enabled) {
        SubmarineSpeedConfigManager.setUsageEnabled(enabled);
        int ejected = 0;
        if (!enabled) {
            for (ServerLevel level : source.getServer().getAllLevels()) {
                for (Entity entity : level.getAllEntities()) {
                    if (entity instanceof SubmarineEntity submarine && !submarine.isRemoved()) {
                        if (submarine.isVehicle()) {
                            ejected += submarine.getPassengers().size();
                            submarine.ejectPassengers();
                        }
                        submarine.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    }
                }
            }
        }

        int finalEjected = ejected;
        source.sendSuccess(() -> enabled
            ? SubmarineMessages.success("Uso global ACTIVADO. Los submarinos vuelven a estar disponibles.")
            : SubmarineMessages.warning("Uso global DESACTIVADO."
                + (finalEjected > 0 ? " Pasajeros expulsados: " + finalEjected + "." : "")), true);
        return 1;
    }

    private static int showSpeed(CommandSourceStack source) {
        sendConfig(source, "Velocidad global actual", SubmarineSpeedConfigManager.get(), ChatFormatting.AQUA);
        return 1;
    }

    private static int setHorizontal(CommandSourceStack source, double value) {
        var cfg = SubmarineSpeedConfigManager.setHorizontal(value);
        sendConfig(source, "Horizontal actualizada", cfg, ChatFormatting.GREEN);
        return 1;
    }

    private static int setVertical(CommandSourceStack source, double value) {
        var cfg = SubmarineSpeedConfigManager.setVerticalMax(value);
        sendConfig(source, "Vertical maxima actualizada", cfg, ChatFormatting.GREEN);
        return 1;
    }

    private static int setAcceleration(CommandSourceStack source, double value) {
        var cfg = SubmarineSpeedConfigManager.setVerticalAcceleration(value);
        sendConfig(source, "Aceleracion vertical actualizada", cfg, ChatFormatting.GREEN);
        return 1;
    }

    private static int setHorizontalLimit(CommandSourceStack source, double value) {
        var cfg = SubmarineSpeedConfigManager.setHorizontalSafetyLimit(value);
        sendConfig(source, "Limite horizontal actualizado", cfg, ChatFormatting.GREEN);
        return 1;
    }

    private static int setSpawnLift(CommandSourceStack source, double value) {
        var cfg = SubmarineSpeedConfigManager.setSpawnLift(value);
        sendConfig(source, "Elevacion inicial actualizada", cfg, ChatFormatting.GREEN);
        return 1;
    }

    private static int reloadSpeed(CommandSourceStack source) {
        var result = SubmarineSpeedConfigManager.reload();
        if (!result.loaded()) {
            source.sendFailure(SubmarineMessages.error(
                "submarine.json es inválido. Se mantienen valores seguros; corrige el JSON y ejecuta /submarino velocidad recargar."));
            return 0;
        }
        sendConfig(source, "JSON recargado", result.config(), ChatFormatting.GREEN);
        return 1;
    }

    private static int resetSpeed(CommandSourceStack source) {
        var cfg = SubmarineSpeedConfigManager.reset();
        sendConfig(source, "Velocidad restaurada a valores seguros", cfg, ChatFormatting.YELLOW);
        return 1;
    }

    private static int configPath(CommandSourceStack source) {
        source.sendSuccess(() -> SubmarineMessages.info("Configuración: " + SubmarineSpeedConfigManager.path()), false);
        return 1;
    }

    private static void sendConfig(CommandSourceStack source, String title,
                                   SubmarineSpeedConfigManager.SpeedConfig cfg,
                                   ChatFormatting color) {
        String text = String.format(Locale.ROOT,
            "%s | uso=%s | horizontal=%.3f | verticalMax=%.3f | aceleración=%.3f | límiteHorizontal=%.3f | elevaciónSpawn=%.3f | GLOBAL/LIVE",
            title, cfg.enabled() ? "ON" : "OFF",
            cfg.horizontalSpeed(), cfg.maxVerticalSpeed(), cfg.verticalAcceleration(),
            cfg.maxHorizontalSpeed(), cfg.spawnLiftStep());
        source.sendSuccess(() -> switch (color) {
            case GREEN -> SubmarineMessages.success(text);
            case YELLOW, GOLD -> SubmarineMessages.warning(text);
            default -> SubmarineMessages.info(text);
        }, false);
    }

    private static int clearAll(CommandSourceStack source) {
        List<SubmarineEntity> submarines = new ArrayList<>();
        for (ServerLevel level : source.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof SubmarineEntity submarine && !submarine.isRemoved()) {
                    submarines.add(submarine);
                }
            }
        }

        if (submarines.isEmpty()) {
            source.sendSuccess(() -> SubmarineMessages.info("No hay submarinos desplegados."), false);
            return 1;
        }

        int stored = 0;
        int offline = 0;
        int full = 0;
        for (SubmarineEntity submarine : submarines) {
            UUID ownerUuid = submarine.getOwnerUuid();
            ServerPlayer owner = ownerUuid == null ? null : source.getServer().getPlayerList().getPlayer(ownerUuid);
            if (owner == null) {
                offline++;
                continue;
            }
            if (submarine.storeFor(owner)) stored++;
            else full++;
        }

        int finalStored = stored;
        int finalOffline = offline;
        int finalFull = full;
        source.sendSuccess(() -> (finalOffline == 0 && finalFull == 0)
            ? SubmarineMessages.success("Limpieza completada. Guardados: " + finalStored + ".")
            : SubmarineMessages.warning("Limpieza parcial | guardados: " + finalStored
                + " | propietario offline/sin propietario: " + finalOffline
                + " | sin espacio: " + finalFull + "."), true);
        return stored > 0 ? stored : 0;
    }

    private SubmarineCommands() {}
}
