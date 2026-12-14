package com.example.j35a.entity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import java.util.List;

/** Refresh pairing metadata after Flashback applies a recorded data packet. */
public final class ReplayEntityData {
    private ReplayEntityData() { }
    public static void refreshTrackingCache(SynchedEntityData data,List<SynchedEntityData.DataValue<?>> values) {
        // assignValues changes the live data without marking it dirty. ServerEntity
        // then keeps an older pairing packet, so a camera returning into range gets
        // the old attitude until the recording changes that field again. Re-publish
        // only fields in this packet; set() does not call the list callback again.
        for(var value:values) refresh(data,value);
    }
    @SuppressWarnings("unchecked")
    private static <T> void refresh(SynchedEntityData data,SynchedEntityData.DataValue<T> value) {
        var accessor=new EntityDataAccessor<>(value.id(),value.serializer());
        // The vanilla quaternion serializer's copy is an identity operation.
        T copy=value.value() instanceof org.joml.Quaternionf q
                ? (T)new org.joml.Quaternionf(q) : value.value() instanceof org.joml.Vector3f v
                ? (T)new org.joml.Vector3f(v) : value.serializer().copy(value.value());
        data.set(accessor,copy,true);
    }
}
