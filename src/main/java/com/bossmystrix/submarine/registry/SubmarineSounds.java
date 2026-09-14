package com.bossmystrix.submarine.registry;

import com.bossmystrix.submarine.SubmarineBootstrap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class SubmarineSounds {
    public static final SoundEvent HATCH_OPEN = register("submarine.hatch_open");
    public static final SoundEvent HATCH_SHUT = register("submarine.hatch_shut");
    public static final SoundEvent SONAR_PING = register("submarine.sonar_ping");
    public static final SoundEvent DRONE = register("submarine.drone");

    private static SoundEvent register(String path) {
        var id = SubmarineBootstrap.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() {}
    private SubmarineSounds() {}
}
