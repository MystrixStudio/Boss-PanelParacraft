package com.bossmystrix.submarine.registry;

import com.bossmystrix.submarine.SubmarineBootstrap;
import com.bossmystrix.submarine.SubmarineColor;
import com.bossmystrix.submarine.item.SubmarineCapsuleItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.Map;

public final class SubmarineItems {
    private static final Map<SubmarineColor, SubmarineCapsuleItem> CAPSULES = new EnumMap<>(SubmarineColor.class);

    /** Backwards-compatible original capsule id. */
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE = register("submarine_capsule", SubmarineColor.ORIGINAL);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_ROJO = register("submarine_capsule_rojo", SubmarineColor.ROJO);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_AZUL = register("submarine_capsule_azul", SubmarineColor.AZUL);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_VERDE = register("submarine_capsule_verde", SubmarineColor.VERDE);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_MORADO = register("submarine_capsule_morado", SubmarineColor.MORADO);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_CYAN_TURQUESA = register("submarine_capsule_cyan_turquesa", SubmarineColor.CYAN_TURQUESA);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_NARANJA = register("submarine_capsule_naranja", SubmarineColor.NARANJA);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_ROSA_MAGENTA = register("submarine_capsule_rosa_magenta", SubmarineColor.ROSA_MAGENTA);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_BLANCO_PLATA = register("submarine_capsule_blanco_plata", SubmarineColor.BLANCO_PLATA);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_CARMESI_OSCURO = register("submarine_capsule_carmesi_oscuro", SubmarineColor.CARMESI_OSCURO);
    public static final SubmarineCapsuleItem SUBMARINE_CAPSULE_MULTICOLOR = register("submarine_capsule_multicolor", SubmarineColor.MULTICOLOR);

    private static SubmarineCapsuleItem register(String id, SubmarineColor color) {
        SubmarineCapsuleItem item = Registry.register(
            BuiltInRegistries.ITEM,
            SubmarineBootstrap.id(id),
            new SubmarineCapsuleItem(new Item.Properties(), color)
        );
        CAPSULES.put(color, item);
        return item;
    }

    public static SubmarineCapsuleItem capsule(SubmarineColor color) {
        return CAPSULES.getOrDefault(color, SUBMARINE_CAPSULE);
    }

    public static ItemStack capsuleStack(SubmarineColor color) {
        return new ItemStack(capsule(color));
    }

    public static SubmarineColor colorOf(ItemStack stack) {
        return stack.getItem() instanceof SubmarineCapsuleItem capsule ? capsule.color() : SubmarineColor.ORIGINAL;
    }

    public static void init() {}
    private SubmarineItems() {}
}
