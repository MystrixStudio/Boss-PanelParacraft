package com.bossmystrix.hydra.registry;

import com.bossmystrix.hydra.HydraBootstrap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
    public static final SoundEvent BITE = register("hydra.bite");
    public static final SoundEvent DEATH = register("hydra.death");
    public static final SoundEvent DEATH_POOF = register("hydra.death_poof");
    public static final SoundEvent DISMEMBER_HEAD = register("hydra.dismember_head");
    public static final SoundEvent FLAMETHROWER_40 = register("hydra.flamethrower_40tick");
    public static final SoundEvent FLAMETHROWER_LOOP = register("hydra.flamethrower_loop");
    public static final SoundEvent GROWL = register("hydra.growl");
    public static final SoundEvent GRUNT = register("hydra.grunt");
    public static final SoundEvent HIT = register("hydra.hit");
    public static final SoundEvent LAND = register("hydra.land");
    public static final SoundEvent LEAP = register("hydra.leap");
    public static final SoundEvent SPOTTED_ROAR = register("hydra.spotted_roar");
    public static final SoundEvent GROUND_CRACK = register("hydra.ground_crack");
    public static final SoundEvent PLAYER_SLASH_WARNING = register("hydra.player_slash_warning");
    public static final SoundEvent SUMMON_CHANT = register("hydra.summon_chant");

    private static SoundEvent register(String path) {
        var id = HydraBootstrap.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() {}
    private ModSounds() {}
}
