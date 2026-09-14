package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: one discrete SPACE-key mash attempt while a Hydra stun is active. */
public record HydraStunMashPayload() implements CustomPacketPayload {
    public static final HydraStunMashPayload INSTANCE = new HydraStunMashPayload();
    public static final Type<HydraStunMashPayload> TYPE =
        new Type<>(HydraBootstrap.id("hydra_stun_mash"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HydraStunMashPayload> CODEC =
        StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
