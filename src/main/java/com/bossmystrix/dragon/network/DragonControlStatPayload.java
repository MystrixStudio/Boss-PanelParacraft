package com.bossmystrix.dragon.network;

import com.bossmystrix.Bossmystrix;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S live Dragon boss stat edit. Uses doubles so the panel has no arbitrary numeric ceiling. */
public record DragonControlStatPayload(int dragonId, int statId, double value) implements CustomPacketPayload {
    public static final int MAX_HEALTH = 1;
    public static final int CURRENT_HEALTH = 2;
    public static final int ATTACK_DAMAGE = 3;
    public static final int FLIGHT_HEIGHT = 4;
    public static final int FLIGHT_SPEED = 5;
    public static final int ORBIT_RADIUS = 6;

    public static final Type<DragonControlStatPayload> TYPE = new Type<>(Bossmystrix.id("dragon_control_stat"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DragonControlStatPayload> CODEC = new StreamCodec<>() {
        @Override
        public DragonControlStatPayload decode(RegistryFriendlyByteBuf buf) {
            return new DragonControlStatPayload(buf.readInt(), buf.readInt(), buf.readDouble());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, DragonControlStatPayload value) {
            buf.writeInt(value.dragonId());
            buf.writeInt(value.statId());
            buf.writeDouble(value.value());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
