package com.bossmystrix.hydra.debug;

import com.bossmystrix.config.BossConfigManager;
import com.bossmystrix.hydra.entity.HydraEntity;
import com.bossmystrix.hydra.entity.HydraSeveredHeadEntity;
import com.bossmystrix.hydra.entity.HydraGroundCrackEntity;
import com.bossmystrix.hydra.registry.ModEntities;
import com.bossmystrix.hydra.registry.ModSounds;
import com.bossmystrix.hydra.network.HydraControlOpenPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Operator commands for spawning, observing and diagnosing the Hydra. */
public final class HydraDebugCommands {
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("bossmystrix")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("hydra")
                .then(Commands.literal("spawn").executes(ctx -> spawn(ctx.getSource())))
                .then(Commands.literal("panel").executes(ctx -> panel(ctx.getSource())))
                .then(Commands.literal("status").executes(ctx -> hydraStatus(ctx.getSource())))
                .then(Commands.literal("vida")
                    .then(Commands.literal("set")
                        .then(Commands.argument("corazones", FloatArgumentType.floatArg(1.0f, 50000.0f))
                            .executes(ctx -> setHydraHealth(ctx.getSource(), FloatArgumentType.getFloat(ctx, "corazones"), false))))
                    .then(Commands.literal("add")
                        .then(Commands.argument("corazones", FloatArgumentType.floatArg(-50000.0f, 50000.0f))
                            .executes(ctx -> addHydraHealth(ctx.getSource(), FloatArgumentType.getFloat(ctx, "corazones"))))))
                .then(Commands.literal("dano")
                    .then(Commands.literal("set")
                        .then(Commands.argument("corazones", FloatArgumentType.floatArg(0.5f, 140.0f))
                            .executes(ctx -> setHydraDamage(ctx.getSource(), FloatArgumentType.getFloat(ctx, "corazones")))))
                    .then(Commands.literal("add")
                        .then(Commands.argument("corazones", FloatArgumentType.floatArg(-140.0f, 140.0f))
                            .executes(ctx -> addHydraDamage(ctx.getSource(), FloatArgumentType.getFloat(ctx, "corazones"))))))
                .then(Commands.literal("desaparecer").executes(ctx -> removeNearestHydra(ctx.getSource())))
                .then(Commands.literal("remove").executes(ctx -> removeNearestHydra(ctx.getSource())))
                .then(Commands.literal("clear").executes(ctx -> clearHydras(ctx.getSource())))
                .then(Commands.literal("clearpieces").executes(ctx -> clearPieces(ctx.getSource()))))
            .then(Commands.literal("debug")
                .then(Commands.literal("help").executes(ctx -> help(ctx.getSource())))
                .then(Commands.literal("folder").executes(ctx -> folder(ctx.getSource())))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("report").executes(ctx -> report(ctx.getSource())))
                .then(Commands.literal("dump").executes(ctx -> dump(ctx.getSource())))
                .then(Commands.literal("anim")
                    .executes(ctx -> anim(ctx.getSource()))
                    .then(Commands.literal("reset").executes(ctx -> animReset(ctx.getSource()))))
                .then(Commands.literal("heads").executes(ctx -> heads(ctx.getSource())))
                .then(Commands.literal("hitboxes").executes(ctx -> hitboxes(ctx.getSource())))
                .then(Commands.literal("severed")
                    .executes(ctx -> severed(ctx.getSource()))
                    .then(Commands.literal("spawn").executes(ctx -> spawnSeveredTest(ctx.getSource())))
                    .then(Commands.literal("clear").executes(ctx -> clearPieces(ctx.getSource()))))
                .then(Commands.literal("sound")
                    .then(Commands.literal("bite").executes(ctx -> sound(ctx.getSource(), ModSounds.BITE, 2f, "bite")))
                    .then(Commands.literal("grunt").executes(ctx -> sound(ctx.getSource(), ModSounds.GRUNT, 4f, "grunt")))
                    .then(Commands.literal("roar").executes(ctx -> sound(ctx.getSource(), ModSounds.SPOTTED_ROAR, 32f, "spotted_roar_r16")))
                    .then(Commands.literal("flame").executes(ctx -> sound(ctx.getSource(), ModSounds.FLAMETHROWER_40, 4f, "flamethrower_40tick")))
                    .then(Commands.literal("dismember").executes(ctx -> sound(ctx.getSource(), ModSounds.DISMEMBER_HEAD, 5f, "dismember_head")))
                    .then(Commands.literal("land").executes(ctx -> sound(ctx.getSource(), ModSounds.LAND, 5f, "land")))
                    .then(Commands.literal("magic").executes(ctx -> sound(ctx.getSource(), ModSounds.PLAYER_SLASH_WARNING, 2.5f, "player_slash_warning_r16")))
                    .then(Commands.literal("summon").executes(ctx -> sound(ctx.getSource(), ModSounds.SUMMON_CHANT, 7.0f, "tower_skeleton_summon_chant_r17"))))
                .then(Commands.literal("errors").executes(ctx -> errors(ctx.getSource())))
                .then(Commands.literal("recover").executes(ctx -> recover(ctx.getSource())))
                .then(Commands.literal("recoil")
                    .then(Commands.literal("small").executes(ctx -> recoil(ctx.getSource(), false)))
                    .then(Commands.literal("big").executes(ctx -> recoil(ctx.getSource(), true))))
                .then(Commands.literal("watch")
                    .then(Commands.literal("on").executes(ctx -> watch(ctx.getSource(), true)))
                    .then(Commands.literal("off").executes(ctx -> watch(ctx.getSource(), false))))
                .then(Commands.literal("verbose")
                    .then(Commands.literal("on").executes(ctx -> verbose(ctx.getSource(), true)))
                    .then(Commands.literal("off").executes(ctx -> verbose(ctx.getSource(), false))))));

        // Convenience alias retained from the first port prototype.
        dispatcher.register(Commands.literal("hydra")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("spawn").executes(ctx -> spawn(ctx.getSource())))
            .then(Commands.literal("panel").executes(ctx -> panel(ctx.getSource()))));
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra diagnostics commands").withStyle(ChatFormatting.AQUA), false);
        String[] commands = {
            "/bossmystrix hydra spawn - spawn a Hydra at the command position",
            "/bossmystrix hydra panel - open the OP control GUI for the nearest Hydra (256 blocks)",
            "/bossmystrix hydra status - vida máxima/actual en corazones + daño dinámico",
            "/bossmystrix hydra vida set <corazones> | add <corazones> - ajustar vida máxima en vivo",
            "/bossmystrix hydra dano set <corazones> | add <corazones> - ajustar daño nominal global",
            "/bossmystrix hydra desaparecer - elimina la Hydra/cadáver más cercano cuando el OP decida",
            "/bossmystrix hydra clear - remove test Hydras in the current dimension",
            "/bossmystrix hydra clearpieces - remove detached heads/ground-crack test entities",
            "/bossmystrix debug status - runtime/debug summary",
            "/bossmystrix debug folder - show diagnostic folder layout",
            "/bossmystrix debug report - full asset/runtime health check",
            "/bossmystrix debug dump - snapshot nearest Hydra (96 blocks)",
            "/bossmystrix debug anim - show nearest Hydra animation layers/last trigger",
            "/bossmystrix debug anim reset - clear one-shots and restore all partition base poses",
            "/bossmystrix debug heads - per-head cooldown/timeline/missing state",
            "/bossmystrix debug hitboxes - R13 multipart BODY/HEAD/NECK/TAIL proxy state; use F3+B to see boxes",
            "/bossmystrix debug severed - detached-head physics (position/velocity/ground state)",
            "/bossmystrix debug severed spawn - throw one test head 6 blocks above you",
            "/bossmystrix debug severed clear - remove detached-head/ground-crack test entities",
            "/bossmystrix debug sound bite|grunt|roar|flame|dismember|land|magic|summon - test Hydra audio",
            "/bossmystrix debug errors - recent error IDs and report paths",
            "/bossmystrix debug watch on|off - stream Hydra gameplay events to your chat",
            "/bossmystrix debug verbose on|off - toggle verbose logger event output",
            "/bossmystrix debug recover - retry nearest quarantined Hydra",
            "/bossmystrix debug recoil small|big - force-test the original Hydra screen recoil"
        };
        for (String command : commands)
            source.sendSuccess(() -> Component.literal(command).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int folder(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Diagnostic files").withStyle(ChatFormatting.AQUA), false);
        Path root = HydraDiagnostics.root();
        source.sendSuccess(() -> Component.literal("Root: " + HydraDiagnostics.displayPath(root)), false);
        source.sendSuccess(() -> Component.literal("Current stream: " + HydraDiagnostics.displayPath(root == null ? null : root.resolve("latest.log"))), false);
        source.sendSuccess(() -> Component.literal("Exceptions: " + HydraDiagnostics.displayPath(root == null ? null : root.resolve("errors"))), false);
        source.sendSuccess(() -> Component.literal("Health reports: " + HydraDiagnostics.displayPath(root == null ? null : root.resolve("reports"))), false);
        source.sendSuccess(() -> Component.literal("Hydra snapshots: " + HydraDiagnostics.displayPath(root == null ? null : root.resolve("snapshots"))), false);
        source.sendSuccess(() -> Component.literal("Session logs: " + HydraDiagnostics.displayPath(root == null ? null : root.resolve("sessions"))), false);
        return 1;
    }

    private static int spawn(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        HydraEntity hydra = ModEntities.HYDRA.spawn(level, pos, MobSpawnType.COMMAND);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix] Hydra spawn failed. Check bossmystrix-debug/latest.log"));
            HydraDiagnostics.warn("COMMAND", "Hydra spawn returned null at " + pos + " in " + level.dimension().location());
            return 0;
        }
        BossConfigManager.applyToHydra(hydra);
        HydraDiagnostics.event("SPAWN", "Hydra #" + hydra.getId() + " spawned by command at "
            + fmt(hydra.position()) + " dimension=" + level.dimension().location());
        source.sendSuccess(() -> Component.literal("[BossMystrix] Hydra spawned (#" + hydra.getId() + ").")
            .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int panel(CommandSourceStack source) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception ex) {
            source.sendFailure(Component.literal("[BossMystrix] Hydra panel must be opened by an in-game OP."));
            return 0;
        }

        HydraEntity hydra = nearest(source, 256);
        if (hydra == null || hydra.isRemoved()) {
            source.sendFailure(Component.literal("[BossMystrix] No Hydra found within 256 blocks."));
            return 0;
        }

        ServerPlayNetworking.send(player, new HydraControlOpenPayload(hydra.getId()));
        HydraDiagnostics.event("ADMIN_PANEL", player.getGameProfile().getName()
            + " opened control panel for Hydra #" + hydra.getId());
        source.sendSuccess(() -> Component.literal("[BossMystrix] Opening control panel for Hydra #"
            + hydra.getId() + ".").withStyle(ChatFormatting.LIGHT_PURPLE), false);
        return 1;
    }

    private static int hydraStatus(CommandSourceStack source) {
        HydraEntity hydra = nearest(source, 256);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Hydra dentro de 256 bloques."));
            return 0;
        }
        float currentHearts = hydra.getHealth() * 0.5f;
        float maxHearts = hydra.getMaxHealthHearts();
        float baseDamageHearts = hydra.getBaseDamageHearts();
        float scale = hydra.getDamageScale();
        source.sendSuccess(() -> Component.literal("[Hydra #" + hydra.getId() + "] ESTADO")
            .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        source.sendSuccess(() -> Component.literal(String.format(
            "Vida: %.1f / %.1f corazones (%.0f / %.0f HP)",
            currentHearts, maxHearts, hydra.getHealth(), hydra.getMaxHealth())).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal(String.format(
            "Daño nominal: %.1f corazones | multiplicador global x%.2f", baseDamageHearts, scale))
            .withStyle(ChatFormatting.RED), false);
        source.sendSuccess(() -> Component.literal(String.format(
            "Ejemplos actuales: mordida %.1f❤ | onda %.1f❤ | orbe %.1f❤ | cola %.1f❤ | llama %.2f❤",
            hydra.scaleDamage(14.0f) * 0.5f,
            hydra.scaleDamage(12.0f) * 0.5f,
            hydra.scaleDamage(8.0f) * 0.5f,
            hydra.scaleDamage(2.0f) * 0.5f,
            hydra.scaleDamage(1.0f) * 0.5f)).withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal(String.format(
            "Summons: VIDA x%.2f | DAÑO x%.2f | ARMOR x%.2f | Torre %.1f❤ / %.1f❤ golpe | Vela %.1f❤ / %.1f❤ golpe",
            hydra.getSummonHealthScale(), hydra.getSummonDamageScale(), hydra.getSummonArmorScale(),
            22.0f * hydra.getSummonHealthScale(), 4.0f * hydra.getSummonDamageScale(),
            26.0f * hydra.getSummonHealthScale(), 4.5f * hydra.getSummonDamageScale()))
            .withStyle(ChatFormatting.DARK_PURPLE), false);
        return 1;
    }

    private static int setHydraHealth(CommandSourceStack source, float hearts, boolean healFull) {
        HydraEntity hydra = nearest(source, 256);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Hydra dentro de 256 bloques."));
            return 0;
        }
        hydra.setMaxHealthHearts(hearts, healFull);
        source.sendSuccess(() -> Component.literal(String.format(
            "[BossMystrix] Hydra #%d vida máxima = %.1f corazones. Vida actual = %.1f corazones.",
            hydra.getId(), hydra.getMaxHealthHearts(), hydra.getHealth() * 0.5f)).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int addHydraHealth(CommandSourceStack source, float deltaHearts) {
        HydraEntity hydra = nearest(source, 256);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Hydra dentro de 256 bloques."));
            return 0;
        }
        return setHydraHealth(source, Math.max(1.0f, hydra.getMaxHealthHearts() + deltaHearts), false);
    }

    private static int setHydraDamage(CommandSourceStack source, float hearts) {
        HydraEntity hydra = nearest(source, 256);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Hydra dentro de 256 bloques."));
            return 0;
        }
        hydra.setBaseDamageHearts(hearts);
        source.sendSuccess(() -> Component.literal(String.format(
            "[BossMystrix] Hydra #%d daño nominal = %.1f corazones (x%.2f).",
            hydra.getId(), hydra.getBaseDamageHearts(), hydra.getDamageScale())).withStyle(ChatFormatting.RED), false);
        return 1;
    }

    private static int addHydraDamage(CommandSourceStack source, float deltaHearts) {
        HydraEntity hydra = nearest(source, 256);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Hydra dentro de 256 bloques."));
            return 0;
        }
        return setHydraDamage(source, Math.max(0.5f, hydra.getBaseDamageHearts() + deltaHearts));
    }

    private static int removeNearestHydra(CommandSourceStack source) {
        HydraEntity hydra = nearestAny(source, 256);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix] No hay Hydra/cadáver dentro de 256 bloques."));
            return 0;
        }
        int id = hydra.getId();
        hydra.discard();
        HydraDiagnostics.event("COMMAND", "OP removed Hydra/corpse #" + id);
        source.sendSuccess(() -> Component.literal("[BossMystrix] Hydra #" + id + " eliminada definitivamente.")
            .withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int clearHydras(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        int removed = 0;
        for (HydraEntity hydra : List.copyOf(HydraDiagnostics.loadedHydras())) {
            if (hydra.level() != level || hydra.isRemoved()) continue;
            hydra.discard();
            removed++;
        }
        int finalRemoved = removed;
        HydraDiagnostics.event("COMMAND", "Removed " + removed + " test Hydra(s) from " + level.dimension().location());
        source.sendSuccess(() -> Component.literal("[BossMystrix] Removed " + finalRemoved + " Hydra(s) from this dimension.")
            .withStyle(ChatFormatting.YELLOW), false);
        return removed > 0 ? 1 : 0;
    }

    private static int clearPieces(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        Vec3 center = source.getPosition();
        AABB all = new AABB(center.x - 4096, level.getMinBuildHeight() - 128, center.z - 4096,
            center.x + 4096, level.getMaxBuildHeight() + 128, center.z + 4096);

        List<HydraSeveredHeadEntity> heads = level.getEntitiesOfClass(HydraSeveredHeadEntity.class, all);
        List<HydraGroundCrackEntity> cracks = level.getEntitiesOfClass(HydraGroundCrackEntity.class, all);
        heads.forEach(Entity::discard);
        cracks.forEach(Entity::discard);

        int removed = heads.size() + cracks.size();
        HydraDiagnostics.event("COMMAND", "Removed Hydra transient pieces heads=" + heads.size()
            + " cracks=" + cracks.size() + " from " + level.dimension().location());
        source.sendSuccess(() -> Component.literal("[BossMystrix] Removed detached heads=" + heads.size()
            + " groundCracks=" + cracks.size() + ".").withStyle(ChatFormatting.YELLOW), false);
        return removed > 0 ? 1 : 0;
    }

    private static int status(CommandSourceStack source) {
        int count = 0;
        int faulted = 0;
        for (HydraEntity hydra : HydraDiagnostics.loadedHydras()) {
            if (hydra.level().isClientSide) continue;
            count++;
            if (hydra.isDebugFaulted()) faulted++;
        }
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] HydraPort=" + com.bossmystrix.hydra.HydraBootstrap.HYDRA_PORT_REVISION + " enabled=" + HydraDiagnostics.isEnabled()
            + " verbose=" + HydraDiagnostics.isVerboseEvents()
            + " perfWarn=" + HydraDiagnostics.performanceWarnMs() + "ms")
            .withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal("Folder: " + HydraDiagnostics.displayPath(HydraDiagnostics.root())), false);
        source.sendSuccess(() -> Component.literal("Session: " + HydraDiagnostics.displayPath(HydraDiagnostics.sessionLog())), false);
        int finalCount = count;
        int finalFaulted = faulted;
        source.sendSuccess(() -> Component.literal("Hydras nearby/loaded scan: " + finalCount + " | faulted=" + finalFaulted)
            .withStyle(finalFaulted > 0 ? ChatFormatting.RED : ChatFormatting.GRAY), false);
        return 1;
    }

    private static int report(CommandSourceStack source) {
        HydraDiagnostics.HealthReport report = HydraDiagnostics.runHealthCheck(source.getServer(), true);
        ChatFormatting color = report.ok() ? ChatFormatting.GREEN : ChatFormatting.RED;
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Health check " + (report.ok() ? "PASS" : "FAIL")
            + " | errors=" + report.errors() + " warnings=" + report.warnings() + " passed=" + report.passed())
            .withStyle(color), false);
        if (report.file() != null)
            source.sendSuccess(() -> Component.literal("Report: " + HydraDiagnostics.displayPath(report.file())), false);
        return report.ok() ? 1 : 0;
    }

    private static int dump(CommandSourceStack source) {
        HydraEntity hydra = nearest(source, 96);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix Debug] No Hydra found within 96 blocks."));
            return 0;
        }
        Path file = HydraDiagnostics.writeSnapshot(hydra, "command");
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId()
            + " health=" + String.format("%.1f/%.1f", hydra.getHealth(), hydra.getMaxHealth())
            + " headsMask=" + hydra.getHeadMask()
            + " faulted=" + hydra.isDebugFaulted()).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal("Snapshot: " + HydraDiagnostics.displayPath(file)), false);
        String compact = hydra.debugCompact();
        source.sendSuccess(() -> Component.literal(compact).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int anim(CommandSourceStack source) {
        HydraEntity hydra = nearest(source, 96);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix Debug] No Hydra found within 96 blocks."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId() + " animation state")
            .withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal(hydra.debugAnimationState()).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int animReset(CommandSourceStack source) {
        HydraEntity hydra = nearest(source, 96);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix Debug] No Hydra found within 96 blocks."));
            return 0;
        }
        if (!hydra.isAlive()) {
            source.sendFailure(Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId() + " is not alive; death animation is not reset."));
            return 0;
        }
        hydra.resetAnimationOverlays();
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId()
            + " transient overlays reset; body/head1..5/tail base animations restored.")
            .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int heads(CommandSourceStack source) {
        HydraEntity hydra = nearest(source, 96);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix Debug] No Hydra found within 96 blocks."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId() + " per-head state")
            .withStyle(ChatFormatting.AQUA), false);
        for (String line : hydra.debugHeadState().split("\\R"))
            source.sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int hitboxes(CommandSourceStack source) {
        HydraEntity hydra = nearest(source, 96);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix Debug] No Hydra found within 96 blocks."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId()
            + " multipart hitboxes " + hydra.multipartActiveCount() + "/" + hydra.multipartExpectedCount())
            .withStyle(hydra.multipartActiveCount() == hydra.multipartExpectedCount() ? ChatFormatting.GREEN : ChatFormatting.RED), false);
        source.sendSuccess(() -> Component.literal("Enable F3+B: R13 proxies are renderer-visible (but Noop-rendered), so vanilla debug boxes must appear on body/head/neck/tail; torso uses 3 animated longitudinal boxes and hits route to the Hydra.")
            .withStyle(ChatFormatting.GRAY), false);
        for (String line : hydra.debugMultipartState().split("\\R"))
            source.sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.DARK_GRAY), false);
        return hydra.multipartActiveCount() == hydra.multipartExpectedCount() ? 1 : 0;
    }

    private static int severed(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        Vec3 center = source.getPosition();
        AABB box = new AABB(center.x - 256, level.getMinBuildHeight() - 64, center.z - 256,
            center.x + 256, level.getMaxBuildHeight() + 64, center.z + 256);
        List<HydraSeveredHeadEntity> heads = level.getEntitiesOfClass(HydraSeveredHeadEntity.class, box);
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Detached Hydra heads=" + heads.size())
            .withStyle(ChatFormatting.AQUA), false);
        if (heads.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No severed heads within 256 blocks.").withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        for (HydraSeveredHeadEntity head : heads)
            source.sendSuccess(() -> Component.literal(head.debugPhysics()).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int spawnSeveredTest(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        Vec3 origin = source.getPosition().add(0.0, 6.0, 0.0);
        HydraSeveredHeadEntity head = new HydraSeveredHeadEntity(ModEntities.SEVERED_HEAD, level);
        head.setPos(origin.x, origin.y, origin.z);
        head.setYRot(0.0f);
        head.setDeltaMovement(0.25, 0.40, 0.0);
        level.addFreshEntity(head);
        HydraDiagnostics.event("HEAD_ENTITY", "Spawned R13 severed-head physics test #" + head.getId()
            + " pos=" + fmt(origin) + " vel=0.250,0.400,0.000");
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Spawned detached-head physics test #"
            + head.getId() + " six blocks above you. Use /bossmystrix debug severed to watch it fall.")
            .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        return 1;
    }

    private static int sound(CommandSourceStack source, SoundEvent event, float volume, String label) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception ex) {
            source.sendFailure(Component.literal("[BossMystrix Debug] Sound test must be used by a player."));
            return 0;
        }
        source.getLevel().playSound(null, player.getX(), player.getY(), player.getZ(), event, SoundSource.HOSTILE, volume, 1.0f);
        HydraDiagnostics.event("SOUND_TEST", player.getGameProfile().getName() + " tested " + event.getLocation()
            + " volume=" + volume + " category=HOSTILE");
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Played " + label + " (" + event.getLocation()
            + ") at your position, HOSTILE volume=" + volume + ".").withStyle(ChatFormatting.LIGHT_PURPLE), false);
        return 1;
    }

    private static int errors(CommandSourceStack source) {
        List<HydraDiagnostics.ErrorSummary> errors = HydraDiagnostics.recentErrors();
        if (errors.isEmpty()) {
            source.sendSuccess(() -> Component.literal("[BossMystrix Debug] No runtime Hydra errors recorded this session.")
                .withStyle(ChatFormatting.GREEN), false);
            return 1;
        }
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Recent errors (newest first):")
            .withStyle(ChatFormatting.RED), false);
        for (HydraDiagnostics.ErrorSummary error : errors.subList(0, Math.min(8, errors.size()))) {
            source.sendSuccess(() -> Component.literal(error.id() + " [" + error.category() + "] " + error.message()
                + " -> " + HydraDiagnostics.displayPath(error.file())).withStyle(ChatFormatting.GRAY), false);
        }
        return 1;
    }

    private static int recover(CommandSourceStack source) {
        HydraEntity hydra = nearest(source, 96);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix Debug] No Hydra found within 96 blocks."));
            return 0;
        }
        if (!hydra.isDebugFaulted()) {
            source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId() + " is not faulted."), false);
            return 1;
        }
        hydra.clearDebugFault();
        HydraDiagnostics.event("RECOVER", "Hydra #" + hydra.getId() + " manually recovered from debug quarantine.");
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Hydra #" + hydra.getId() + " recovered; combat logic re-enabled.")
            .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int recoil(CommandSourceStack source, boolean big) {
        HydraEntity hydra = nearest(source, 96);
        if (hydra == null) {
            source.sendFailure(Component.literal("[BossMystrix Debug] No Hydra found within 96 blocks."));
            return 0;
        }
        hydra.pulseShake(32, big ? 1.0f : 0.5f, 4);
        HydraDiagnostics.event("RECOIL_TEST", "Hydra #" + hydra.getId() + " forced " + (big ? "BIG" : "SMALL") + " recoil test radius=32");
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] " + (big ? "BIG" : "SMALL")
            + " recoil emitted from Hydra #" + hydra.getId() + ". Stand within 32 blocks.")
            .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        return 1;
    }

    private static int watch(CommandSourceStack source, boolean enabled) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception ex) {
            source.sendFailure(Component.literal("[BossMystrix Debug] /watch must be used by a player."));
            return 0;
        }
        HydraDiagnostics.setWatcher(player, enabled);
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Chat event watch " + (enabled ? "enabled" : "disabled") + ".")
            .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int verbose(CommandSourceStack source, boolean enabled) {
        HydraDiagnostics.setVerboseEvents(enabled);
        source.sendSuccess(() -> Component.literal("[BossMystrix Debug] Verbose event logging " + (enabled ? "enabled" : "disabled") + ".")
            .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static HydraEntity nearestAny(CommandSourceStack source, double radius) {
        ServerLevel level = source.getLevel();
        Vec3 p = source.getPosition();
        return level.getEntitiesOfClass(HydraEntity.class, new AABB(p, p).inflate(radius), e -> !e.isRemoved())
            .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
    }

    private static HydraEntity nearest(CommandSourceStack source, double radius) {
        ServerLevel level = source.getLevel();
        Vec3 p = source.getPosition();
        return level.getEntitiesOfClass(HydraEntity.class, new AABB(p, p).inflate(radius), e -> e.isAlive() || e.isDebugFaulted())
            .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
    }

    private static String fmt(Vec3 p) {
        return String.format("(%.2f, %.2f, %.2f)", p.x, p.y, p.z);
    }

    private HydraDebugCommands() {}
}
