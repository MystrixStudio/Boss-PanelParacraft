package com.bossmystrix.tool.registry;

import com.bossmystrix.Bossmystrix;
import com.bossmystrix.tool.item.WaterWandItem;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

public final class ToolItems {
    public static final WaterWandItem WATER_WAND = Registry.register(
        BuiltInRegistries.ITEM,
        Bossmystrix.id("water_wand"),
        new WaterWandItem(new Item.Properties())
    );

    public static void init() {
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
            .register(entries -> entries.accept(WATER_WAND));
    }

    private ToolItems() {}
}
