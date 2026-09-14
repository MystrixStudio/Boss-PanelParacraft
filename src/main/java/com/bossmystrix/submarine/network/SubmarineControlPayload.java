package com.bossmystrix.submarine.network;

import com.bossmystrix.submarine.SubmarineBootstrap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S rider controls for the server-authoritative submarine. */
public record SubmarineControlPayload(
    int submarineId,
    int forwardMilli,
    int turnMilli,
    int pitchCentiDegrees,
    int flags
) implements CustomPacketPayload {
    private static final int FLAG_JUMP = 1;
    private static final int FLAG_SNEAK = 2;

    public static final Type<SubmarineControlPayload> TYPE =
        new Type<>(SubmarineBootstrap.id("submarine_control"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SubmarineControlPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, SubmarineControlPayload::submarineId,
        ByteBufCodecs.INT, SubmarineControlPayload::forwardMilli,
        ByteBufCodecs.INT, SubmarineControlPayload::turnMilli,
        ByteBufCodecs.INT, SubmarineControlPayload::pitchCentiDegrees,
        ByteBufCodecs.INT, SubmarineControlPayload::flags,
        SubmarineControlPayload::new
    );

    public static SubmarineControlPayload of(int entityId, float forward, float turn, boolean jump, boolean sneak, float pitch) {
        int encodedFlags = (jump ? FLAG_JUMP : 0) | (sneak ? FLAG_SNEAK : 0);
        return new SubmarineControlPayload(
            entityId,
            Math.round(clamp(forward, -1.0f, 1.0f) * 1000.0f),
            Math.round(clamp(turn, -1.0f, 1.0f) * 1000.0f),
            Math.round(clamp(pitch, -90.0f, 90.0f) * 100.0f),
            encodedFlags
        );
    }

    public float forward() { return clamp(forwardMilli / 1000.0f, -1.0f, 1.0f); }
    public float turn() { return clamp(turnMilli / 1000.0f, -1.0f, 1.0f); }
    public float pitch() { return clamp(pitchCentiDegrees / 100.0f, -90.0f, 90.0f); }
    public boolean jump() { return (flags & FLAG_JUMP) != 0; }
    public boolean sneak() { return (flags & FLAG_SNEAK) != 0; }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
