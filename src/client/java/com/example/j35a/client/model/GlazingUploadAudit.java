package com.example.j35a.client.model;

import com.example.j35a.visual.GlazingMesh;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import java.nio.file.*;

/** Opt-in QA: compare actual Sodium vertex encoding against the previous consumer API. */
public final class GlazingUploadAudit {
    private static int remaining,batches,vertices;
    private static long bytes;
    private static String label;
    public static void request(String name) {
        if(!Boolean.getBoolean("j35a.preview"))return;
        label=name.replaceAll("[^a-zA-Z0-9_-]","_");remaining=8;batches=vertices=0;bytes=0;
    }
    public static void check(VertexFormat format,PoseStack.Pose pose,GlazingMesh mesh,Vector3f camera,int light,long actual,int[] paneColors) {
        if(remaining<=0)return;
        boolean particle=camera!=null;int stride=format.getVertexSize();float[] v=mesh.vertices;
        try(var allocation=new ByteBufferBuilder(mesh.quads.length*stride)) {
            var reference=new BufferBuilder(allocation,VertexFormat.Mode.QUADS,format);
            for(int index:mesh.quads) {
                int n=index*8;
                var out=reference.addVertex(pose,v[n],v[n+1],v[n+2]);
                if(particle) {
                    float dx=camera.x-v[n],dy=camera.y-v[n+1],dz=camera.z-v[n+2];
                    float dot=Math.abs((dx*v[n+5]+dy*v[n+6]+dz*v[n+7])/(float)Math.sqrt(dx*dx+dy*dy+dz*dz+.00001f));
                    float alpha=.52f+.48f*(float)Math.pow(1-Math.min(1,dot),3);
                    if(paneColors==null)out.setColor(1f,1f,1f,alpha);
                    else out.setColor(paneColors[index]);
                    out.setUv(v[n+3],v[n+4]).setLight(light);
                } else out.setColor(paneColors==null?0xffffffff:paneColors[index]).setUv(v[n+3],v[n+4]).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(pose,v[n+5],v[n+6],v[n+7]);
            }
            try(var data=reference.buildOrThrow()) {
                var expected=data.vertexBuffer();
                if(expected.remaining()!=mesh.quads.length*stride)throw new IllegalStateException("Glass reference layout changed");
                for(int i=0;i<expected.remaining();i++) {
                    if(!particle&&i%stride==35)continue; // padding is not a vertex attribute
                    if(expected.get(i)!=MemoryUtil.memGetByte(actual+i))
                        throw new IllegalStateException("Glass vertex differs at byte "+i+" / stride "+stride);
                    bytes++;
                }
            }
        }
        remaining--;batches++;vertices+=mesh.quads.length;
        try {
            var path=Path.of("../artifacts/game/glass-verify-"+label+".json");Files.createDirectories(path.getParent());
            Files.writeString(path,"{\"batches\":"+batches+",\"vertices\":"+vertices+",\"attribute_bytes\":"+bytes+
                    ",\"identical\":true,\"remaining\":"+remaining+",\"last_stride\":"+stride+"}");
        } catch(java.io.IOException e) {throw new IllegalStateException(e);}
    }
}
