package com.bossmystrix.submarine.network;

import com.bossmystrix.submarine.SubmarineBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: owner requests storing one deployed submarine back into its colored capsule. */
public record SubmarineStorePayload(int submarineId) implements CustomPacketPayload {
    public static final Type<SubmarineStorePayload> TYPE = new Type<>(SubmarineBootstrap.id("submarine_store"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SubmarineStorePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, SubmarineStorePayload::submarineId,
        SubmarineStorePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
