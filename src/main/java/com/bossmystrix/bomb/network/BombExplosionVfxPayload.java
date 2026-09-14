package com.bossmystrix.bomb.network;

import com.bossmystrix.Bossmystrix;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** One packet per detonation; all debris/rings are generated locally by the client afterwards. */
public record BombExplosionVfxPayload(
    double x,
    double y,
    double z,
    int radiusMilli,
    int seed,
    boolean submerged
) implements CustomPacketPayload {
    public static final Type<BombExplosionVfxPayload> TYPE = new Type<>(Bossmystrix.id("bomb_explosion_vfx"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BombExplosionVfxPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeDouble(value.x);
            buf.writeDouble(value.y);
            buf.writeDouble(value.z);
            buf.writeInt(value.radiusMilli);
            buf.writeInt(value.seed);
            buf.writeBoolean(value.submerged);
        },
        buf -> new BombExplosionVfxPayload(
            buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt(), buf.readInt(), buf.readBoolean())
    );

    public static BombExplosionVfxPayload of(double x, double y, double z, double radius, int seed, boolean submerged) {
        return new BombExplosionVfxPayload(
            x, y, z,
            Math.round((float)Math.max(1.0, Math.min(64.0, radius)) * 1000.0f),
            seed, submerged
        );
    }

    public float radius() {
        return Math.max(1.0f, Math.min(64.0f, radiusMilli / 1000.0f));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
