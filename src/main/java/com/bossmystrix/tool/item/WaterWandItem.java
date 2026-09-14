package com.bossmystrix.tool.item;

import com.bossmystrix.bomb.config.BombRuntimeConfigManager;
import com.bossmystrix.bomb.entity.BombEntity;
import com.bossmystrix.bomb.registry.BombEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * OP arena bomb-placement wand.
 *
 * Registry id stays {@code bossmystrix:water_wand} for backwards compatibility with existing
 * worlds/resources and the established command {@code /bossmystrix wand agua}.
 *
 * - Right click air: places a bomb 5.5 blocks in front of the operator.
 * - Right click a block face: places a bomb centered in the adjacent block position.
 */
public final class WaterWandItem extends Item {
    private static final double AIR_PLACE_DISTANCE = 5.5D;

    public WaterWandItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) return InteractionResultHolder.sidedSuccess(stack, true);
        if (!(player instanceof ServerPlayer serverPlayer) || !serverPlayer.hasPermissions(2)) {
            player.displayClientMessage(Component.literal("[BossMystrix] Esta varita es solo para administradores.")
                .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }

        Vec3 target = serverPlayer.getEyePosition().add(serverPlayer.getLookAngle().scale(AIR_PLACE_DISTANCE));
        boolean placed = placeBomb(serverPlayer.serverLevel(), serverPlayer, target, serverPlayer.getYRot());
        return placed ? InteractionResultHolder.success(stack) : InteractionResultHolder.fail(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide()) return InteractionResult.sidedSuccess(true);
        if (!(context.getPlayer() instanceof ServerPlayer player) || !player.hasPermissions(2)) {
            if (context.getPlayer() != null) {
                context.getPlayer().displayClientMessage(Component.literal("[BossMystrix] Esta varita es solo para administradores.")
                    .withStyle(ChatFormatting.RED), true);
            }
            return InteractionResult.FAIL;
        }
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.FAIL;

        var targetBlock = context.getClickedPos().relative(context.getClickedFace());
        Vec3 target = new Vec3(targetBlock.getX() + 0.5D, targetBlock.getY(), targetBlock.getZ() + 0.5D);
        return placeBomb(serverLevel, player, target, player.getYRot())
            ? InteractionResult.SUCCESS
            : InteractionResult.FAIL;
    }

    private static boolean placeBomb(ServerLevel level, ServerPlayer player, Vec3 target, float yaw) {
        BombEntity bomb = new BombEntity(BombEntities.BOMB, level);
        bomb.moveTo(target.x, target.y, target.z, yaw, 0.0F);

        if (!level.addFreshEntity(bomb)) {
            player.displayClientMessage(Component.literal("[BossMystrix] No se pudo colocar la Bomba.")
                .withStyle(ChatFormatting.RED), true);
            return false;
        }

        var cfg = BombRuntimeConfigManager.get();
        player.displayClientMessage(Component.literal("[BossMystrix] Bomba #" + bomb.getId()
                + " colocada (x3, radio " + fmt(cfg.radius())
                + ", tiempo " + fmt(cfg.fuseSeconds()) + "s).")
            .withStyle(ChatFormatting.DARK_GRAY), true);
        return true;
    }

    private static String fmt(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.0001D) {
            return Long.toString(Math.round(value));
        }
        return String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
