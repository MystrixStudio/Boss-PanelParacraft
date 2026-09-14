package com.bossmystrix.config;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** Small OP-only config command. No broadcast-to-ops and no recurring output. */
public final class BossConfigCommands {
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("bossmystrix")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("config")
                .then(Commands.literal("reload").executes(ctx -> reload(ctx.getSource())))
                .then(Commands.literal("path").executes(ctx -> path(ctx.getSource())))));
    }

    private static int reload(CommandSourceStack source) {
        BossConfigManager.ReloadResult result = BossConfigManager.reload();
        source.sendSuccess(() -> Component.literal("[BossMystrix] Config recargada: " + result.loaded()
            + "/3 JSON correctos, fallback=" + result.fallback() + ". Solo afecta bosses nuevos.")
            .withStyle(result.fallback() == 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW), false);
        return result.fallback() == 0 ? 1 : 0;
    }

    private static int path(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("[BossMystrix] " + BossConfigManager.root())
            .withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private BossConfigCommands() {}
}
