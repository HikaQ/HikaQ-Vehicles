package com.example.j35a.client.renderer;

import com.example.j35a.J35AMod;
import com.example.j35a.client.model.AircraftRenderTypes;
import com.example.j35a.entity.FlightController;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.LampFinish;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Cosmetic spill for the filming camera, with no changes to lighting or blocks. */
final class PavementLight {
    private static final ResourceLocation MASK = J35AMod.id("textures/entity/lamp_spill.png");

    private PavementLight() {}

    static void draw(J35AEntity plane, PoseStack.Pose pose, Vec3 camera, float partial,
                     float night, MultiBufferSource buffers) {
        if (night < .012f) return;
        var lamp = plane.modelToWorld(new Vec3(0,-1.22,5.21),partial);
        double distance = lamp.distanceTo(camera);
        if (distance>=74) return;
        var attitude = plane.getAttitude(partial);
        double up = FlightController.transform(attitude,new Vec3(0,1,0)).y;
        if (up<=.88) return;
        Vec3 forward = FlightController.transform(attitude,new Vec3(0,0,1));
        var patch = LampFinish.Footprint.project(lamp.x,lamp.z,forward.x,forward.z);
        if (patch==null) return;
        var cursor = new BlockPos.MutableBlockPos();
        Level level = plane.level();
        // Parked aircraft in older recordings may have no grounded flag.
        // Find the actual support under the nose before drawing any light.
        int top = Mth.floor(lamp.y-.4);
        int x = Mth.floor(lamp.x), z = Mth.floor(lamp.z);
        if (!exposed(level,cursor,x,top,z)) {
            top--;
            if (!exposed(level,cursor,x,top,z)) return;
        }
        final int floor = top;
        if (camera.y<=floor) return;
        float strength = LampFinish.pavement(night,distance,lamp.y-floor,up);
        if (strength<.004f) return;

        // A wall across the taxiway cuts off the projected texture. The row
        // spans below also exclude holes, water, covered tiles and unloaded chunks.
        float stop = 1;
        for (int step=1;step<=14;step++) {
            int bx=Mth.floor(lamp.x+patch.dx()*step), bz=Mth.floor(lamp.z+patch.dz()*step);
            cursor.set(bx,floor,bz);
            if (!level.hasChunkAt(cursor) || level.getBlockState(cursor).canOcclude()) {
                stop=patch.v(bx+.5,bz+.5);
                break;
            }
        }
        final float limit=stop;
        var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(MASK,true));
        float y=(float)(floor+.006+distance*.00015-camera.y);
        patch.spans((bx,bz) -> patch.v(bx+.5,bz+.5)<limit && exposed(level,cursor,bx,floor,bz),
                (a,b,row) -> {
                    corner(out,pose,patch,camera,a,y,row,strength);
                    corner(out,pose,patch,camera,b,y,row,strength);
                    corner(out,pose,patch,camera,b,y,row+1,strength);
                    corner(out,pose,patch,camera,a,y,row+1,strength);
                });
    }

    private static boolean exposed(Level level, BlockPos.MutableBlockPos pos,int x,int top,int z) {
        pos.set(x,top-1,z);
        if (!level.hasChunkAt(pos)) return false;
        var block = level.getBlockState(pos);
        return block.canOcclude() && block.isCollisionShapeFullBlock(level,pos)
                && level.getBlockState(pos.set(x,top,z)).isAir();
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, LampFinish.Footprint patch,
                               Vec3 eye, int x, float y, int z, float alpha) {
        out.addVertex(pose,(float)(x-eye.x),y,(float)(z-eye.z))
                .setColor(1f,.923f,.755f,alpha).setUv(patch.u(x,z),patch.v(x,z))
                .setLight(LightTexture.FULL_BRIGHT);
    }
}
