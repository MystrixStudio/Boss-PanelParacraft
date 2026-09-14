package com.bossmystrix.dragon.network;

import com.bossmystrix.Bossmystrix;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record DragonControlActionPayload(int dragonId, int actionId) implements CustomPacketPayload {
    public static final Type<DragonControlActionPayload> TYPE = new Type<>(Bossmystrix.id("dragon_control_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DragonControlActionPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, DragonControlActionPayload::dragonId,
        ByteBufCodecs.INT, DragonControlActionPayload::actionId,
        DragonControlActionPayload::new
    );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
