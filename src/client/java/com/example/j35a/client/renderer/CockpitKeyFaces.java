package com.example.j35a.client.renderer;

import com.example.j35a.J35AMod;
import com.example.j35a.client.model.AircraftRenderTypes;
import com.example.j35a.visual.CockpitKeys;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3fc;

/** One atlas pass across all the existing keys. +X points left from the seat.
 * The depth-tested decals sit just above the old moulded metal strokes. */
final class CockpitKeyFaces {
    private static final ResourceLocation ATLAS = J35AMod.id("textures/entity/cockpit_keys.png");
    private CockpitKeyFaces() {}

    static float browX(int side, int i) { return side*(.173f+.020f*i); }
    static float deckZ(int i) { return 5.210f-.115f*i; }

    static void draw(PoseStack.Pose p, MultiBufferSource buffers, Vector3fc eye, float night, float near) {
        if (eye.z()>=5.242f && eye.y()<=.535f) return;
        var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(ATLAS,false));
        int ink=(Math.round(255*near)<<24)|(CockpitKeys.ink(night)&0xffffff);
        for(int s=-1;s<=1;s+=2) {
            if(eye.z()<5.217f) {
                for(int i=0;i<3;i++)
                    face(out,p,ink,24,browX(s,i),.842f,5.2167f,.0072f,.0102f,false);
            }
            if(eye.z()<5.232f) {
                for(int i=0;i<6;i++)
                    face(out,p,ink,s>0?5-i:6+i,s*(.180f+.0365f*i),.815f,5.2317f,.0129f,.0063f,false);
            }
            if(eye.z()<5.242f) {
                for(int i=0;i<4;i++)
                    face(out,p,ink,12+i,s*.42276f,.53f+i*.078f,5.2417f,.00625f,.0082f,false);
            }
            if(eye.y()<=.535f) continue;
            float x=s*.3588f;
            for(int i=0;i<3;i++) {
                var key=CockpitKeys.at(s,i);
                face(out,p,ink,16+key.ordinal(),x,.53525f,deckZ(i),.0202f,.0188f,true);
            }
            int count=s>0?2:3;
            for(int row=-1;row<=1;row+=2) {
                for(int j=0;j<count;j++) {
                    float u=x+.072f*((j+.5f)/count-.5f);
                    face(out,p,ink,row>0?23:22,u,.52625f,5.1f+row*.0575f,.036f/count-.003f,.0115f,true);
                }
            }
        }
    }

    // 32px cells and a two pixel gutter. Wide legends use the middle 14 rows.
    private static void face(VertexConsumer out, PoseStack.Pose p, int color, int tile,
                             float x,float y,float z,float w,float h,boolean top) {
        float u=(tile%8*32+16)/256f, v=(tile/8*32+16)/128f;
        float du=14/256f, dv=(tile<12?7:14)/128f;
        float dy=top?0:h, dz=top?h:0;
        out.addVertex(p,x+w,y+dy,z+dz).setColor(color).setUv(u-du,v-dv).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,x-w,y+dy,z+dz).setColor(color).setUv(u+du,v-dv).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,x-w,y-dy,z-dz).setColor(color).setUv(u+du,v+dv).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,x+w,y-dy,z-dz).setColor(color).setUv(u-du,v+dv).setLight(LightTexture.FULL_BRIGHT);
    }
}
