package com.example.j35a.client.renderer;

import com.example.j35a.J35AMod;
import com.example.j35a.client.compat.FlashbackGearOverride;
import com.example.j35a.client.compat.FlashbackGearTimeline;
import com.example.j35a.entity.FlightController;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.MissileEntity;
import com.example.j35a.entity.WeaponBay;
import com.example.j35a.visual.RecordedVisualTrack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Racks and a shared display mesh for both stowed and airborne game projectiles. */
public final class WeaponBayRenderer extends EntityRenderer<MissileEntity> {
    private static final ResourceLocation ATLAS = J35AMod.id("textures/entity/bay_equipment.png");
    private static final int WHITE=0xffffffff, SHELL=0xffe1e5e6, SEAM=0xff909ca5;
    private static final int ALLOY=0xff889597, RIB=0xffadb6ad, WELL=0xff4f5e60, DARK=0xff273037, GOLD=0xffd8aa46;
    private static final Mesh MISSILE = missile(), BAY = well(), PORT = door(1), STARBOARD = door(-1);

    public WeaponBayRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override public ResourceLocation getTextureLocation(MissileEntity e) { return ATLAS; }

    // Flashback may be interpolating the live entity several ticks behind
    // its export clock. Offset only its drawing to match the recorded smoke.
    private static Vec3 recordedTip(MissileEntity e) {
        return FlashbackGearTimeline.projectile(e.getUUID(),FlashbackGearOverride.frameTick());
    }

    @Override public Vec3 getRenderOffset(MissileEntity e,float partial) {
        Vec3 tip=recordedTip(e);
        if (tip==null) return Vec3.ZERO;
        return tip.subtract(new Vec3(e.xOld,e.yOld,e.zOld).lerp(e.position(),partial));
    }

    @Override public boolean shouldRender(MissileEntity e,Frustum frustum,double x,double y,double z) {
        Vec3 tip=recordedTip(e);
        if (tip==null) return super.shouldRender(e,frustum,x,y,z);
        return e.shouldRenderAtSqrDistance(tip.distanceToSqr(x,y,z))
                && frustum.isVisible(e.getBoundingBoxForCulling().move(tip.subtract(e.position())));
    }

    @Override public void render(MissileEntity e, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        // The spawn packet can arrive one render frame before the rack updates.
        // Wait for the first interpolated position instead of drawing two copies.
        if (e.tickCount == 0 && !e.level().tickRateManager().isFrozen() && recordedTip(e)==null) return;
        pose.pushPose();
        pose.mulPose(e.attitude());
        pose.translate(0, 0, -WeaponBay.NOSE);
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(ATLAS));
        MISSILE.draw(out, pose, light);
        pose.popPose();
    }

    public static void rotateDoor(PoseStack p, int sign, float angle) {
        if (angle == 0) return;
        float x = WeaponBay.HINGE_X * sign;
        p.translate(x, WeaponBay.FLOOR, 0);
        p.mulPose(new Quaternionf().rotationZ(sign * angle));
        p.translate(-x, -WeaponBay.FLOOR, 0);
    }

    public static void renderBay(J35AEntity plane, PoseStack p, MultiBufferSource buffers, int light, float partial) {
        float angle = plane.bayAngle(partial);
        if (angle <= 0) return;
        p.pushPose();
        p.translate(0, plane.modelLift(partial), 0);
        p.mulPose(plane.getAttitude(partial));
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(ATLAS));
        int interior = LightTexture.pack(Math.max(LightTexture.block(light), 6), LightTexture.sky(light));
        p.translate(0,0,WeaponBay.CENTER_Z);
        BAY.draw(out, p, interior);
        for (int side=-1; side<=1; side+=2) {
            p.pushPose();
            rotateDoor(p,side,angle);
            (side==1 ? PORT : STARBOARD).draw(out,p,light);
            p.popPose();
        }
        int first = WeaponBay.CAPACITY-plane.missiles();
        for (int i=first; i<WeaponBay.CAPACITY; i++) {
            float height=i==first ? rackHeight(plane,i,partial) : WeaponBay.RACK_Y;
            if (!Float.isFinite(height)) continue;
            p.pushPose();
            p.translate(WeaponBay.slot(i), height, 0);
            MISSILE.draw(out, p, interior);
            p.popPose();
        }
        p.popPose();
    }

    // In Flashback the final rack packet can lag the projectile by one tick.
    // Hand the mesh over exactly once, matching the original slot at release
    // rather than whichever aircraft happens to be near the shot on a seek.
    private static float rackHeight(J35AEntity plane,int slot,float partial) {
        double tick=FlashbackGearOverride.frameTick();
        if (Double.isFinite(tick)) for (var trace:FlashbackGearTimeline.exhaust(tick+WeaponBay.DROP_TICKS)) {
            int launch=trace.firstTick();
            double age=tick-launch;
            if (age < -WeaponBay.DROP_TICKS || age>2) continue;
            var xyz=FlashbackGearTimeline.visual(plane.getUUID(),RecordedVisualTrack.POSITION,launch);
            var q=FlashbackGearTimeline.visual(plane.getUUID(),RecordedVisualTrack.ATTITUDE,launch);
            if (xyz==null || q==null) continue;
            Vec3 origin=new Vec3(xyz[0],xyz[1]+J35AEntity.GROUND_CLEARANCE,xyz[2]);
            var rotation=new Quaternionf((float)q[0],(float)q[1],(float)q[2],(float)q[3]);
            var local=new Vec3(WeaponBay.slot(slot),WeaponBay.height(WeaponBay.DROP_TICKS),WeaponBay.CENTER_Z+WeaponBay.NOSE);
            if (trace.sample(0).position().distanceToSqr(origin.add(FlightController.transform(rotation,local)))<.12*.12)
                return age>=0 ? Float.NaN : WeaponBay.height((float)age+WeaponBay.DROP_TICKS);
        }
        return plane.releaseHeight(partial);
    }

    private static Mesh well() {
        Builder b = new Builder();
        // Painted inside faces meet under the edge seals. No decals on top of
        // coplanar geometry. The atlas runs nose to tail in the belly view.
        b.panel(new Vector3f(-.80f,-.135f,2.17f),new Vector3f(-.80f,-.135f,-2.17f),
                new Vector3f(.80f,-.135f,-2.17f),new Vector3f(.80f,-.135f,2.17f),32,804,2016,384);
        for (int s : new int[]{-1,1}) {
            float x=s*.799f, z=s*2.164f;
            b.panel(new Vector3f(x,-.133f,z),new Vector3f(x,-.133f,-z),
                    new Vector3f(x,-.826f,-z),new Vector3f(x,-.826f,z),32,838,1690,1000);
            b.panel(new Vector3f(-x,-.133f,z),new Vector3f(x,-.133f,z),
                    new Vector3f(x,-.826f,z),new Vector3f(-x,-.826f,z),1730,838,1900,1000);
            // The serrated sill is part of the fixed skin. Set the seals
            // behind it, clear of the moving bevel at both ends.
            b.box(s*.792f,-.762f,0,.024f,.042f,4.29f,DARK);
            b.box(0,-.766f,s*2.155f,1.57f,.033f,.022f,DARK);
            b.box(s*.788f,-.353f,0,.032f,.039f,4.30f,DARK);
            b.box(s*.765f,-.351f,0,.018f,.016f,4.29f,RIB);
            for (float station:new float[]{-1.55f,-.39f,.76f,1.49f}) {
                b.box(s*.776f,-.448f,station,.051f,.60f,.046f,ALLOY);
                b.box(s*.762f,-.352f,station,.047f,.108f,.075f,WELL);
            }
            for (int j=-1;j<=1;j++) {
                b.box(j*.54f,-.46f,s*2.126f,.048f,.57f,.081f,ALLOY);
                b.box(j*.54f,-.48f,s*2.076f,.065f,.122f,.034f,DARK);
            }
        }
        for (float z:new float[]{-1.48f,-.71f,.71f,1.49f})
            b.box(0,-.152f,z,1.54f,.055f,.043f,WELL);
        for (int i=0;i<WeaponBay.CAPACITY;i++) {
            float x=WeaponBay.slot(i);
            b.box(x,-.191f,0,.132f,.113f,3.13f,WELL);
            b.box(x,-.251f,0,.082f,.031f,3.04f,DARK);
            b.box(x,-.275f,0,.103f,.042f,.73f,ALLOY);
            b.box(x,-.301f,0,.054f,.017f,.56f,DARK);
            for (int s : new int[]{-1,1}) {
                b.box(x+s*.058f,-.253f,0,.023f,.033f,2.88f,RIB);
                b.box(x,-.254f,s*1.49f,.154f,.082f,.137f,ALLOY);
                b.box(x,-.302f,s*1.49f,.083f,.018f,.043f,GOLD);
                // Shoulders narrow into the pads at the top of the stowed round.
                float z=s*.72f;
                b.bracket(x,z);
                b.box(x,-.411f,z,.144f,.058f,.255f,DARK);
                b.box(x,-.387f,z,.173f,.028f,.083f,GOLD);
                b.box(x,-.433f,z,.075f,.018f,.187f,SEAM);
            }
        }
        return b.build();
    }

    private static Mesh door(int s) {
        Builder b = new Builder();
        // Both skins and the bevel now belong to the same articulated OBJ
        // leaf. Only the three sets of fittings stand proud of its lining.
        for (int i=-1;i<=1;i++) {
            float z=i*1.54f;
            b.box(s*.720f,-.800f,z,.131f,.017f,.252f,DARK);
            b.box(s*.746f,-.783f,z,.071f,.024f,.132f,ALLOY);
            for (int end : new int[]{-1,1}) {
                b.box(s*.748f,-.784f,z+end*.096f,.079f,.033f,.043f,RIB);
                b.box(s*.639f,-.799f,z+end*.068f,.103f,.018f,.024f,ALLOY);
            }
            b.box(s*.105f,-.799f,z,.075f,.018f,.152f,ALLOY);
            b.box(s*.105f,-.786f,z,.045f,.013f,.093f,DARK);
            b.box(s*.105f,-.777f,z,.024f,.009f,.055f,GOLD);
        }
        return b.build();
    }

    private static Mesh missile() {
        Builder b=new Builder();
        b.ring(-1.88f,.083f,-1.83f,.095f,SEAM);
        b.tube(-1.83f,.095f,1.446f,.095f);
        b.tube(1.446f,.095f,1.625f,.077f);
        b.tube(1.625f,.077f,1.77f,.045f);
        b.tube(1.77f,.045f,1.861f,.018f);
        b.tube(1.861f,.018f,WeaponBay.NOSE,0);
        b.ring(-1.88f,.083f,-1.881f,.064f,ALLOY);
        b.ring(-1.881f,.064f,-1.81f,0,DARK);
        for (int i=0;i<4;i++) {
            float a=(float)(Math.PI*(.25+.5*i));
            b.fin(a,new float[][]{{-.52f,.089f},{-.43f,.163f},{-.245f,.163f},{.055f,.089f}});
            b.fin(a,new float[][]{{-1.837f,.089f},{-1.862f,.217f},{-1.687f,.217f},{-1.533f,.089f}});
        }
        for (int s : new int[]{1,-1}) {
            b.box(s*.093f,0,1.032f,.006f,.024f,.135f,DARK);
            b.box(s*.093f,0,.916f,.006f,.024f,.053f,SEAM);
        }
        return b.build();
    }

    private record Vertex(Vector3f position, Vector3f normal, int color,float u,float v) {}
    private record Mesh(Vertex[] vertices) {
        void draw(VertexConsumer out, PoseStack p, int light) {
            var pose = p.last();
            for (int i=0;i<vertices.length;i++) {
                var v=vertices[i];
                var a=v.position;
                var n=v.normal;
                out.addVertex(pose,a.x,a.y,a.z).setColor(v.color)
                        .setUv(v.u,v.v).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(pose,n.x,n.y,n.z);
            }
        }
    }

    private static final class Builder {
        private final List<Vertex> vertices=new ArrayList<>();
        Mesh build() { return new Mesh(vertices.toArray(Vertex[]::new)); }
        void vertex(Vector3f p,Vector3f n,int color,float u,float v) {
            vertices.add(new Vertex(p,n,color,u/2048f,v/1024f));
        }
        void panel(Vector3f a,Vector3f b,Vector3f c,Vector3f d,int u0,int v0,int u1,int v1) {
            var n=new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
            vertex(a,n,WHITE,u0,v0);
            vertex(b,n,WHITE,u1,v0);
            vertex(c,n,WHITE,u1,v1);
            vertex(d,n,WHITE,u0,v1);
        }
        void solid(Vector3f p,Vector3f n,int color,int j) {
            vertex(p,n,color,1984+((j+1)&2)*4,952+(j&2)*4);
        }
        void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {
            var n=new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
            solid(a,n,color,0);
            solid(b,n,color,1);
            solid(c,n,color,2);
            solid(d,n,color,3);
        }
        void bracket(float x,float z) {
            var front=new Vector3f[4];
            var back=new Vector3f[4];
            for (int i=0;i<4;i++) {
                float u=x+((i==0||i==3)?-.056f:.056f),v=i<2?-.395f:-.24f;
                float depth=i<2?.091f:.201f;
                front[i]=new Vector3f(u,v,z+depth);
                back[i]=new Vector3f(u,v,z-depth);
            }
            prism(front,back,RIB);
        }
        void prism(Vector3f[] front, Vector3f[] back, int color) {
            quad(front[0],front[1],front[2],front[3],color);
            quad(back[3],back[2],back[1],back[0],color);
            for(int i=0;i<4;i++) {
                int j=(i+1)%4;
                quad(front[i],back[i],back[j],front[j],color);
            }
        }
        void box(float x,float y,float z,float w,float h,float d,int color) {
            var front=new Vector3f[4];
            var back=new Vector3f[4];
            for (int i=0;i<4;i++) {
                float u=x+((i==0||i==3)?-.5f:.5f)*w,v=y+(i<2?-.5f:.5f)*h;
                front[i]=new Vector3f(u,v,z+.5f*d);
                back[i]=new Vector3f(u,v,z-.5f*d);
            }
            prism(front,back,color);
        }
        void fin(float angle, float[][] points) {
            var front=new Vector3f[4];
            var back=new Vector3f[4];
            for (int i=0;i<4;i++) {
                front[i]=new Vector3f(points[i][1],-.007f,points[i][0]).rotateZ(angle);
                back[i]=new Vector3f(points[i][1],.007f,points[i][0]).rotateZ(angle);
            }
            prism(front,back,SHELL);
        }
        void ring(float z0,float r0,float z1,float r1,int color) {
            ring(z0,r0,z1,r1,color,false);
        }
        void tube(float z0,float r0,float z1,float r1) {
            ring(z0,r0,z1,r1,WHITE,true);
        }
        void ring(float z0,float r0,float z1,float r1,int color,boolean wrapped) {
            for (int i=0;i<20;i++) {
                for (int j=0;j<4;j++) {
                    int k=i+(j==1||j==2?1:0);
                    double a=(k+5)*Math.PI/10;
                    float x=(float)Math.cos(a),y=(float)Math.sin(a),r=j<2?r0:r1;
                    var n=new Vector3f(x*(z1-z0),y*(z1-z0),r0-r1).normalize();
                    float z=j<2?z0:z1;
                    var p=new Vector3f(r*x,r*y,z);
                    if(wrapped) vertex(p,n,color,64+(WeaponBay.NOSE-z)*1920/(WeaponBay.NOSE+1.88f),344-16*k);
                    else solid(p,n,color,j);
                }
            }
        }
    }
}
