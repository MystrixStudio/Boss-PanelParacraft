package com.bossmystrix.submarine.item;

import com.bossmystrix.submarine.SubmarineColor;
import com.bossmystrix.submarine.entity.SubmarineCapsuleProjectile;
import com.bossmystrix.submarine.config.SubmarineSpeedConfigManager;
import com.bossmystrix.submarine.registry.SubmarineEntities;
import com.bossmystrix.submarine.ui.SubmarineMessages;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Throwable deployment capsule. Its item type permanently identifies the submarine paint. */
public final class SubmarineCapsuleItem extends Item {
    private final SubmarineColor color;

    public SubmarineCapsuleItem(Properties properties, SubmarineColor color) {
        super(properties);
        this.color = color;
    }

    public SubmarineColor color() {
        return color;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && !SubmarineSpeedConfigManager.isUsageEnabled()) {
            player.displayClientMessage(SubmarineMessages.error(
                "El uso global de submarinos está deshabilitado por un administrador."), true);
            return InteractionResultHolder.fail(stack);
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.5f,
            0.8f / (level.getRandom().nextFloat() * 0.4f + 0.8f));

        if (!level.isClientSide) {
            SubmarineCapsuleProjectile projectile = new SubmarineCapsuleProjectile(
                SubmarineEntities.SUBMARINE_CAPSULE_PROJECTILE, player, level);
            projectile.setItem(stack.copyWithCount(1));

            // Short deployment toss: the capsule stays visually close to the player who threw it.
            Vec3 look = player.getLookAngle();
            Vec3 casterOrigin = player.position();
            Vec3 start = casterOrigin.add(look.scale(1.0)).add(0.0, 1.35, 0.0);
            Vec3 target = casterOrigin.add(look.scale(4.0)).add(0.0, 3.0, 0.0);
            Vec3 direction = target.subtract(start).normalize();
            projectile.setPos(start.x, start.y, start.z);
            projectile.setDeltaMovement(direction.scale(0.55));
            level.addFreshEntity(projectile);
        }

        player.awardStat(Stats.ITEM_USED.get(this));
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
