package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Legacy one-shot S2C marker retained for protocol compatibility; R39 Hydra orbs self-identify by entity type. */
public record HydraProjectileVfxPayload(int projectileId) implements CustomPacketPayload {
    public static final Type<HydraProjectileVfxPayload> TYPE =
        new Type<>(HydraBootstrap.id("hydra_projectile_vfx"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HydraProjectileVfxPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, HydraProjectileVfxPayload::projectileId,
        HydraProjectileVfxPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
