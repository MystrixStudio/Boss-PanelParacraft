package com.bossmystrix.hydra.network;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S live operator stat edit. Values are encoded as milli-units to avoid float codec/version
 * ambiguity on the wire. The server remains authoritative and clamps every requested value.
 */
public record HydraControlStatPayload(int hydraId, int statId, int valueMilli) implements CustomPacketPayload {
    public static final int MAX_HEALTH_HEARTS = 1;
    public static final int CURRENT_HEALTH_HEARTS = 2;
    public static final int BASE_DAMAGE_HEARTS = 3;
    public static final int SUMMON_HEALTH_SCALE = 4;
    public static final int SUMMON_DAMAGE_SCALE = 5;
    public static final int SUMMON_ARMOR_SCALE = 6;
    public static final int ROAR_IMPULSE = 7;

    public static final Type<HydraControlStatPayload> TYPE =
        new Type<>(HydraBootstrap.id("hydra_control_stat"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HydraControlStatPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, HydraControlStatPayload::hydraId,
        ByteBufCodecs.INT, HydraControlStatPayload::statId,
        ByteBufCodecs.INT, HydraControlStatPayload::valueMilli,
        HydraControlStatPayload::new
    );

    public static HydraControlStatPayload of(int hydraId, int statId, float value) {
        return new HydraControlStatPayload(hydraId, statId, Math.round(value * 1000.0f));
    }

    public float value() {
        return valueMilli / 1000.0f;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
