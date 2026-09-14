package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C authoritative state for the shockwave mash-to-escape stun.
 * activeFlag is encoded as an int to keep the codec identical across the 1.21.1 Fabric mappings.
 */
public record HydraStunStatePayload(int activeFlag, int presses, int requiredPresses)
    implements CustomPacketPayload {

    public static final Type<HydraStunStatePayload> TYPE =
        new Type<>(HydraBootstrap.id("hydra_stun_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HydraStunStatePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, HydraStunStatePayload::activeFlag,
        ByteBufCodecs.INT, HydraStunStatePayload::presses,
        ByteBufCodecs.INT, HydraStunStatePayload::requiredPresses,
        HydraStunStatePayload::new
    );

    public static HydraStunStatePayload active(int presses, int requiredPresses) {
        return new HydraStunStatePayload(1, Math.max(0, presses), Math.max(1, requiredPresses));
    }

    public static HydraStunStatePayload released(int requiredPresses) {
        int required = Math.max(1, requiredPresses);
        return new HydraStunStatePayload(0, required, required);
    }

    public boolean active() {
        return activeFlag != 0;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
