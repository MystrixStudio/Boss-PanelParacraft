package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: one validated operator action against one Hydra entity. */
public record HydraControlActionPayload(int hydraId, int actionId) implements CustomPacketPayload {
    public static final Type<HydraControlActionPayload> TYPE = new Type<>(HydraBootstrap.id("hydra_control_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HydraControlActionPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, HydraControlActionPayload::hydraId,
        ByteBufCodecs.INT, HydraControlActionPayload::actionId,
        HydraControlActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
