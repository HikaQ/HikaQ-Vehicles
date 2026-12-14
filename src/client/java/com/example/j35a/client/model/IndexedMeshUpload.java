package com.example.j35a.client.model;

import com.example.j35a.visual.EncodedVertexIndex;
import com.mojang.blaze3d.vertex.*;
import org.lwjgl.opengl.GL15;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteOrder;

/** One-time compaction of rigid GPU meshes. Deforming nozzles retain their existing update path. */
public final class IndexedMeshUpload {
    public record Size(int sourceVertices,int storedVertices,long sourceBytes,long vertexBytes,long indexBytes) { }
    private IndexedMeshUpload() { }
    public static Size upload(VertexBuffer target,MeshData source,boolean compact) {
        var state=source.drawState();int count=state.vertexCount(),stride=state.format().getVertexSize();
        long sourceBytes=(long)count*stride;
        if(!compact||state.mode()!=VertexFormat.Mode.TRIANGLES||source.indexBuffer()!=null) {
            target.upload(source);return new Size(count,count,sourceBytes,sourceBytes,0);
        }
        EncodedVertexIndex plan;
        try {plan=new EncodedVertexIndex(source.vertexBuffer(),stride);}
        catch(RuntimeException|Error error){source.close();throw error;}
        int unique=plan.sources.length;
        var type=unique<=65536?VertexFormat.IndexType.SHORT:VertexFormat.IndexType.INT;
        int vertexBytes=Math.multiplyExact(unique,stride),indexBytes=Math.multiplyExact(count,type.bytes);
        // Keep the original stream if the extra index buffer would cost more memory.
        if((long)vertexBytes+indexBytes>=sourceBytes) {
            target.upload(source);return new Size(count,count,sourceBytes,sourceBytes,0);
        }
        try(source;var vertexArena=new ByteBufferBuilder(vertexBytes);var indexArena=new ByteBufferBuilder(indexBytes)) {
            long from=MemoryUtil.memAddress(source.vertexBuffer()),vertices=vertexArena.reserve(vertexBytes),indices=indexArena.reserve(indexBytes);
            for(int i=0;i<unique;i++)MemoryUtil.memCopy(from+(long)plan.sources[i]*stride,vertices+(long)i*stride,stride);
            for(int i=0;i<count;i++) {
                if(type==VertexFormat.IndexType.SHORT)MemoryUtil.memPutShort(indices+(long)i*2,(short)plan.indices[i]);
                else MemoryUtil.memPutInt(indices+(long)i*4,plan.indices[i]);
            }
            var draw=new MeshData.DrawState(state.format(),unique,state.indexCount(),state.mode(),type);
            target.upload(new MeshData(vertexArena.build(),draw));
            target.uploadIndexBuffer(indexArena.build());
            if(Boolean.getBoolean("j35a.preview")&&Boolean.getBoolean("j35a.verifyIndexedMeshes"))
                verify(source,vertexBytes,indexBytes,stride,type);
        }
        return new Size(count,unique,sourceBytes,vertexBytes,indexBytes);
    }
    /** GPU readback is QA-only and runs before performance sampling. */
    private static void verify(MeshData original,int vertexBytes,int indexBytes,int stride,VertexFormat.IndexType type) {
        if(GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER,GL15.GL_BUFFER_SIZE)!=vertexBytes
                ||GL15.glGetBufferParameteri(GL15.GL_ELEMENT_ARRAY_BUFFER,GL15.GL_BUFFER_SIZE)!=indexBytes)
            throw new IllegalStateException("Indexed aircraft GPU allocation differs");
        var vertices=MemoryUtil.memAlloc(vertexBytes);var indices=MemoryUtil.memAlloc(indexBytes);
        try {
            GL15.glGetBufferSubData(GL15.GL_ARRAY_BUFFER,0,vertices);
            GL15.glGetBufferSubData(GL15.GL_ELEMENT_ARRAY_BUFFER,0,indices);
            var expected=original.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            vertices.order(ByteOrder.nativeOrder());indices.order(ByteOrder.nativeOrder());
            for(int i=0;i<original.drawState().vertexCount();i++) {
                int index=type==VertexFormat.IndexType.SHORT?Short.toUnsignedInt(indices.getShort(i*2)):indices.getInt(i*4);
                    if(index<0||index>=vertexBytes/stride)throw new IllegalStateException("Aircraft index out of range");
                for(int b=0;b<stride;b++)if(expected.get(i*stride+b)!=vertices.get(index*stride+b))
                    throw new IllegalStateException("Aircraft GPU attribute differs at corner "+i+" byte "+b);
            }
            AircraftRenderAudit.count("indexed_verified_uploads",1);
            AircraftRenderAudit.count("indexed_verified_bytes",expected.remaining());
        } finally {MemoryUtil.memFree(vertices);MemoryUtil.memFree(indices);}
    }
}
