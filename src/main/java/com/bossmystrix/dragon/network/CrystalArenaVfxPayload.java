package com.bossmystrix.dragon.network;

import com.bossmystrix.Bossmystrix;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Position-aware Crystal arena telegraph/impact event.
 *
 * Coordinates/radius are encoded as milliblocks so the packet remains deterministic and avoids
 * depending on registry codecs for primitive doubles. Gameplay always remains server-authoritative;
 * this packet is client presentation only (ground render, Veil light, camera/post FX).
 */
public record CrystalArenaVfxPayload(
    int dragonId,
    int effectId,
    int stage,
    int style,
    int xMilli,
    int yMilli,
    int zMilli,
    int radiusMilli,
    int durationTicks,
    int intensityPermille
) implements CustomPacketPayload {
    public static final int WARNING = 0;
    public static final int IMPACT = 1;
    public static final int SAFE = 2;

    public static final int STYLE_DANGER = 0;
    public static final int STYLE_SAFE = 1;
    public static final int STYLE_LINE = 2;
    public static final int STYLE_MINE = 3;
    public static final int STYLE_OVERCHARGED = 4;

    public static final Type<CrystalArenaVfxPayload> TYPE = new Type<>(Bossmystrix.id("crystal_arena_vfx"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CrystalArenaVfxPayload> CODEC = new StreamCodec<>() {
        @Override
        public CrystalArenaVfxPayload decode(RegistryFriendlyByteBuf buf) {
            return new CrystalArenaVfxPayload(
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readInt(), buf.readInt()
            );
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, CrystalArenaVfxPayload value) {
            buf.writeInt(value.dragonId());
            buf.writeInt(value.effectId());
            buf.writeInt(value.stage());
            buf.writeInt(value.style());
            buf.writeInt(value.xMilli());
            buf.writeInt(value.yMilli());
            buf.writeInt(value.zMilli());
            buf.writeInt(value.radiusMilli());
            buf.writeInt(value.durationTicks());
            buf.writeInt(value.intensityPermille());
        }
    };

    public static CrystalArenaVfxPayload of(int dragonId, int effectId, int stage, int style,
                                             double x, double y, double z, double radius,
                                             int durationTicks, float intensity) {
        return new CrystalArenaVfxPayload(
            dragonId,
            effectId,
            stage,
            style,
            (int)Math.round(x * 1000.0),
            (int)Math.round(y * 1000.0),
            (int)Math.round(z * 1000.0),
            (int)Math.round(Math.max(0.25, radius) * 1000.0),
            Math.max(2, Math.min(240, durationTicks)),
            Math.round(Math.max(0.05f, Math.min(3.0f, intensity)) * 1000.0f)
        );
    }

    public double x() { return xMilli / 1000.0; }
    public double y() { return yMilli / 1000.0; }
    public double z() { return zMilli / 1000.0; }
    public double radius() { return Math.max(0.25, radiusMilli / 1000.0); }
    public float intensity() { return Math.max(0.05f, Math.min(3.0f, intensityPermille / 1000.0f)); }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
