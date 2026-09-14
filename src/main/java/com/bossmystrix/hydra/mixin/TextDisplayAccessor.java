package com.bossmystrix.hydra.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.TextDisplay.class)
public interface TextDisplayAccessor {
    @Invoker("setText") void hydra$setText(Component text);
    @Invoker("setBackgroundColor") void hydra$setBackgroundColor(int color);
    @Invoker("setTextOpacity") void hydra$setTextOpacity(byte opacity);
    @Invoker("setFlags") void hydra$setFlags(byte flags);
}
