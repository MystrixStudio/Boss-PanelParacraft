package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: asks an operator client to open the panel for one concrete Hydra entity id. */
public record HydraControlOpenPayload(int hydraId) implements CustomPacketPayload {
    public static final Type<HydraControlOpenPayload> TYPE = new Type<>(HydraBootstrap.id("hydra_control_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HydraControlOpenPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, HydraControlOpenPayload::hydraId,
        HydraControlOpenPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
