package com.bossmystrix.dragon.network;

import com.bossmystrix.Bossmystrix;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record DragonControlOpenPayload(int dragonId) implements CustomPacketPayload {
    public static final Type<DragonControlOpenPayload> TYPE = new Type<>(Bossmystrix.id("dragon_control_open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DragonControlOpenPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, DragonControlOpenPayload::dragonId,
        DragonControlOpenPayload::new
    );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
