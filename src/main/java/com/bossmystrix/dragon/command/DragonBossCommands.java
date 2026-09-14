package com.bossmystrix.dragon.command;

import com.bossmystrix.config.BossConfigManager;
import com.bossmystrix.dragon.entity.AbstractDragonBossEntity;
import com.bossmystrix.dragon.entity.CrystalDragonBossEntity;
import com.bossmystrix.dragon.entity.ThunderDragonBossEntity;
import com.bossmystrix.dragon.network.DragonControlOpenPayload;
import com.bossmystrix.dragon.registry.DragonBossEntities;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;

public final class DragonBossCommands {
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("bossmystrix")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("dragon")
                .then(Commands.literal("spawn")
                    .executes(ctx -> spawnCrystal(ctx.getSource()))
                    .then(Commands.literal("crystal").executes(ctx -> spawnCrystal(ctx.getSource())))
                    .then(Commands.literal("thunder").executes(ctx -> spawnThunder(ctx.getSource()))))
                .then(Commands.literal("panel").executes(ctx -> openPanel(ctx.getSource())))
                .then(Commands.literal("sleep").executes(ctx -> sleepNearest(ctx.getSource())))
                .then(Commands.literal("takeoff").executes(ctx -> takeoffNearest(ctx.getSource())))
                .then(Commands.literal("land").executes(ctx -> landNearest(ctx.getSource())))
                .then(Commands.literal("remove")
                    .executes(ctx -> removeNearest(ctx.getSource()))
                    .then(Commands.argument("id", IntegerArgumentType.integer(0))
                        .executes(ctx -> removeById(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "id")))))
                .then(Commands.literal("delete")
                    .executes(ctx -> removeNearest(ctx.getSource()))
                    .then(Commands.argument("id", IntegerArgumentType.integer(0))
                        .executes(ctx -> removeById(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "id")))))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))));
    }

    private static int spawnCrystal(CommandSourceStack source) {
        CrystalDragonBossEntity dragon = spawn(source, DragonBossEntities.CRYSTAL_DRAGON);
        if (dragon == null) return 0;
        source.sendSuccess(() -> Component.literal("[BossMystrix] Crystal Dragon #" + dragon.getId() + " generado DORMIDO.")
            .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        return 1;
    }



    private static int spawnThunder(CommandSourceStack source) {
        ThunderDragonBossEntity dragon = spawn(source, DragonBossEntities.THUNDER_DRAGON);
        if (dragon == null) return 0;
        source.sendSuccess(() -> Component.literal("[BossMystrix] Thunder Dragon #" + dragon.getId() + " generado DORMIDO. Solo el panel OP puede iniciar la batalla.")
            .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static <T extends AbstractDragonBossEntity> T spawn(CommandSourceStack source, EntityType<T> type) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        T dragon = type.spawn(level, pos, MobSpawnType.COMMAND);
        if (dragon == null) {
            source.sendFailure(Component.literal("[BossMystrix] No se pudo generar el dragón."));
            return null;
        }
        BossConfigManager.applyToDragon(dragon);
        return dragon;
    }

    private static int openPanel(CommandSourceStack source) {
        ServerPlayer player;
        try { player = source.getPlayerOrException(); }
        catch (Exception ex) {
            source.sendFailure(Component.literal("[BossMystrix] El panel debe abrirse dentro del juego."));
            return 0;
        }
        AbstractDragonBossEntity dragon = nearest(source, 256.0);
        if (dragon == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Dragon Boss en 256 bloques."));
            return 0;
        }
        ServerPlayNetworking.send(player, new DragonControlOpenPayload(dragon.getId()));
        return 1;
    }

    private static int sleepNearest(CommandSourceStack source) {
        AbstractDragonBossEntity dragon = nearest(source, 256.0);
        if (dragon == null || !dragon.sleepBoss()) return failState(source, dragon, "dormir");
        return ok(source, dragon, "DORMIDO");
    }

    private static int takeoffNearest(CommandSourceStack source) {
        AbstractDragonBossEntity dragon = nearest(source, 256.0);
        if (dragon == null || !dragon.beginTakeoff()) return failState(source, dragon, "despegar");
        return ok(source, dragon, "DESPEGANDO");
    }

    private static int landNearest(CommandSourceStack source) {
        AbstractDragonBossEntity dragon = nearest(source, 256.0);
        if (dragon == null || !dragon.beginLanding()) return failState(source, dragon, "aterrizar");
        return ok(source, dragon, "ATERRIZANDO");
    }

    private static int removeNearest(CommandSourceStack source) {
        AbstractDragonBossEntity dragon = nearest(source, 256.0);
        if (dragon == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Dragon Boss en 256 bloques."));
            return 0;
        }
        String name = dragon.dragonKind().displayName();
        int id = dragon.getId();
        dragon.discard();
        source.sendSuccess(() -> Component.literal("[BossMystrix] " + name + " #" + id + " eliminado.")
            .withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int removeById(CommandSourceStack source, int entityId) {
        var entity = source.getLevel().getEntity(entityId);
        if (!(entity instanceof AbstractDragonBossEntity dragon) || dragon.isRemoved()) {
            source.sendFailure(Component.literal("[BossMystrix] #" + entityId + " no es un Dragon Boss activo en esta dimensión."));
            return 0;
        }
        String name = dragon.dragonKind().displayName();
        dragon.discard();
        source.sendSuccess(() -> Component.literal("[BossMystrix] " + name + " #" + entityId + " eliminado.")
            .withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int status(CommandSourceStack source) {
        AbstractDragonBossEntity dragon = nearest(source, 256.0);
        if (dragon == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Dragon Boss cercano."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[" + dragon.dragonKind().displayName() + " #" + dragon.getId() + "] estado="
            + dragon.bossStateLabel() + " autoAI=" + dragon.isAutoAiEnabled() + " hp="
            + String.format("%.0f/%.0f", dragon.getHealth(), dragon.getMaxHealth())), false);
        return 1;
    }

    private static int ok(CommandSourceStack source, AbstractDragonBossEntity dragon, String state) {
        source.sendSuccess(() -> Component.literal("[BossMystrix] " + dragon.dragonKind().displayName() + " -> " + state)
            .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int failState(CommandSourceStack source, AbstractDragonBossEntity dragon, String action) {
        if (dragon == null) source.sendFailure(Component.literal("[BossMystrix] No hay Dragon Boss cercano."));
        else source.sendFailure(Component.literal("[BossMystrix] No se puede " + action + " desde estado " + dragon.bossStateLabel() + "."));
        return 0;
    }

    private static AbstractDragonBossEntity nearest(CommandSourceStack source, double radius) {
        AABB box = new AABB(source.getPosition(), source.getPosition()).inflate(radius);
        return source.getLevel().getEntitiesOfClass(AbstractDragonBossEntity.class, box).stream()
            .filter(entity -> entity.isAlive() && !entity.isRemoved())
            .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(source.getPosition())))
            .orElse(null);
    }

    private DragonBossCommands() {}
}
