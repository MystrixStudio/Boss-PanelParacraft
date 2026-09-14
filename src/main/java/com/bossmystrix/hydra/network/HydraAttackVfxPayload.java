package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * One-shot S2C visual event for Hydra attack lighting.
 *
 * <p>The server sends this only when an attack changes state. The client owns the animation
 * afterwards, so there is no per-tick network traffic for Veil lights.</p>
 */
public record HydraAttackVfxPayload(
    int effectId,
    int hydraId,
    int variant,
    int durationTicks,
    int intensityPermille
) implements CustomPacketPayload {

    public static final int BITE = 1;
    public static final int STOMP = 2;
    public static final int TAIL = 3;
    public static final int LEAP = 4;
    public static final int FLAMETHROWER = 5;
    public static final int LANDING = 6;
    public static final int ROAR = 7;
    public static final int SUMMON = 8;
    public static final int FIREBALL_CHARGE = 9;
    public static final int HEAD_BREAK = 10;
    public static final int DEATH = 11;

    public static final Type<HydraAttackVfxPayload> TYPE =
        new Type<>(HydraBootstrap.id("hydra_attack_vfx"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HydraAttackVfxPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, HydraAttackVfxPayload::effectId,
        ByteBufCodecs.INT, HydraAttackVfxPayload::hydraId,
        ByteBufCodecs.INT, HydraAttackVfxPayload::variant,
        ByteBufCodecs.INT, HydraAttackVfxPayload::durationTicks,
        ByteBufCodecs.INT, HydraAttackVfxPayload::intensityPermille,
        HydraAttackVfxPayload::new
    );

    public static HydraAttackVfxPayload of(int effectId, int hydraId, int variant, int durationTicks, float intensity) {
        return new HydraAttackVfxPayload(
            effectId,
            hydraId,
            variant,
            Math.max(2, Math.min(120, durationTicks)),
            Math.round(Math.max(0.05f, Math.min(1.50f, intensity)) * 1000.0f)
        );
    }

    public float intensity() {
        return Math.max(0.05f, Math.min(1.50f, intensityPermille / 1000.0f));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
