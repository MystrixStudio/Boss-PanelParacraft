package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Tiny S2C event packet used for the Hydra's global spotted-roar disruption.
 * The effect itself is intentionally parameter-free so every client receives
 * exactly the same authored camera-shake pulse.
 */
public record HydraRoarPayload() implements CustomPacketPayload {
    public static final HydraRoarPayload INSTANCE = new HydraRoarPayload();
    public static final Type<HydraRoarPayload> TYPE = new Type<>(HydraBootstrap.id("hydra_roar_effect"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HydraRoarPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
