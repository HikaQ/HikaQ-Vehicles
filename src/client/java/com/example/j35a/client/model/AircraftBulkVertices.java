package com.example.j35a.client.model;

import com.example.j35a.client.mixin.BufferBuilderFormatAccessor;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.util.*;

/** Optional Sodium batch upload. Unknown consumers/formats retain the normal Minecraft path. */
public final class AircraftBulkVertices {
    private static final MethodHandle TRY_WRITER, PUSH, ENTITY, BLOCK, ITEM;
    private static ByteBuffer scratch;
    private static final Map<VertexFormat, Layout> LAYOUTS = new IdentityHashMap<>();
    private static final Set<VertexFormat> LOGGED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Vector3f NORMAL = new Vector3f(), TANGENT = new Vector3f();
    private static final Vector3f POSITION = new Vector3f();
    private record Layout(int stride, int entity, int mid, int tangent, boolean supported) { }
    static {
        MethodHandle writer=null,push=null,entity=null,block=null,item=null;
        try {
            var lookup=MethodHandles.publicLookup();
            Class<?> type=Class.forName("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter");
            writer=lookup.unreflect(type.getMethod("tryOf",VertexConsumer.class)).asType(MethodType.methodType(Object.class,VertexConsumer.class));
            push=lookup.unreflect(type.getMethod("push",MemoryStack.class,long.class,int.class,VertexFormat.class))
                    .asType(MethodType.methodType(void.class,Object.class,MemoryStack.class,long.class,int.class,VertexFormat.class));
            try {
                Class<?> iris=Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
                Object state=iris.getField("INSTANCE").get(null);
                entity=lookup.unreflect(iris.getMethod("getCurrentRenderedEntity")).bindTo(state);
                block=lookup.unreflect(iris.getMethod("getCurrentRenderedBlockEntity")).bindTo(state);
                item=lookup.unreflect(iris.getMethod("getCurrentRenderedItem")).bindTo(state);
            } catch (ReflectiveOperationException | LinkageError ignored) { }
        } catch (ReflectiveOperationException | LinkageError ignored) { }
        TRY_WRITER=writer;PUSH=push;ENTITY=entity;BLOCK=block;ITEM=item;
    }
    private AircraftBulkVertices() { }
    public static void entityAttribute(int attribute) {
        if (ENTITY==null) return;
        try {
            org.lwjgl.opengl.GL20.glDisableVertexAttribArray(attribute);
            org.lwjgl.opengl.GL30.glVertexAttribI3i(attribute,(int)ENTITY.invokeExact(),(int)BLOCK.invokeExact(),(int)ITEM.invokeExact());
        } catch (Throwable error) { throw new IllegalStateException("Cannot read shader entity attributes",error); }
    }
    public static void reset() {
        if (scratch!=null) { MemoryUtil.memFree(scratch);scratch=null; }
        LAYOUTS.clear();LOGGED.clear();
    }
    private static Layout layout(VertexFormat format) {
        Map<String,Integer> offsets=new HashMap<>();
        for (var element:format.getElements()) offsets.put(format.getElementName(element),format.getOffset(element));
        boolean base=offsets.getOrDefault("Position",-1)==0 && offsets.getOrDefault("Color",-1)==12
                && offsets.getOrDefault("UV0",-1)==16 && offsets.getOrDefault("UV1",-1)==24
                && offsets.getOrDefault("UV2",-1)==28 && offsets.getOrDefault("Normal",-1)==32;
        Set<String> vanilla=Set.of("Position","Color","UV0","UV1","UV2","Normal");
        Set<String> iris=Set.of("Position","Color","UV0","UV1","UV2","Normal","iris_Entity","mc_midTexCoord","at_tangent");
        boolean supported=base && (offsets.keySet().equals(vanilla) && format.getVertexSize()==36
                || offsets.keySet().equals(iris) && ENTITY!=null
                && offsets.get("iris_Entity")==36 && offsets.get("mc_midTexCoord")==42 && offsets.get("at_tangent")==50
                && format.getVertexSize()>=54 && format.getVertexSize()<=56);
        return new Layout(format.getVertexSize(),offsets.getOrDefault("iris_Entity",-1),
                offsets.getOrDefault("mc_midTexCoord",-1),offsets.getOrDefault("at_tangent",-1),supported);
    }
    public static boolean draw(VertexConsumer consumer, PoseStack.Pose pose, float[] vertices, float[] tangents, int light) {
        if (TRY_WRITER==null || PUSH==null || Boolean.getBoolean("j35a.disableBulkVertices")
                || !(consumer instanceof BufferBuilderFormatAccessor access)) return false;
        VertexFormat format=access.j35a$getFormat();Layout layout=LAYOUTS.computeIfAbsent(format,AircraftBulkVertices::layout);
        if (!layout.supported) return false;
        try {
            Object writer=(Object)TRY_WRITER.invokeExact(consumer);
            if (writer==null) return false;
            int count=vertices.length/8,bytes=Math.multiplyExact(count,layout.stride);
            if (scratch==null || scratch.capacity()<bytes) {
                if (scratch!=null) MemoryUtil.memFree(scratch);
                scratch=MemoryUtil.memCalloc(Math.max(bytes,256*1024));
            }
            long start=MemoryUtil.memAddress(scratch),p=start;
            short entity=0,block=0,item=0;
            if (layout.entity>=0) { entity=(short)(int)ENTITY.invokeExact();block=(short)(int)BLOCK.invokeExact();item=(short)(int)ITEM.invokeExact(); }
            var m=pose.pose();
            for (int face=0;face<vertices.length;face+=24) {
                float midU=(vertices[face+3]+vertices[face+11]+vertices[face+19])/3;
                float midV=(vertices[face+4]+vertices[face+12]+vertices[face+20])/3;
                for (int corner=0;corner<3;corner++,p+=layout.stride) {
                    int v=face+corner*8;float x=vertices[v],y=vertices[v+1],z=vertices[v+2];
                    MemoryUtil.memPutFloat(p,m.m00()*x+m.m10()*y+m.m20()*z+m.m30());
                    MemoryUtil.memPutFloat(p+4,m.m01()*x+m.m11()*y+m.m21()*z+m.m31());
                    MemoryUtil.memPutFloat(p+8,m.m02()*x+m.m12()*y+m.m22()*z+m.m32());
                    MemoryUtil.memPutInt(p+12,0xffffffff);
                    MemoryUtil.memPutFloat(p+16,vertices[v+3]);MemoryUtil.memPutFloat(p+20,vertices[v+4]);
                    MemoryUtil.memPutInt(p+24,OverlayTexture.NO_OVERLAY);MemoryUtil.memPutInt(p+28,light);
                    pose.transformNormal(vertices[v+5],vertices[v+6],vertices[v+7],NORMAL);
                    MemoryUtil.memPutInt(p+32,pack(NORMAL.x,NORMAL.y,NORMAL.z));
                    if (layout.entity>=0) {
                        int t=v/2;pose.transformNormal(tangents[t],tangents[t+1],tangents[t+2],TANGENT);
                        MemoryUtil.memPutShort(p+layout.entity,entity);MemoryUtil.memPutShort(p+layout.entity+2,block);MemoryUtil.memPutShort(p+layout.entity+4,item);
                        MemoryUtil.memPutFloat(p+layout.mid,midU);MemoryUtil.memPutFloat(p+layout.mid+4,midV);
                        MemoryUtil.memPutInt(p+layout.tangent,pack(TANGENT.x,TANGENT.y,TANGENT.z)|((tangents[t+3]<0?129:127)<<24));
                    }
                }
            }
            try (var stack=MemoryStack.stackPush()) { PUSH.invokeExact(writer,stack,start,count,format); }
            if (Boolean.getBoolean("j35a.preview") && LOGGED.add(format))
                System.out.println("J35A bulk vertices: "+layout.stride+" bytes; "+format.getElementAttributeNames());
            return true;
        } catch (Throwable error) { throw new IllegalStateException("Aircraft batch upload failed",error); }
    }
    private static int pack(float x,float y,float z) {
        return ((int)(Math.max(-1,Math.min(1,x))*127)&255)
                | (((int)(Math.max(-1,Math.min(1,y))*127)&255)<<8)
                | (((int)(Math.max(-1,Math.min(1,z))*127)&255)<<16);
    }

    /** Transform each shared glass corner once, then submit the original quads to the normal sorter. */
    public static boolean glazing(VertexConsumer consumer,PoseStack.Pose pose,
                                  com.example.j35a.visual.GlazingMesh mesh,Vector3f localCamera,int light,int[] paneColors) {
        if (TRY_WRITER==null || PUSH==null || Boolean.getBoolean("j35a.disableBulkVertices")
                || (Boolean.getBoolean("j35a.preview")&&Boolean.getBoolean("j35a.legacyGlazing"))
                || !(consumer instanceof BufferBuilderFormatAccessor access)) return false;
        var format=access.j35a$getFormat();
        boolean particle=localCamera!=null;
        // Iris extended formats need additional per-face attributes. Leave them on the established path.
        if(format!=(particle?DefaultVertexFormat.PARTICLE:DefaultVertexFormat.NEW_ENTITY))return false;
        int stride=particle?28:36;
        if(format.getVertexSize()!=stride)return false;
        try {
            Object writer=(Object)TRY_WRITER.invokeExact(consumer);
            if(writer==null)return false;
            float[] v=mesh.vertices;int unique=v.length/8,count=mesh.quads.length;
            int uniqueBytes=Math.multiplyExact(unique,stride),bytes=Math.addExact(uniqueBytes,Math.multiplyExact(count,stride));
            if(scratch==null||scratch.capacity()<bytes) {
                if(scratch!=null)MemoryUtil.memFree(scratch);
                scratch=MemoryUtil.memCalloc(Math.max(bytes,256*1024));
            }
            long start=MemoryUtil.memAddress(scratch),p=start;
            for(int n=0;n<v.length;n+=8,p+=stride) {
                pose.pose().transformPosition(v[n],v[n+1],v[n+2],POSITION);
                MemoryUtil.memPutFloat(p,POSITION.x);MemoryUtil.memPutFloat(p+4,POSITION.y);MemoryUtil.memPutFloat(p+8,POSITION.z);
                int rgba=0xffffffff;
                if(paneColors!=null) {
                    // VertexConsumer takes ARGB; both buffer layouts store RGBA bytes.
                    int argb=paneColors[n/8];
                    rgba=(argb&0xff00ff00)|((argb&255)<<16)|((argb>>>16)&255);
                } else if(particle) {
                    int alpha=com.example.j35a.visual.GlazingMesh.alpha(v,n,localCamera.x,localCamera.y,localCamera.z);
                    rgba=0x00ffffff|(alpha<<24);
                }
                if(particle) {
                    MemoryUtil.memPutFloat(p+12,v[n+3]);MemoryUtil.memPutFloat(p+16,v[n+4]);
                    MemoryUtil.memPutInt(p+20,rgba);MemoryUtil.memPutInt(p+24,light);
                } else {
                    MemoryUtil.memPutInt(p+12,rgba);
                    MemoryUtil.memPutFloat(p+16,v[n+3]);MemoryUtil.memPutFloat(p+20,v[n+4]);
                    MemoryUtil.memPutInt(p+24,OverlayTexture.NO_OVERLAY);MemoryUtil.memPutInt(p+28,light);
                    pose.transformNormal(v[n+5],v[n+6],v[n+7],NORMAL);
                    MemoryUtil.memPutInt(p+32,pack(NORMAL.x,NORMAL.y,NORMAL.z));
                }
            }
            long output=start+uniqueBytes;p=output;
            for(int index:mesh.quads) {MemoryUtil.memCopy(start+(long)index*stride,p,stride);p+=stride;}
            GlazingUploadAudit.check(format,pose,mesh,localCamera,light,output,paneColors);
            try(var stack=MemoryStack.stackPush()) {PUSH.invokeExact(writer,stack,output,count,format);}
            AircraftRenderAudit.count("glass_unique_corners",unique);
            AircraftRenderAudit.count("glass_submitted_corners",count);
            if(Boolean.getBoolean("j35a.preview")&&LOGGED.add(format))
                System.out.println("J35A indexed glass: "+stride+" bytes; "+unique+" shared corners -> "+count+" sorted quad corners");
            return true;
        } catch(Throwable error) {throw new IllegalStateException("Aircraft glass upload failed",error);}
    }
}
