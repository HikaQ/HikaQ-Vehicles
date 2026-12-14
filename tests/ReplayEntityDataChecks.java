import com.example.j35a.entity.ReplayEntityData;
import net.minecraft.network.syncher.*;
import org.joml.Quaternionf;
import java.util.List;

/** Real metadata assignment/dirty-cache regression, including snapshot defaults. */
public final class ReplayEntityDataChecks {
    private static int checks;
    private static final class Holder implements SyncedDataHolder {
        static final EntityDataAccessor<Quaternionf> Q=SynchedEntityData.defineId(Holder.class,EntityDataSerializers.QUATERNION);
        static final EntityDataAccessor<Boolean> GEAR=SynchedEntityData.defineId(Holder.class,EntityDataSerializers.BOOLEAN);
        static final EntityDataAccessor<org.joml.Vector3f> MECHANICS=SynchedEntityData.defineId(Holder.class,EntityDataSerializers.VECTOR3);
        static final EntityDataAccessor<Float> PROGRESS=SynchedEntityData.defineId(Holder.class,EntityDataSerializers.FLOAT);
        static final EntityDataAccessor<net.minecraft.nbt.CompoundTag> PILOT=SynchedEntityData.defineId(Holder.class,EntityDataSerializers.COMPOUND_TAG);
        final SynchedEntityData data=new SynchedEntityData.Builder(this).define(Q,new Quaternionf()).define(GEAR,true).define(MECHANICS,new org.joml.Vector3f()).define(PROGRESS,1f).define(PILOT,new net.minecraft.nbt.CompoundTag()).build();
        boolean relay;
        int batches;
        public void onSyncedDataUpdated(EntityDataAccessor<?> key) { }
        public void onSyncedDataUpdated(List<SynchedEntityData.DataValue<?>> values) {
            batches++;
            if(relay)ReplayEntityData.refreshTrackingCache(data,values);
        }
    }
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Holder h=new Holder();
        Quaternionf east=new Quaternionf().rotationY((float)Math.PI/2);
        h.data.set(Holder.Q,east);h.data.packDirty();
        var north=List.<SynchedEntityData.DataValue<?>>of(SynchedEntityData.DataValue.create(Holder.Q,new Quaternionf().rotationY((float)Math.PI)));
        h.data.assignValues(north);
        require(h.data.packDirty()==null,"unpatched replay changes live data but leaves the pairing cache stale");
        h.relay=true;
        for(Quaternionf q:new Quaternionf[]{new Quaternionf().rotationY((float)Math.PI),new Quaternionf(),
                new Quaternionf().rotationYXZ(1.2f,.7f,-2.4f),east,new Quaternionf()}) {
            var batch=List.<SynchedEntityData.DataValue<?>>of(SynchedEntityData.DataValue.create(Holder.Q,q),
                    SynchedEntityData.DataValue.create(Holder.GEAR,false),
                    SynchedEntityData.DataValue.create(Holder.MECHANICS,new org.joml.Vector3f(.25f,.055f,.9f)),
                    SynchedEntityData.DataValue.create(Holder.PROGRESS,.335f));
            int calls=h.batches;h.data.assignValues(batch);
            require(h.batches==calls+1,"relay does not recursively re-assign the packet");
            var dirty=h.data.packDirty();require(dirty!=null && dirty.size()==4,"all recorded fields refresh tracking data");
            Holder viewer=new Holder();viewer.data.assignValues(dirty);
            require(Math.abs(viewer.data.get(Holder.Q).dot(q))>0.999999f,"new viewer receives recorded yaw, pitch and roll");
            require(!viewer.data.get(Holder.GEAR),"gear also follows the recorded packet");
            require(viewer.data.get(Holder.PROGRESS)==.335f,"intermediate gear progress survives pairing independently of gear-down boolean");
            require(viewer.data.get(Holder.MECHANICS).equals(new org.joml.Vector3f(.25f,.055f,.9f)),"wheel and mechanical state follows recorded packet");
            require(h.data.get(Holder.MECHANICS)!=batch.get(2).value(),"mutable mechanical vectors are copied");
            require(h.data.get(Holder.Q)!=batch.getFirst().value(),"mutable quaternion is copied from recording");
            require(h.data.packDirty()==null,"no perpetual metadata resend");
        }
        var pilot=new net.minecraft.nbt.CompoundTag();pilot.putByteArray("Pixels",new byte[]{4,8,16});
        var snapshot=List.<SynchedEntityData.DataValue<?>>of(SynchedEntityData.DataValue.create(Holder.PILOT,pilot));
        h.data.assignValues(snapshot);var copied=h.data.packDirty();Holder laterViewer=new Holder();laterViewer.data.assignValues(copied);
        require(java.util.Arrays.equals(laterViewer.data.get(Holder.PILOT).getByteArray("Pixels"),new byte[]{4,8,16}),"recorded skin reaches later viewer");
        ((net.minecraft.nbt.CompoundTag)snapshot.getFirst().value()).putByteArray("Pixels",new byte[]{99});
        require(h.data.get(Holder.PILOT).getByteArray("Pixels").length==3,"recorded NBT snapshot is copied");
        h.data.assignValues(List.of(SynchedEntityData.DataValue.create(Holder.PILOT,new net.minecraft.nbt.CompoundTag())));
        laterViewer.data.assignValues(h.data.packDirty());require(laterViewer.data.get(Holder.PILOT).isEmpty(),"empty cockpit clears recorded appearance");
        System.out.println("PASS: "+checks+" replay metadata assertions");
    }
    private static void require(boolean condition,String message){checks++;if(!condition)throw new AssertionError(message);}
}
