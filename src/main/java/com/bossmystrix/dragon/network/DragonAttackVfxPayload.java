package com.bossmystrix.dragon.network;

import com.bossmystrix.Bossmystrix;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** One-shot client VFX event. Gameplay remains authoritative on the server. */
public record DragonAttackVfxPayload(
    int dragonId,
    int dragonKind,
    int effectId,
    int durationTicks,
    int intensityPermille
) implements CustomPacketPayload {
    public static final int WAKE = 1;
    public static final int BREATH = 2;
    public static final int PROJECTILE = 3;
    public static final int BITE = 4;
    public static final int SPECIAL = 5;
    public static final int DIVE = 6;
    public static final int GROUND_WALK = 7;
    public static final int GROUND_SPRINT = 8;
    public static final int DIVE_IMPACT = 9;
    /** Authored heavy footfall while the Crystal formation-breaker is moving. */
    public static final int FOOTSTEP_WALK = 10;
    public static final int FOOTSTEP_SPRINT = 11;
    /** Randomized Hydra-style radial ground detonation spawned from a Crystal footfall. */
    public static final int STOMP_BURST = 12;
    /** Direct body contact during the committed charge. */
    public static final int CHARGE_CONTACT = 13;
    /** R57 Crystal raid techniques. */
    public static final int BARRAGE_CHARGE = 14;
    public static final int BARRAGE_VOLLEY = 15;
    public static final int REPULSION = 16;
    public static final int METEOR_AFTERSHOCK = 17;
    public static final int MEGA_STOMP = 18;
    /** R58 expanded Crystal arsenal. */
    public static final int METEOR_STORM = 19;
    public static final int CROSSFIRE = 20;
    public static final int CARPET_BOMB = 21;
    public static final int HUNTER_BURST = 22;
    public static final int CRYSTAL_NOVA = 23;
    public static final int SPIRAL_STORM = 24;
    /** R59 arena-control arsenal. */
    public static final int SKYFALL_BARRAGE = 25;
    public static final int SAFE_ZONE_COLLAPSE = 26;
    public static final int SECTOR_COLLAPSE = 27;
    public static final int CLOSING_RING = 28;
    public static final int FAULT_LINES = 29;
    public static final int ROTATING_CROSS = 30;
    public static final int MOVING_WALL = 31;
    public static final int GRID_EXECUTION = 32;
    public static final int CRYSTAL_MINES = 33;
    public static final int CATACLYSM = 34;
    /** Thunder Dragon render/shader events (no particle dependency). */
    public static final int THUNDER_RUN_STEP = 35;
    public static final int THUNDER_METEOR = 36;
    public static final int THUNDER_LANDING = 37;
    public static final int THUNDER_BEAM = 38;
    public static final int THUNDER_MULTISHOT = 39;
    public static final int THUNDER_RAGE = 40;
    public static final int THUNDER_REALITY = 41;
    public static final int THUNDER_SKY_RAIN = 42;
    public static final int THUNDER_REALITY_CROWN = 43;

    public static final Type<DragonAttackVfxPayload> TYPE = new Type<>(Bossmystrix.id("dragon_attack_vfx"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DragonAttackVfxPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.INT, DragonAttackVfxPayload::dragonId,
        ByteBufCodecs.INT, DragonAttackVfxPayload::dragonKind,
        ByteBufCodecs.INT, DragonAttackVfxPayload::effectId,
        ByteBufCodecs.INT, DragonAttackVfxPayload::durationTicks,
        ByteBufCodecs.INT, DragonAttackVfxPayload::intensityPermille,
        DragonAttackVfxPayload::new
    );

    public static DragonAttackVfxPayload of(int dragonId, int dragonKind, int effectId, int durationTicks, float intensity) {
        return new DragonAttackVfxPayload(dragonId, dragonKind, effectId,
            Math.max(2, Math.min(200, durationTicks)),
            Math.round(Math.max(0.05f, Math.min(2.4f, intensity)) * 1000.0f));
    }

    public float intensity() {
        return Math.max(0.05f, Math.min(2.4f, intensityPermille / 1000.0f));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
