package com.bossmystrix.dragon.registry;

import com.bossmystrix.Bossmystrix;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Native registrations for the original Dragon 3 Bedrock audio set. */
public final class DragonBossSounds {
    public static final SoundEvent IDLE = register("dragon.stage3.idle", 192.0f);
    public static final SoundEvent HURT = register("dragon.stage3.hurt", 224.0f);
    public static final SoundEvent DEATH = register("dragon.stage3.death", 384.0f);
    public static final SoundEvent STEP = register("dragon.stage3.step", 160.0f);
    public static final SoundEvent WING_FLAP_UP = register("dragon.stage3.wing_flap_up", 192.0f);
    public static final SoundEvent WING_FLAP_DOWN = register("dragon.stage3.wing_flap_down", 192.0f);
    public static final SoundEvent BREATH_START = register("dragon.breath_start", 288.0f);
    public static final SoundEvent BREATH_HOLD = register("dragon.breath_hold", 288.0f);
    public static final SoundEvent PROJECTILE = register("dragon.projectile", 256.0f);

    // R87: dedicated Thunder attack aliases use the same authored OGGs but a quieter mix.
    // Keeping separate SoundEvents prevents the anti-fatigue mix from changing Crystal audio.
    public static final SoundEvent THUNDER_CHARGE = register("dragon.thunder.charge", 288.0f);
    public static final SoundEvent THUNDER_BEAM_HOLD = register("dragon.thunder.beam_hold", 288.0f);
    public static final SoundEvent THUNDER_PROJECTILE = register("dragon.thunder.projectile", 256.0f);
    public static final SoundEvent THUNDER_ATTACK = register("dragon.thunder.attack", 352.0f);
    public static final SoundEvent THUNDER_TAIL_SWING = register("dragon.thunder.tail_swing", 224.0f);

    // R63 Crystal-specific user SFX. These are separate from the Bedrock base set so the
    // 20-technique raid kit can layer readable attack cues without changing Thunder Dragon audio.
    public static final SoundEvent CRYSTAL_WING_FLAP = register("dragon.crystal.wing_flap", 192.0f);
    public static final SoundEvent CRYSTAL_ROAR = register("dragon.crystal.roar", 352.0f);
    public static final SoundEvent CRYSTAL_CHARGE = register("dragon.crystal.charge", 288.0f);
    public static final SoundEvent CRYSTAL_WARNING = register("dragon.crystal.warning", 256.0f);
    public static final SoundEvent CRYSTAL_SKY_WARNING = register("dragon.crystal.sky_warning", 352.0f);
    public static final SoundEvent CRYSTAL_ECHO = register("dragon.crystal.echo", 256.0f);
    public static final SoundEvent CRYSTAL_EXPLOSION = register("dragon.crystal.explosion", 320.0f);
    public static final SoundEvent CRYSTAL_EXPLOSION_HEAVY = register("dragon.crystal.explosion_heavy", 384.0f);

    /**
     * Boss sounds use a fixed server broadcast radius so lowering audio volume does not also shrink
     * the network hearing distance. Client-side attenuation is configured independently in sounds.json.
     */
    private static SoundEvent register(String path, float broadcastRange) {
        ResourceLocation id = Bossmystrix.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createFixedRangeEvent(id, broadcastRange));
    }

    public static void init() {
        // Forces static registration before dragon entities begin using the sound events.
    }

    private DragonBossSounds() {}
}
