package com.bossmystrix.submarine.network;

import com.bossmystrix.submarine.SubmarineBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: opens the owner-only storage panel for one submarine. */
public record SubmarineStorageOpenPayload(int submarineId) implements CustomPacketPayload {
    public static final Type<SubmarineStorageOpenPayload> TYPE = new Type<>(SubmarineBootstrap.id("submarine_storage_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SubmarineStorageOpenPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, SubmarineStorageOpenPayload::submarineId,
        SubmarineStorageOpenPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
