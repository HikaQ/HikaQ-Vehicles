package com.example.j35a.client.renderer;

import com.example.j35a.client.AircraftEffects;
import com.example.j35a.client.compat.FlashbackGearOverride;
import com.example.j35a.client.compat.FlashbackGearTimeline;
import com.example.j35a.client.model.AircraftRenderTypes;
import com.example.j35a.entity.FlightController;
import com.example.j35a.entity.MissileEntity;
import com.example.j35a.visual.MissilePlume;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** Draw after the smoke, using the same world depth, position and frame clock as the missile. */
final class MissilePlumeRenderer {
    private MissilePlumeRenderer() {}
    record Flame(Vec3 exit,Vec3 axis,MissilePlume.Frame frame,double visibility) {}
    private static final int STEPS=24;
    // Scratch shared only within the render thread, rewritten for each shot.
    private static final MissilePlume.Row[] rows=new MissilePlume.Row[STEPS+1];

    static Flame sample(MissileEntity e,float partial,Vec3 camera,Frustum frustum) {
        if (e.isRemoved() || e.isInvisible()) return null;
        double replay=FlashbackGearOverride.frameTick();
        double age;
        Vec3 tip;
        if (Double.isFinite(replay)) {
            var trace=FlashbackGearTimeline.projectileTrack(e.getUUID(),replay);
            if (trace==null || (tip=trace.tipAt(replay))==null) return null;
            age=replay-trace.firstTick();
        } else {
            age=e.tickCount-1+partial;
            tip=new Vec3(e.xOld,e.yOld,e.zOld).lerp(e.position(),partial);
        }
        if (age<=0 || !e.shouldRenderAtSqrDistance(tip.distanceToSqr(camera))) return null;
        var axis=FlightController.transform(e.attitude(),new Vec3(0,0,-1)).normalize();
        var exit=tip.add(axis.scale(MissilePlume.EXIT));
        if (frustum!=null && !frustum.isVisible(new AABB(exit,exit.add(axis.scale(3))).inflate(1))) return null;
        double distance=exit.distanceTo(camera);
        double visibility=smooth((distance-.25)/1.1)*(1-smooth((distance-146)/42));
        if (visibility<=0) return null;
        var frame=MissilePlume.at(age,e.getUUID().hashCode(),AircraftEffects.preset()==AircraftEffects.Preset.FILMING);
        return frame==null?null:new Flame(exit.subtract(camera),axis,frame,visibility);
    }

    static void draw(Flame flame,PoseStack.Pose pose,MultiBufferSource buffers) {
        Vec3 centre=flame.exit, back=flame.axis;
        Vec3 eye=centre.normalize().reverse();
        Vec3 side=back.cross(eye);
        double profile=side.length();
        if (profile<.001) side=eye.cross(Math.abs(eye.y)<.95?new Vec3(0,1,0):new Vec3(1,0,0));
        side=side.normalize();
        var f=flame.frame;
        double strength=f.gain()*flame.visibility;
        int steps=centre.lengthSqr()<40*40?STEPS:10;
        // Alpha colour holds its warmth against bright skies. The hot core
        // and spill use additive blending, without touching scene depth.
        if (profile>.001) {
            double gain=flame.visibility*smooth(profile/.24);
            for (int i=0;i<=steps;i++) rows[i]=MissilePlume.row(f,(double)i/steps);
            for (int layer=0;layer<3;layer++) {
                var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(FlightEffectRenderer.RIBBON,layer!=0));
                for (int i=0;i<=steps;i++) {
                    double t=(double)i/steps;
                    var row=rows[i];
                    var p=centre.add(back.scale(f.length()*t)).add(side.scale(row.offset()));
                    var width=side.scale(row.radius()*(layer==0?1.14:layer==1?2.26:.68));
                    float green=(float)(layer==0?.54-.30*t:layer==1?.36:.94-.51*t);
                    float blue=(float)(layer==0?.07:layer==1?.048:.78-.68*t);
                    float alpha=(float)(gain*row.light()*(layer==0?.76:layer==1?.32:1.28*(1-.62*t)));
                    var left=p.subtract(width);
                    var right=p.add(width);
                    if (i>0) {
                        edge(out,pose,right,1,green,blue,alpha);
                        edge(out,pose,left,0,green,blue,alpha);
                    }
                    if (i<steps) {
                        edge(out,pose,left,0,green,blue,alpha);
                        edge(out,pose,right,1,green,blue,alpha);
                    }
                }
            }
        }
        // As the long profile foreshortens, the circular light at the exit
        // remains visible. The projectile itself occludes it from ahead.
        var glow=buffers.getBuffer(AircraftRenderTypes.flightEffect(FlightEffectRenderer.SOFT,true));
        var up=eye.cross(side);
        double spark=f.spark();
        double aft=smooth(back.dot(eye));
        var source=centre.add(back.scale(.022));
        glow(glow,pose,source,side,up,.145+.045*spark,.86f,.58f,strength*(.78+.36*aft));
        glow(glow,pose,source,side,up,.35+.23*spark,.40f,.085f,strength*(.21+.22*spark+.12*aft));
        glow(glow,pose,centre.add(back.scale(f.length()*.24)),side,up,.68+.26*spark,
                .34f,.055f,strength*(.081+.13*spark));
    }

    private static void edge(VertexConsumer out,PoseStack.Pose pose,Vec3 p,float u,float g,float b,float alpha) {
        FlightEffectRenderer.vertex(out,pose,p,u,.5f,1,g,b,alpha,LightTexture.FULL_BRIGHT);
    }

    private static void glow(VertexConsumer out,PoseStack.Pose pose,Vec3 p,Vec3 side,Vec3 up,
                             double radius,float green,float blue,double alpha) {
        var h=side.scale(radius);
        var v=up.scale(radius);
        FlightEffectRenderer.quad(out,pose,p.subtract(h).subtract(v),p.add(h).subtract(v),
                p.add(h).add(v),p.subtract(h).add(v),1,green,blue,(float)alpha,LightTexture.FULL_BRIGHT);
    }
}
