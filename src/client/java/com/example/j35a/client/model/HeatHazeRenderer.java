package com.example.j35a.client.model;

import com.example.j35a.client.AircraftEffects;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.HeatHaze;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL30;

/** A single depth-aware screen pass covers both streams. The small source target
 * is shared across aircraft, and is only populated for a visible exhaust. */
public final class HeatHazeRenderer {
    private static final Vec3 PORT = new Vec3(.746,0,-7.41);
    private static final Vec3 STARBOARD = new Vec3(-.746,0,-7.41);
    private static RenderTarget source;
    private HeatHazeRenderer() {}

    private static float strength(J35AEntity plane, float partial) {
        if (AircraftEffects.preset()==AircraftEffects.Preset.OFF) return 0;
        var state=AircraftEffects.state(plane);
        return state==null || state.aircraft!=plane ? 0 : Mth.lerp(partial,state.oldHaze,state.haze);
    }

    public static void audit(JsonObject dst,J35AEntity plane,float partial) {
        if (!plane.level().isClientSide) return;
        dst.addProperty("fxHaze",strength(plane,partial));
        dst.addProperty("fxHazeClock",HeatHaze.seconds(AircraftEffects.trailTime(partial)));
    }

    public static void draw(J35AEntity plane,float partial,Vec3 camera,Matrix4f pose,Matrix4f view,
                            Matrix4f projection,RenderTarget target,MultiBufferSource.BufferSource buffers) {
        float heat=strength(plane,partial);
        if (heat<=.012f || !target.useDepth || FlightEffectShader.haze()==null) return;
        Vec3 offset=plane.getModelOrigin(partial).subtract(camera);
        var attitude=plane.getAttitude(partial);
        var eye=attitude.transformInverse(new Vector3f((float)-offset.x,(float)-offset.y,(float)-offset.z));
        if (J35AEntity.PILOT_EYE.distanceToSqr(eye.x,eye.y,eye.z)<.25) return;
        Vec3 a=J35AModel.effectAnchor("exhaust_port",PORT);
        Vec3 b=J35AModel.effectAnchor("exhaust_starboard",STARBOARD);
        float x=(float)((a.x+b.x)*.5), y=(float)((a.y+b.y)*.5), z=(float)((a.z+b.z)*.5);
        float track=(float)(Math.abs(a.x-b.x)*.5);
        float distance=eye.distance(x,y,z);
        float gain=HeatHaze.gain(heat,distance,AircraftEffects.preset()==AircraftEffects.Preset.FILMING);
        if (gain<.008f) return;

        int w=target.width,h=target.height;
        var clip=new Matrix4f(projection).mul(view).mul(pose)
                .translate((float)offset.x,(float)offset.y,(float)offset.z).rotate(attitude);
        float length=HeatHaze.length(heat);
        float pixels=gain*Math.min(22,h*.0115f)*Mth.clamp(13f/distance,.16f,1.15f);
        var region=HeatHaze.project(clip,w,h,x,y,z,track,length,(int)Math.ceil(pixels)+2);
        if (region==null || pixels<.09f) return;
        clip.invert();
        if (!clip.isFinite()) return;
        copy(target,region);
        var shader=FlightEffectShader.haze();
        shader.safeGetUniform("ClipToLocal").set(clip);
        shader.safeGetUniform("Screen").set((float)w,(float)h,(float)region.x(),(float)region.y());
        shader.safeGetUniform("Region").set((float)region.width(),(float)region.height());
        shader.safeGetUniform("Eye").set(eye.x,eye.y,eye.z);
        shader.safeGetUniform("Outlets").set(x,y,z,track);
        long seed=plane.getUUID().getMostSignificantBits()^plane.getUUID().getLeastSignificantBits();
        shader.safeGetUniform("Flow").set(HeatHaze.seconds(AircraftEffects.trailTime(partial)),
                length,pixels,(seed&65535)/65536f);

        float left=2f*region.x()/w-1, bottom=2f*region.y()/h-1;
        float right=left+2f*region.width()/w, top=bottom+2f*region.height()/h;
        int oldColor=RenderSystem.getShaderTexture(0),oldDepth=RenderSystem.getShaderTexture(1);
        try {
            RenderSystem.setShaderTexture(0,source.getColorTextureId());
            RenderSystem.setShaderTexture(1,source.getDepthTextureId());
            var out=buffers.getBuffer(AircraftRenderTypes.HAZE);
            out.addVertex(left,bottom,0);out.addVertex(right,bottom,0);
            out.addVertex(right,top,0);out.addVertex(left,top,0);
            buffers.endBatch(AircraftRenderTypes.HAZE);
        } finally {
            RenderSystem.setShaderTexture(0,oldColor);
            RenderSystem.setShaderTexture(1,oldDepth);
        }
    }

    private static void copy(RenderTarget target,HeatHaze.Region r) {
        // Grow in tiles so camera motion doesn't allocate a new framebuffer every frame.
        int w=(r.width()+127)&~127,h=(r.height()+127)&~127;
        if (source==null || source.width<w || source.height<h) {
            if (source!=null) {
                w=Math.max(w,source.width);h=Math.max(h,source.height);
                source.destroyBuffers();
            }
            source=new TextureTarget(w,h,true,Minecraft.ON_OSX);
            source.setFilterMode(GL30.GL_LINEAR);
        }
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,source.frameBufferId);
        GL30.glBlitFramebuffer(r.x(),r.y(),r.x()+r.width(),r.y()+r.height(),
                0,0,r.width(),r.height(),GL30.GL_COLOR_BUFFER_BIT|GL30.GL_DEPTH_BUFFER_BIT,GL30.GL_NEAREST);
        target.bindWrite(true);
    }
}
