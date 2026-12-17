package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.MissileEntity;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Shared client-thread view of the aircraft and projectiles in the current level. */
public final class FlightEntities {
    // Flashback can reuse network IDs after a seek. An unload for the previous
    // instance must not remove its replacement.
    private static final Set<Entity> tracked = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<Entity> view = Collections.unmodifiableSet(tracked);
    private static ClientLevel level;

    private FlightEntities() {}

    static void register() {
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (level == world) add(entity);
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (level == world) tracked.remove(entity);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            tracked.clear();
            level = null;
        });
    }

    private static void add(Entity entity) {
        if (entity instanceof J35AEntity || entity instanceof MissileEntity) tracked.add(entity);
    }

    public static Set<Entity> in(ClientLevel world) {
        if (level != world) {
            // Some entities may already be present when the first frame runs.
            tracked.clear();
            level = world;
            for (Entity entity : world.entitiesForRendering()) add(entity);
        }
        return view;
    }
}
