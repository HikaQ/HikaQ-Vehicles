package com.example.j35a.client.renderer;

import com.example.j35a.J35AMod;
import com.example.j35a.client.AircraftEffects;
import com.example.j35a.client.model.AircraftRenderTypes;
import com.example.j35a.visual.MissileTrail;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;

import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** A soft continuous centre with irregular, expanding wisps. The world pass
 * handles depth and fog, so smoke can drift past an occluding aircraft. */
final class MissileTrailRenderer {
    private static final net.minecraft.resources.ResourceLocation RIBBON=J35AMod.id("textures/entity/exhaust_trail.png");
    private record Wisp(Vec3 p, Vec3 tangent, MissileTrail.Section section, float alpha, int light) {}
    private MissileTrailRenderer() {}

    static boolean visible(double now,Vec3 camera,Frustum frustum) {
        for (var trace:AircraftEffects.exhaust(now)) {
            if (!trace.active(now)) continue;
            for (int i=1;i<trace.size();i++) if (inView(trace,i,now,camera,frustum)) return true;
        }
        return false;
    }

    private static boolean inView(MissileTrail trace,int i,double now,Vec3 camera,Frustum frustum) {
        var a=trace.sample(i-1);
        var b=trace.sample(i);
        if (b.distance()==0 || b.tick()<=now-MissileTrail.LIFE || a.tick()>=now) return false;
        if (a.position().distanceToSqr(camera)>256*256) return false;
        return frustum==null || frustum.isVisible(new AABB(trace.origin(a),trace.origin(b)).inflate(4));
    }

    static void draw(PoseStack.Pose pose,Vec3 camera,double now,Frustum frustum,MultiBufferSource buffers) {
        var level=Minecraft.getInstance().level;
        var traces=AircraftEffects.exhaust(now);
        if (level==null || traces.isEmpty() || AircraftEffects.preset()==AircraftEffects.Preset.OFF) return;
        boolean filming=AircraftEffects.preset()==AircraftEffects.Preset.FILMING;
        var wisps=new ArrayList<Wisp>();
        var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(RIBBON,false));
        int count=0;
        for (var trace:traces) {
            if (!trace.active(now)) continue;
            int light=-1;
            for (int i=1;i<trace.size();i++) {
                if (!inView(trace,i,now,camera,frustum)) continue;
                var a=trace.sample(i-1);
                var b=trace.sample(i);
                if (light<0) light=LevelRenderer.getLightColor(level,BlockPos.containing(a.position()));
                Vec3 tangent=b.position().subtract(a.position()).normalize();
                Vec3 across=tangent.cross(trace.origin(a).subtract(camera)).normalize();
                // Subdivision is tied to the recorded distance. Only the final
                // edge moves between ticks, never a screen-space particle grid.
                int parts=(int)Math.ceil((b.distance()-a.distance())/.65);
                double limit=Math.min(1,now-a.tick());
                Vec3 prev=null,half=null;
                float opacity=0,previousV=0;
                for (int j=0;j<=parts;j++) {
                    double t=Math.min(limit,(double)j/parts);
                    var section=trace.section(i,t,now,filming);
                    if (section==null) continue;
                    Vec3 p=section.position().subtract(camera);
                    double distance=p.length();
                    // A lens close to the bay is inside the spreading veil.
                    float alpha=(float)(section.alpha()*smooth((distance-.55)/2)
                            *(.52+.48*smooth((distance-3)/10))*(1-smooth((distance-164)/76)));
                    Vec3 width=across.scale(section.radius());
                    if (prev!=null && across.lengthSqr()>.01 && Math.max(opacity,alpha)>.002) {
                        edge(out,pose,prev.subtract(half),0,previousV,opacity,light);
                        edge(out,pose,prev.add(half),1,previousV,opacity,light);
                        edge(out,pose,p.add(width),1,section.v(),alpha,light);
                        edge(out,pose,p.subtract(width),0,section.v(),alpha,light);
                    }
                    if (j>0 && alpha>.012f && distance<126) {
                        float gain=(float)(smooth((now-a.tick()-t)*1.7)*(1-smooth((distance-84)/42)));
                        if (gain>0) wisps.add(new Wisp(p,tangent,section,alpha*gain,light));
                    }
                    opacity=alpha;previousV=section.v();prev=p;half=width;
                    if (t>=limit) break;
                }
            }
            if (light>=0 && ++count>=32) break;
        }
        if (wisps.isEmpty()) return;
        out=buffers.getBuffer(AircraftRenderTypes.flightEffect(FlightEffectRenderer.SMOKE,false));
        for (var w:wisps) billow(out,pose,w);
    }

    private static void edge(VertexConsumer out,PoseStack.Pose pose,Vec3 p,float u,float v,float alpha,int light) {
        FlightEffectRenderer.vertex(out,pose,p,u,v,.965f,.98f,1,alpha,light);
    }

    private static void billow(VertexConsumer out,PoseStack.Pose pose,Wisp w) {
        Vec3 view=w.p.normalize();
        Vec3 side=w.tangent.cross(view);
        double facing=side.length();
        if (facing<.001) side=view.cross(Math.abs(view.y)<.95?new Vec3(0,1,0):new Vec3(1,0,0));
        side=side.normalize();
        Vec3 along=view.cross(side);
        double radius=w.section.radius(), roll=w.section.roll();
        double c=Math.cos(roll),s=Math.sin(roll);
        Vec3 p=w.p.add(side.scale(radius*.30*c));
        Vec3 length=along.scale((.7+radius*.8)*facing+radius*(1-facing));
        Vec3 width=side.scale(radius*(1.62+.31*s));
        Vec3 u=length.scale(c).add(width.scale(s));
        Vec3 v=width.scale(c).subtract(length.scale(s));
        float alpha=(float)(w.alpha*(.13+.06*c)*(.42+.58*facing));
        FlightEffectRenderer.quad(out,pose,p.subtract(u).subtract(v),p.add(u).subtract(v),
                p.add(u).add(v),p.subtract(u).add(v),.95f,.97f,1,alpha,w.light);
    }
}
