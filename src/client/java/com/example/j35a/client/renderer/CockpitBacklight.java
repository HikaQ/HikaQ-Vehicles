package com.example.j35a.client.renderer;

import com.example.j35a.J35AMod;
import com.example.j35a.client.model.AircraftRenderTypes;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.CockpitKeys;
import com.example.j35a.visual.CockpitLighting;
import com.example.j35a.visual.CockpitPose;
import com.example.j35a.visual.CockpitSunlight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3fc;

/** Small illuminated legends and reflected screen light, in the same coordinates
 * as the fixed keycaps. All patches are depth tested and aligned with a surface. */
final class CockpitBacklight {
    private static final ResourceLocation SOFT=J35AMod.id("textures/entity/effect_soft.png");
    private static final int BLUE=0x478ed0, MINT=0x73f1ca, ICE=0x90dfff;
    private static final Vector3fc LOWER=CockpitPose.point("standby_display");
    private static final double TILT=Math.toRadians(CockpitPose.scalar("standby_tilt_degrees"));
    private static final float SIN=(float)Math.sin(TILT),COS=(float)Math.cos(TILT);
    private CockpitBacklight() {}

    static void draw(PoseStack.Pose pose, MultiBufferSource buffers, Vector3fc eye, float night,
                     CockpitSunlight sun, J35AEntity plane, float partial, float gain, boolean seated) {
        float near=CockpitLighting.backlight(1,eye.distanceSquared(0,.65f,5.25f));
        if(near<.005f || eye.y()<.2f) return;
        if(seated && eye.y()>.51f && plane.hasVisualPilot() && !plane.pilotAppearance().invisible()) {
            var shade=buffers.getBuffer(AircraftRenderTypes.flightEffect(SOFT,false));
            var axes=plane.cockpitAxes(partial);
            float power=plane.cockpitPower(partial);
            for(int s=-1;s<=1;s+=2) {
                var hand=CockpitPose.grip(s>0,axes,power);
                float x=sun.shadowX(hand,s), z=sun.shadowZ(hand);
                float density=near*sun.contact(hand)*(1-.55f*night);
                // Clip the penumbra to the real decks. The narrow grip plates
                // have different heights on the two sides of the player.
                shadow(shade,pose,s,.5105f,.306f,.411f,4.44f,4.93f,x,z,.156f,.224f,density*1.24f);
                shadow(shade,pose,s,.5106f,.306f,.411f,4.44f,4.80f,
                        x*.82f+s*.047f,z*.45f+2.44f,.162f,.285f,density);
                if(s*eye.x()<.442f)
                    liner(shade,pose,s,z-.053f,.325f,0x02060c,density*1.42f);
                if(s>0) {
                    shadow(shade,pose,s,.5146f,.274f,.364f,4.590f,4.850f,x,z,.130f,.173f,density);
                    for(int edge=-1;edge<=1;edge+=2) {
                        float u=.3188f+edge*.060f;
                        shadow(shade,pose,s,.543f,u-.004f,u+.004f,4.58f,4.86f,x,z,.148f,.158f,density*1.25f);
                    }
                } else {
                    shadow(shade,pose,s,.5345f,.272f,.365f,4.692f,4.769f,x,z,.129f,.160f,density);
                }
            }
        }
        CockpitKeyFaces.draw(pose,buffers,eye,night,near);
        if(gain<=.001f)return;
        near=Math.min(1,near*gain);
        var keys=new CockpitKeys(plane.isParked(),plane.lights(partial),plane.getThrottle(),
                plane.isAfterburner(),plane.gearProgress(partial),plane.canopyProgress(partial));
        float amount=night*near;
        var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(SOFT,true));
        indicators(out,pose,eye,keys,near,night);
        if(sun.direct()*near>=.005f) daylight(out,pose,eye,sun,near);
        if(amount<.005f) return;
        for(int s=-1;s<=1;s+=2) {
            if(eye.y()>.51f) {
                // Reflected screen light on each deck and dial.
                float x=s*.46f*.78f;
                top(out,pose,x,.51625f,5.095f,.052f,.154f,BLUE,.38f*amount,true);
                top(out,pose,x,.5305f,4.908f,.016f,.016f,ICE,.18f*amount,true);
                top(out,pose,x,.5314f,4.9143f,.0015f,.0054f,ICE,.72f*amount,false);
            }
            if(eye.z()<5.243f) {
                if(eye.z()<5.232f) {
                    front(out,pose,s*.135f,.845f,5.2066f,.011f,.011f,ICE,.22f*amount,true);
                    front(out,pose,s*.135f,.8495f,5.2055f,.0015f,.0039f,MINT,.75f*amount,false);
                }
                // Soft spill on the two small recessed inserts below the screen.
                front(out,pose,s*.228f,.393f,5.2525f,.036f,.058f,BLUE,.17f*amount,true);
                // The eight pale strokes are recessed into the tilted lower bezel.
                for(int j=0;j<4;j++) {
                    float t=.045f-.030f*j;
                    float x=LOWER.x()+s*.108f,y=LOWER.y()+COS*t-SIN*.0025f,z=LOWER.z()+SIN*t+COS*.0025f;
                    float h=COS*.001f,d=SIN*.001f;
                    patch(out,pose,x-.003f,y-h,z-d,x+.003f,y-h,z-d,x+.003f,y+h,z+d,x-.003f,y+h,z+d,
                            ICE,.47f*amount,false);
                }
                for(int i=0;i<4;i++) {
                    float y=.53f+i*.078f, x=s*.542f*.78f;
                    front(out,pose,x,y,5.2416f,.012f,.013f,ICE,.13f*amount,true);
                }
            }
            // Keep the wash on the face of the recessed console insert.
            if(eye.x()*s<.261f) {
                float x=s*.261f;
                patch(out,pose,x,.298f,4.695f,x,.298f,5.24f,x,.426f,5.24f,x,.426f,4.695f,
                        BLUE,.17f*amount,true);
            }
            if(eye.y()>.24f && eye.z()<5.22f) {
                // Under-dash slit and soft bounce on the sloping shoe pad.
                float x=s*.13f;
                front(out,pose,s*.188f,.232f,5.223f,.033f,.0014f,ICE,.41f*amount,false);
                front(out,pose,s*.188f,.232f,5.2229f,.054f,.007f,BLUE,.27f*amount,true);
                // Follow the slope of the two raised borders, leaving the
                // rubber grooves in shadow between the strips of reflected light.
                for(int edge=-1;edge<=1;edge+=2) {
                    float u=x+edge*.083f;
                    patch(out,pose,u-.006f,.111f,5.019f,u+.006f,.111f,5.019f,
                            u+.006f,.21684f,5.235f,u-.006f,.21684f,5.235f,ICE,.17f*amount,true);
                }
                for(int i=0;i<6;i++) {
                    float z=5.039f+.034f*i, y=.122f+.49f*(z-5.015f);
                    patch(out,pose,x-.064f,y-.00392f,z-.008f,x+.064f,y-.00392f,z-.008f,
                            x+.064f,y+.00392f,z+.008f,x-.064f,y+.00392f,z+.008f,
                            BLUE,(.045f+.017f*i)*amount,true);
                }
            }
        }
        if(eye.z()<5.243f) {
            front(out,pose,0,.84f,5.2715f,.397f,.019f,BLUE,.23f*amount,true);
            front(out,pose,0,.449f,5.2525f,.280f,.007f,ICE,.25f*amount,true);
        }
    }

    private static void indicators(VertexConsumer out,PoseStack.Pose p,Vector3fc eye,
                                   CockpitKeys keys,float near,float night) {
        float core=near*(.91f-.13f*night), wash=near*(.08f+.24f*night);
        for(int s=-1;s<=1;s+=2) {
            for(int i=0;i<3;i++) {
                var lamp=keys.lamp(CockpitKeys.at(s,i));
                if(lamp==CockpitKeys.Lamp.OFF) continue;
                if(eye.z()<5.217f) {
                    float x=CockpitKeyFaces.browX(s,i);
                    front(out,p,x,.846f,5.21645f,.0046f,.0018f,lamp.rgb,core,false);
                    front(out,p,x,.846f,5.2164f,.011f,.009f,lamp.rgb,wash,true);
                }
                if(eye.y()>.535f) {
                    float x=s*.3588f, z=CockpitKeyFaces.deckZ(i)+.0101f;
                    top(out,p,x,.5355f,z,.0116f,.0021f,lamp.rgb,core,false);
                    top(out,p,x,.5356f,z,.026f,.014f,lamp.rgb,wash,true);
                }
                if(eye.y()>.854f) {
                    float x=s*(.326f+i*.056f)*.78f;
                    top(out,p,x,.8542f,5.495f,.0082f,.0036f,lamp.rgb,core*.74f,false);
                    top(out,p,x,.8543f,5.495f,.015f,.011f,lamp.rgb,wash,true);
                }
            }
        }
    }

    private static void daylight(VertexConsumer out,PoseStack.Pose pose,Vector3fc eye,
                                 CockpitSunlight sun,float near) {
        int color=sun.tint();
        for(int s=-1;s<=1;s+=2) {
            if(eye.y()>.51f) {
                // Light from the opposite window catches the inner rim. Keep
                // the narrow reflection out in front of the moving hand.
                float k=near*(sun.exposure(-s*.75f,.58f)+.12f*sun.direct());
                if(s*eye.x()<.442f)
                    liner(out,pose,s,4.993f-.11f*sun.z(),.24f,color,k*.19f);
                float x=s*.3588f;
                top(out,pose,x,.51645f,5.095f,.050f,.150f,color,.22f*k,true);
                top(out,pose,s*.421f,.524f,4.969f,.0038f,.242f,color,.51f*k,true);
                for(int i=0;i<3;i++) {
                    float z=4.98f+i*.115f;
                    top(out,pose,x,.53555f,z,.031f,.031f,color,.16f*k,true);
                    top(out,pose,x,.53565f,z+.017f,.022f,.0025f,color,.28f*k,true);
                }
            }
            if(eye.z()>5.21f || eye.y()<.81f) continue;
            // Match both slopes of the chamfered brow, clear of all three screens.
            float a=near*sun.exposure(s*.41f,-.83f);
            float b=near*sun.exposure(s*.76f,-.78f);
            patch(out,pose,s*.1362f,.8806f,5.2253f,s*.2013f,.8702f,5.2253f,
                    s*.204f,.8719f,5.2326f,s*.138f,.8829f,5.2326f,color,.56f*a,true);
            patch(out,pose,s*.2013f,.8702f,5.2253f,s*.3207f,.8448f,5.2253f,
                    s*.325f,.845f,5.2326f,s*.204f,.8719f,5.2326f,color,.62f*b,true);
            // A broader, weaker wash on the slanted top face behind the bevel.
            patch(out,pose,s*.204f,.8718f,5.233f,s*.325f,.8448f,5.233f,
                    s*.325f,.8448f,5.350f,s*.204f,.8531f,5.350f,color,.22f*b,true);
            top(out,pose,s*.341f,.8606f,5.31f,.065f,.012f,color,.40f*b,true);
            front(out,pose,s*.135f,.845f,5.2064f,.012f,.012f,color,.18f*a,true);
            front(out,pose,s*.24f,.844f,5.2255f,.074f,.014f,color,.14f*b,true);
            for(int i=0;i<6;i++) {
                float x=s*(.180f+i*.0365f);
                float light=near*sun.exposure(x/.4f,-.68f);
                front(out,pose,x,.818f,5.2325f,.014f,.0035f,color,.15f*light,true);
            }
            top(out,pose,s*.274f,.8306f,5.242f,.114f,.012f,color,.24f*b,true);
            front(out,pose,s*.422f,.65f,5.2536f,.013f,.148f,color,.13f*b,true);
        }
    }

    // Stations along the inside faces of the three sloping liner panels, in
    // the same order as aircraft_cockpit_depth.sides. Leave the panel gaps dark.
    private record Edge(float z,float bottomX,float bottomY,float topX,float topY) {}
    private static final Edge[] LINER={
            new Edge(4.350f,.45337f,.54011f,.47585f,.67436f),
            new Edge(4.425f,.45285f,.53841f,.47265f,.66394f),
            new Edge(4.500f,.45201f,.53671f,.46748f,.65352f),
            new Edge(4.575f,.45273f,.53502f,.47194f,.64310f),
            new Edge(4.581f,.45284f,.53488f,.47257f,.64227f),
            new Edge(4.68533f,.45433f,.53252f,.48173f,.62777f),
            new Edge(4.78967f,.4552f,.53016f,.48711f,.61328f),
            new Edge(4.894f,.45601f,.52780f,.49209f,.59878f),
            new Edge(4.900f,.45606f,.52767f,.49235f,.59795f),
            new Edge(4.99133f,.45658f,.52560f,.49558f,.58526f),
            new Edge(5.08267f,.45683f,.52354f,.49712f,.57257f),
            new Edge(5.174f,.45673f,.52147f,.49650f,.55988f)
    };
    private static void liner(VertexConsumer out,PoseStack.Pose pose,int s,float z,float reach,
                              int tint,float alpha) {
        int color=(Math.round(alpha*255)<<24)|tint;
        for(int i=1;i<LINER.length;i++) {
            if(i%4==0)continue;
            Edge a=LINER[i-1], b=LINER[i];
            if(b.z<z-reach || a.z>z+reach)continue;
            // Clamp when a strip crosses the edge of the mask, preventing texture wrap.
            float u=Math.max(.005f,.5f+(a.z-z)/(2*reach));
            float v=Math.min(.995f,.5f+(b.z-z)/(2*reach));
            out.addVertex(pose,s*(a.bottomX-.00085f),a.bottomY,a.z).setColor(color).setUv(u,.34f).setLight(LightTexture.FULL_BRIGHT);
            out.addVertex(pose,s*(b.bottomX-.00085f),b.bottomY,b.z).setColor(color).setUv(v,.34f).setLight(LightTexture.FULL_BRIGHT);
            out.addVertex(pose,s*(b.topX-.00085f),b.topY,b.z).setColor(color).setUv(v,.79f).setLight(LightTexture.FULL_BRIGHT);
            out.addVertex(pose,s*(a.topX-.00085f),a.topY,a.z).setColor(color).setUv(u,.79f).setLight(LightTexture.FULL_BRIGHT);
        }
    }

    private static void shadow(VertexConsumer out,PoseStack.Pose p,int side,float y,
                               float inner,float outer,float start,float end,
                               float x,float z,float radiusX,float radiusZ,float opacity) {
        float a=Math.max(side>0?inner:-outer,x-radiusX), b=Math.min(side>0?outer:-inner,x+radiusX);
        float c=Math.max(start,z-radiusZ), d=Math.min(end,z+radiusZ);
        if(a>=b||c>=d)return;
        float u=.5f+(a-x)/(2*radiusX), v=.5f+(c-z)/(2*radiusZ);
        float u1=.5f+(b-x)/(2*radiusX), v1=.5f+(d-z)/(2*radiusZ);
        int color=Math.round(255*opacity)<<24|0x020609;
        out.addVertex(p,a,y,c).setColor(color).setUv(u,v).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,b,y,c).setColor(color).setUv(u1,v).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,b,y,d).setColor(color).setUv(u1,v1).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,a,y,d).setColor(color).setUv(u,v1).setLight(LightTexture.FULL_BRIGHT);
    }

    private static void top(VertexConsumer out,PoseStack.Pose p,float x,float y,float z,
                            float w,float d,int rgb,float alpha,boolean soft) {
        patch(out,p,x-w,y,z-d,x+w,y,z-d,x+w,y,z+d,x-w,y,z+d,rgb,alpha,soft);
    }
    private static void front(VertexConsumer out,PoseStack.Pose p,float x,float y,float z,
                              float w,float h,int rgb,float alpha,boolean soft) {
        patch(out,p,x-w,y-h,z,x+w,y-h,z,x+w,y+h,z,x-w,y+h,z,rgb,alpha,soft);
    }
    private static void patch(VertexConsumer out,PoseStack.Pose p,float ax,float ay,float az,
                              float bx,float by,float bz,float cx,float cy,float cz,
                              float dx,float dy,float dz,int rgb,float alpha,boolean soft) {
        // Sample the centre of the same mask for sharp legends. This keeps the
        // diffuse and sharp contributions together in a single additive batch.
        float a=soft?0:.5f, b=1-a;
        int color=(Math.round(255*alpha)<<24)|rgb;
        out.addVertex(p,ax,ay,az).setColor(color).setUv(a,a).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,bx,by,bz).setColor(color).setUv(b,a).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,cx,cy,cz).setColor(color).setUv(b,b).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(p,dx,dy,dz).setColor(color).setUv(a,b).setLight(LightTexture.FULL_BRIGHT);
    }
}
