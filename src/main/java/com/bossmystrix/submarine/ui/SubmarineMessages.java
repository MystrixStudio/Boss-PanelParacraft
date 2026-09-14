package com.bossmystrix.submarine.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Centralized submarine messaging style.
 *
 * Keeps every player/admin message visually consistent and avoids legacy section-code strings.
 */
public final class SubmarineMessages {
    private static MutableComponent prefix() {
        return Component.empty()
            .append(Component.literal("\u25C6 ").withStyle(ChatFormatting.DARK_AQUA))
            .append(Component.literal("SUBMARINO").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
            .append(Component.literal(" \u25C6 ").withStyle(ChatFormatting.DARK_AQUA));
    }

    public static Component error(String text) {
        return prefix()
            .append(Component.literal("\u2716 ").withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
            .append(Component.literal(text).withStyle(ChatFormatting.RED));
    }

    public static Component success(String text) {
        return prefix()
            .append(Component.literal("\u2714 ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD))
            .append(Component.literal(text).withStyle(ChatFormatting.GREEN));
    }

    public static Component warning(String text) {
        return prefix()
            .append(Component.literal("\u26A0 ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
            .append(Component.literal(text).withStyle(ChatFormatting.YELLOW));
    }

    public static Component info(String text) {
        return prefix()
            .append(Component.literal("\u2022 ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(text).withStyle(ChatFormatting.WHITE));
    }

    public static Component state(String label, boolean enabled) {
        return prefix()
            .append(Component.literal(label + ": ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(enabled ? "ACTIVADO" : "DESACTIVADO")
                .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED, ChatFormatting.BOLD));
    }

    public static Component ownerOnly(String owner, String action) {
        return prefix()
            .append(Component.literal("\u2716 ").withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
            .append(Component.literal("Este submarino pertenece a ").withStyle(ChatFormatting.GRAY))
            .append(Component.literal(owner).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
            .append(Component.literal(". Solo su propietario puede " + action + ".").withStyle(ChatFormatting.RED));
    }

    private SubmarineMessages() {}
}
