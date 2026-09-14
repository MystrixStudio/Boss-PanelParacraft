package com.bossmystrix.dragon.network;

import com.bossmystrix.Bossmystrix;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * World-space Thunder Dragon VFX packet. Coordinates are explicit so the client can render
 * beams, meteor columns and expanding impact rings without spawning Minecraft particles.
 */
public record ThunderRenderVfxPayload(
    int dragonId,
    int effectId,
    double startX, double startY, double startZ,
    double endX, double endY, double endZ,
    int durationTicks,
    int intensityPermille,
    int seed
) implements CustomPacketPayload {
    public static final int BEAM = 1;
    public static final int PROJECTILE = 2;
    public static final int METEOR_WARNING = 3;
    public static final int METEOR_IMPACT = 4;
    public static final int LANDING_IMPACT = 5;
    public static final int PROJECTILE_IMPACT = 6;
    public static final int REALITY_LIFT = 7;
    public static final int REALITY_DROP = 8;
    public static final int RAGE_CORE = 9;
    public static final int RAGE_PROJECTILE = 10;
    public static final int REALITY_PILLAR = 11;
    public static final int REALITY_COLLAPSE = 12;
    // R83 high-fidelity purple/blue reality-lightning geometry effects.
    public static final int ARC_LANCE = 13;
    public static final int GROUND_GLYPH = 14;
    public static final int GRAVITY_FIELD = 15;
    public static final int REALITY_RIFT = 16;
    public static final int THUNDER_WEB = 17;
    public static final int ORBITAL_HALO = 18;
    public static final int PRISM_CROSS = 19;
    public static final int VOID_WALL = 20;
    public static final int NOVA_SPHERE = 21;
    public static final int REALITY_WAVE = 22;
    public static final int SKY_PRISON = 23;
    public static final int DIMENSION_SHARD = 24;
    public static final int ENERGY_TORNADO = 25;
    public static final int CATACLYSM_CORE = 26;

    public static final Type<ThunderRenderVfxPayload> TYPE = new Type<>(Bossmystrix.id("thunder_render_vfx"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ThunderRenderVfxPayload> CODEC = StreamCodec.of(
        (buf, value) -> {
            buf.writeInt(value.dragonId);
            buf.writeInt(value.effectId);
            buf.writeDouble(value.startX); buf.writeDouble(value.startY); buf.writeDouble(value.startZ);
            buf.writeDouble(value.endX); buf.writeDouble(value.endY); buf.writeDouble(value.endZ);
            buf.writeInt(value.durationTicks);
            buf.writeInt(value.intensityPermille);
            buf.writeInt(value.seed);
        },
        buf -> new ThunderRenderVfxPayload(
            buf.readInt(), buf.readInt(),
            buf.readDouble(), buf.readDouble(), buf.readDouble(),
            buf.readDouble(), buf.readDouble(), buf.readDouble(),
            buf.readInt(), buf.readInt(), buf.readInt())
    );

    public static ThunderRenderVfxPayload of(int dragonId, int effectId,
                                              double sx, double sy, double sz,
                                              double ex, double ey, double ez,
                                              int durationTicks, float intensity, int seed) {
        return new ThunderRenderVfxPayload(dragonId, effectId,
            sx, sy, sz, ex, ey, ez,
            Math.max(2, Math.min(200, durationTicks)),
            Math.round(Math.max(0.05f, Math.min(3.0f, intensity)) * 1000.0f), seed);
    }

    public float intensity() {
        return Math.max(0.05f, Math.min(3.0f, intensityPermille / 1000.0f));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
