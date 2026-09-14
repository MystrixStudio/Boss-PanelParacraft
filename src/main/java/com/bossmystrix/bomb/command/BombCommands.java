package com.bossmystrix.bomb.command;

import com.bossmystrix.bomb.config.BombRuntimeConfigManager;
import com.bossmystrix.bomb.entity.BombEntity;
import com.bossmystrix.bomb.registry.BombEntities;
import com.bossmystrix.tool.registry.ToolItems;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Locale;

/** OP-only bomb placement, live tuning and arena-tool commands. */
public final class BombCommands {
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("bossmystrix")
            .requires(source -> source.hasPermission(2))
            .then(bombNode("bomb"))
            .then(bombNode("bomba"))
            .then(Commands.literal("wand")
                .then(Commands.literal("agua").executes(ctx -> giveWaterWand(ctx.getSource())))
                .then(Commands.literal("water").executes(ctx -> giveWaterWand(ctx.getSource())))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> bombNode(String literal) {
        return Commands.literal(literal)
            .then(Commands.literal("spawn").executes(ctx -> spawn(ctx.getSource())))
            .then(Commands.literal("arm").executes(ctx -> armNearest(ctx.getSource())))
            .then(Commands.literal("remove")
                .executes(ctx -> removeNearest(ctx.getSource()))
                .then(Commands.argument("id", IntegerArgumentType.integer(0))
                    .executes(ctx -> removeById(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "id")))))
            .then(Commands.literal("radio")
                .then(Commands.argument("bloques", DoubleArgumentType.doubleArg(1.0, 64.0))
                    .executes(ctx -> setRadius(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "bloques")))))
            .then(Commands.literal("radius")
                .then(Commands.argument("blocks", DoubleArgumentType.doubleArg(1.0, 64.0))
                    .executes(ctx -> setRadius(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "blocks")))))
            .then(Commands.literal("tiempo")
                .then(Commands.argument("segundos", DoubleArgumentType.doubleArg(0.1, 60.0))
                    .executes(ctx -> setFuseSeconds(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "segundos")))))
            .then(Commands.literal("velocidad")
                .then(Commands.argument("multiplicador", DoubleArgumentType.doubleArg(0.05, 20.0))
                    .executes(ctx -> setSpeed(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "multiplicador")))))
            .then(Commands.literal("config")
                .then(Commands.literal("reload").executes(ctx -> reload(ctx.getSource())))
                .then(Commands.literal("reset").executes(ctx -> reset(ctx.getSource()))))
            .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())));
    }

    private static int spawn(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        Vec3 pos = source.getPosition();
        float yaw = 0.0f;
        try {
            ServerPlayer player = source.getPlayerOrException();
            pos = player.getEyePosition().add(player.getLookAngle().scale(5.5));
            yaw = player.getYRot();
        } catch (Exception ignored) {
            pos = pos.add(0.0, 1.0, 0.0);
        }

        BombEntity bomb = new BombEntity(BombEntities.BOMB, level);
        bomb.moveTo(pos.x, pos.y, pos.z, yaw, 0.0f);
        if (!level.addFreshEntity(bomb)) {
            source.sendFailure(Component.literal("[BossMystrix] No se pudo colocar la Bomba."));
            return 0;
        }
        var cfg = BombRuntimeConfigManager.get();
        int id = bomb.getId();
        source.sendSuccess(() -> Component.literal("[BossMystrix] Bomba #" + id + " colocada (x3, radio "
                + fmt(cfg.radius()) + ", tiempo " + fmt(cfg.fuseSeconds()) + "s).")
            .withStyle(ChatFormatting.DARK_GRAY), false);
        return 1;
    }

    private static int armNearest(CommandSourceStack source) {
        BombEntity bomb = nearest(source, 128.0);
        if (bomb == null) return fail(source, "No hay Bomba en 128 bloques.");
        if (!bomb.arm()) return fail(source, "La Bomba #" + bomb.getId() + " ya está activada.");
        source.sendSuccess(() -> Component.literal("[BossMystrix] Bomba #" + bomb.getId() + " armada.")
            .withStyle(ChatFormatting.RED), false);
        return 1;
    }

    private static int removeNearest(CommandSourceStack source) {
        BombEntity bomb = nearest(source, 128.0);
        if (bomb == null) return fail(source, "No hay Bomba en 128 bloques.");
        int id = bomb.getId();
        bomb.discard();
        source.sendSuccess(() -> Component.literal("[BossMystrix] Bomba #" + id + " eliminada.")
            .withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int removeById(CommandSourceStack source, int entityId) {
        var entity = source.getLevel().getEntity(entityId);
        if (!(entity instanceof BombEntity bomb) || bomb.isRemoved()) return fail(source, "#" + entityId + " no es una Bomba activa.");
        bomb.discard();
        source.sendSuccess(() -> Component.literal("[BossMystrix] Bomba #" + entityId + " eliminada.")
            .withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int setRadius(CommandSourceStack source, double radius) {
        var cfg = BombRuntimeConfigManager.setRadius(radius);
        source.sendSuccess(() -> Component.literal("[BossMystrix] Radio global de las bombas = " + fmt(cfg.radius())
            + " bloques (runtime + persistente)." ).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return 1;
    }

    private static int setFuseSeconds(CommandSourceStack source, double seconds) {
        var cfg = BombRuntimeConfigManager.setFuseSeconds(seconds);
        source.sendSuccess(() -> Component.literal("[BossMystrix] Tiempo global hasta explotar = " + fmt(cfg.fuseSeconds())
            + "s (" + cfg.fuseTicks() + " ticks, runtime)." ).withStyle(ChatFormatting.GOLD), true);
        return 1;
    }

    private static int setSpeed(CommandSourceStack source, double multiplier) {
        var cfg = BombRuntimeConfigManager.setSpeedMultiplier(multiplier);
        source.sendSuccess(() -> Component.literal("[BossMystrix] Velocidad de explosión = x" + fmt(cfg.speedMultiplier())
            + " -> " + fmt(cfg.fuseSeconds()) + "s hasta detonar." ).withStyle(ChatFormatting.GOLD), true);
        return 1;
    }

    private static int reload(CommandSourceStack source) {
        var result = BombRuntimeConfigManager.reload();
        if (!result.loaded()) return fail(source, "bomb.json es inválido; se usan valores seguros. Revisa " + result.path());
        source.sendSuccess(() -> Component.literal("[BossMystrix] bomb.json recargado: radio=" + fmt(result.config().radius())
            + ", tiempo=" + fmt(result.config().fuseSeconds()) + "s.").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int reset(CommandSourceStack source) {
        var cfg = BombRuntimeConfigManager.reset();
        source.sendSuccess(() -> Component.literal("[BossMystrix] Bombas restauradas: radio=" + fmt(cfg.radius())
            + ", tiempo=" + fmt(cfg.fuseSeconds()) + "s.").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int status(CommandSourceStack source) {
        var cfg = BombRuntimeConfigManager.get();
        BombEntity bomb = nearest(source, 128.0);
        String nearest = bomb == null ? "sin bomba cercana" : "bomba #" + bomb.getId() + " estado=" + bomb.bombStateLabel();
        source.sendSuccess(() -> Component.literal("[BossMystrix/Bomba] scale=x" + fmt(BombEntities.GAMEPLAY_SCALE)
            + " | radio=" + fmt(cfg.radius()) + " | tiempo=" + fmt(cfg.fuseSeconds()) + "s"
            + " | velocidad=x" + fmt(cfg.speedMultiplier()) + " | " + nearest), false);
        return 1;
    }

    private static int giveWaterWand(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            ItemStack stack = new ItemStack(ToolItems.WATER_WAND);
            if (!player.addItem(stack)) player.drop(stack, false);
            source.sendSuccess(() -> Component.literal("[BossMystrix] Varita de Bombas entregada. Clic al aire = bomba a 5.5 bloques; clic en bloque = bomba en la cara seleccionada.")
                .withStyle(ChatFormatting.AQUA), false);
            return 1;
        } catch (Exception ex) {
            return fail(source, "El comando del wand debe ejecutarlo un jugador.");
        }
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal("[BossMystrix] " + text));
        return 0;
    }

    private static BombEntity nearest(CommandSourceStack source, double radius) {
        AABB box = new AABB(source.getPosition(), source.getPosition()).inflate(radius);
        return source.getLevel().getEntitiesOfClass(BombEntity.class, box).stream()
            .filter(entity -> !entity.isRemoved())
            .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(source.getPosition())))
            .orElse(null);
    }

    private static String fmt(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.0001) return Long.toString(Math.round(value));
        return String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private BombCommands() {}
}
