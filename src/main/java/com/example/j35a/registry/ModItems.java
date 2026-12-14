package com.example.j35a.registry;

import com.example.j35a.J35AMod;
import com.example.j35a.item.J35ASpawnEggItem;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public final class ModItems {
    public static final Item J35A_SPAWN_EGG = Registry.register(
            BuiltInRegistries.ITEM, J35AMod.id("j35a_spawn_egg"),
            new J35ASpawnEggItem(new Item.Properties()));

    private ModItems() {
    }

    public static void initialize() {
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(entries -> entries.addAfter(Items.ELYTRA, J35A_SPAWN_EGG));
    }
}
