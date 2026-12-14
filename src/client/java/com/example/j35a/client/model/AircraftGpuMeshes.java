package com.example.j35a.client.model;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.example.j35a.client.mixin.BufferBuilderFormatAccessor;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import java.util.IdentityHashMap;
import java.util.Map;

/** Static original geometry; only transforms, light and entity identifiers change per draw. */
public final class AircraftGpuMeshes {
    private static final class Mesh {
        final VertexBuffer buffer;final int lightAttribute,entityAttribute;long revision;
        final boolean indexing;final IndexedMeshUpload.Size size;
        Mesh(VertexBuffer b,int l,int e,long r,boolean i,IndexedMeshUpload.Size s){buffer=b;lightAttribute=l;entityAttribute=e;revision=r;indexing=i;size=s;}
    }
    private static final Map<float[],Mesh> VANILLA_CACHE=new IdentityHashMap<>(), IRIS_CACHE=new IdentityHashMap<>();
    private static final Matrix4f MODEL_VIEW=new Matrix4f();
    private static boolean logged;
    private static int scopeDepth;
    private static ShaderInstance activeProgram;
    private AircraftGpuMeshes() { }
    /** Keep an opaque program bound only while this model owns the render thread. */
    public static void beginScope() { boundary();scopeDepth++; }
    public static void endScope() { try { boundary(); } finally { scopeDepth--; } }
    /** Call before a buffer consumer or another renderer can submit unrelated work. */
    public static void boundary() {
        var program=activeProgram;activeProgram=null;
        if(program!=null) {
            long start=AircraftRenderAudit.start();program.clear();
            AircraftRenderAudit.time("program_clear",start);
            AircraftRenderAudit.count("program_clears",1);
            if(AircraftRenderAudit.enabled)AircraftRenderAudit.count("program_clears_"+AircraftRenderAudit.phase(),1);
        }
    }
    public static void reset() {
        boundary();
        for (var cache : java.util.List.of(VANILLA_CACHE,IRIS_CACHE)) {
            cache.values().forEach(mesh -> mesh.buffer.close());cache.clear();
        }
        logged=false;
    }
    public static boolean draw(RenderType type,PoseStack.Pose pose,float[] vertices,float[] tangents,int light) {
        return draw(type,pose,vertices,tangents,light,-1,0,ShaderGlazing.isShaderPackActive());
    }
    public static boolean draw(RenderType type,PoseStack.Pose pose,float[] vertices,float[] tangents,int light,long revision,float finish,boolean iris) {
        if (Boolean.getBoolean("j35a.disableGpuMeshes")) { boundary();return false; }
        var cache=iris ? IRIS_CACHE : VANILLA_CACHE;
        long audit=AircraftRenderAudit.start();type.setupRenderState();AircraftRenderAudit.time("setup_state",audit);
        try {
            var shader=iris ? RenderSystem.getShader() : AircraftMeshShader.get();
            // Unknown replacement shaders keep the compatible CPU path.
            if (shader==null || iris && !shader.getClass().getName().equals("net.irisshaders.iris.pipeline.programs.ExtendedShader")) {
                boundary();
                AircraftRenderAudit.count("fallback_"+(shader==null?"null":shader.getClass().getName()),1);return false;
            }
            if(activeProgram!=null&&activeProgram!=shader) {
                // Clear may restore a framebuffer/blend override. Reapply the new material afterwards.
                boundary();type.setupRenderState();
            }
            if(AircraftRenderAudit.enabled)AircraftRenderAudit.count("gpu_draws_"+shader.getClass().getName(),1);
            boolean indexing=revision<0&&!(Boolean.getBoolean("j35a.preview")&&Boolean.getBoolean("j35a.legacyGpuVertices"))
                    && (!iris||ShaderGlazing.indexedVerticesSafe);
            Mesh mesh=cache.get(vertices);
            if (mesh==null || mesh.revision!=revision || mesh.indexing!=indexing) {
                audit=AircraftRenderAudit.start();AircraftRenderAudit.count("upload_vertices",vertices.length/8);AircraftRenderAudit.count("uploads",1);
                try (var bytes=new ByteBufferBuilder(vertices.length/8*56+1024)) {
                    var builder=new BufferBuilder(bytes,VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.NEW_ENTITY);
                    var identity=new PoseStack().last();
                    if (!AircraftBulkVertices.draw(builder,identity,vertices,tangents,light))
                        for (int v=0;v<vertices.length;v+=8)
                            builder.addVertex(vertices[v],vertices[v+1],vertices[v+2]).setColor(0xffffffff)
                                    .setUv(vertices[v+3],vertices[v+4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                                    .setNormal(vertices[v+5],vertices[v+6],vertices[v+7]);
                    VertexFormat format=((BufferBuilderFormatAccessor)builder).j35a$getFormat();
                    var buffer=mesh==null?new VertexBuffer(revision<0?VertexBuffer.Usage.STATIC:VertexBuffer.Usage.DYNAMIC):mesh.buffer;
                    BufferUploader.invalidate();buffer.bind();
                    var size=IndexedMeshUpload.upload(buffer,builder.buildOrThrow(),indexing);VertexBuffer.unbind();
                    mesh=new Mesh(buffer,format.getElementAttributeNames().indexOf("UV2"),format.getElementAttributeNames().indexOf("iris_Entity"),revision,indexing,size);
                    cache.put(vertices,mesh);
                }
                AircraftRenderAudit.time("upload",audit);
            }
            AircraftRenderAudit.count("mesh_source_vertices",mesh.size.sourceVertices());
            AircraftRenderAudit.count("mesh_stored_vertices",mesh.size.storedVertices());
            AircraftRenderAudit.count("mesh_source_bytes",mesh.size.sourceBytes());
            AircraftRenderAudit.count("mesh_vertex_bytes",mesh.size.vertexBytes());
            AircraftRenderAudit.count("mesh_index_bytes",mesh.size.indexBytes());
            BufferUploader.invalidate();mesh.buffer.bind();
            if (mesh.lightAttribute>=0) {
                GL20.glDisableVertexAttribArray(mesh.lightAttribute);
                GL30.glVertexAttribI2i(mesh.lightAttribute,light&65535,(light>>>16)&65535);
            }
            if (mesh.entityAttribute>=0) AircraftBulkVertices.entityAttribute(mesh.entityAttribute);
            MODEL_VIEW.set(RenderSystem.getModelViewMatrix());
            if (iris) MODEL_VIEW.mul(pose.pose());
            else {
                shader.getUniform("AircraftPose").set(pose.pose());
                shader.getUniform("AircraftNormal").set(pose.normal());
                var coating=shader.getUniform("AircraftFinish");
                if (coating!=null) coating.set(finish);
            }
            audit=AircraftRenderAudit.start();
            if(scopeDepth>0&&!(Boolean.getBoolean("j35a.preview")&&Boolean.getBoolean("j35a.legacyProgramScopes"))) {
                activeProgram=shader;
                // Same uniforms, texture setup and draw as VertexBuffer.drawWithShader;
                // defer only clear(), which otherwise restores Iris's main framebuffer per part.
                shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES,MODEL_VIEW,RenderSystem.getProjectionMatrix(),
                        net.minecraft.client.Minecraft.getInstance().getWindow());
                shader.apply();mesh.buffer.draw();
            } else {
                boundary();mesh.buffer.drawWithShader(MODEL_VIEW,RenderSystem.getProjectionMatrix(),shader);
                AircraftRenderAudit.count("program_clears",1);
                if(AircraftRenderAudit.enabled)AircraftRenderAudit.count("program_clears_"+AircraftRenderAudit.phase(),1);
            }
            AircraftRenderAudit.time("draw_shader",audit);
            AircraftRenderAudit.count("program_applies",1);
            if(AircraftRenderAudit.enabled)AircraftRenderAudit.count("program_applies_"+AircraftRenderAudit.phase(),1);
            if (mesh.lightAttribute>=0) GL20.glEnableVertexAttribArray(mesh.lightAttribute);
            if (mesh.entityAttribute>=0) GL20.glEnableVertexAttribArray(mesh.entityAttribute);
            VertexBuffer.unbind();BufferUploader.invalidate();
            if (Boolean.getBoolean("j35a.preview") && !logged) {
                logged=true;System.out.println("J35A GPU mesh cache active: original triangles, dynamic light and model matrix");
            }
            return true;
        } finally { type.clearRenderState(); }
    }
}
