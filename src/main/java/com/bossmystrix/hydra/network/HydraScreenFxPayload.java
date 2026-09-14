package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Small S2C request for short-lived Hydra post-processing effects.
 * Intensity is encoded as permille to keep the wire format dependency-free.
 */
public record HydraScreenFxPayload(int effectId, int durationTicks, int intensityPermille)
    implements CustomPacketPayload {

    public static final int EFFECT_IMPACT = 1;
    public static final int EFFECT_CORRUPTION = 2;
    public static final int EFFECT_HEAT = 3;

    public static final Type<HydraScreenFxPayload> TYPE =
        new Type<>(HydraBootstrap.id("hydra_screen_fx"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HydraScreenFxPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, HydraScreenFxPayload::effectId,
        ByteBufCodecs.INT, HydraScreenFxPayload::durationTicks,
        ByteBufCodecs.INT, HydraScreenFxPayload::intensityPermille,
        HydraScreenFxPayload::new
    );

    public static HydraScreenFxPayload impact(int durationTicks, float intensity) {
        return new HydraScreenFxPayload(EFFECT_IMPACT, durationTicks, encodeIntensity(intensity));
    }

    public static HydraScreenFxPayload corruption(int durationTicks, float intensity) {
        return new HydraScreenFxPayload(EFFECT_CORRUPTION, durationTicks, encodeIntensity(intensity));
    }

    public static HydraScreenFxPayload heat(int durationTicks, float intensity) {
        return new HydraScreenFxPayload(EFFECT_HEAT, durationTicks, encodeIntensity(intensity));
    }

    public float intensity() {
        return Math.max(0.0f, Math.min(1.35f, intensityPermille / 1000.0f));
    }

    private static int encodeIntensity(float intensity) {
        return Math.round(Math.max(0.0f, Math.min(1.35f, intensity)) * 1000.0f);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
