package com.example.j35a.visual;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;

/** Exact shared corners for static glass. Does not merge UV seams or different normals. */
public final class GlazingMesh {
    public final float[] vertices;
    /** Original triangle order, expanded as (a,b,c,c) for Minecraft's translucent quad sorter. */
    public final int[] quads;
    private final float[] frame;
    private record Corner(float x,float y,float z,float u,float v,float nx,float ny,float nz) { }

    public GlazingMesh(float[] triangles) {
        if (triangles.length%24!=0) throw new IllegalArgumentException("Glass requires complete triangles");
        var indices=new LinkedHashMap<Corner,Integer>();
        var unique=new ArrayList<Corner>();
        quads=new int[triangles.length/24*4];
        int out=0;
        for(int face=0;face<triangles.length;face+=24) {
            for(int corner=0;corner<3;corner++) {
                int p=face+corner*8;
                for(int k=0;k<8;k++) if(!Float.isFinite(triangles[p+k]))
                    throw new IllegalArgumentException("Non-finite glass corner");
                var v=new Corner(triangles[p],triangles[p+1],triangles[p+2],triangles[p+3],
                        triangles[p+4],triangles[p+5],triangles[p+6],triangles[p+7]);
                Integer index=indices.get(v);
                if(index==null) { index=unique.size();indices.put(v,index);unique.add(v); }
                quads[out++]=index;
            }
            quads[out]=quads[out-1];out++;
        }
        vertices=new float[unique.size()*8];int p=0;
        for(var v:unique) {
            vertices[p++]=v.x;vertices[p++]=v.y;vertices[p++]=v.z;
            vertices[p++]=v.u;vertices[p++]=v.v;
            vertices[p++]=v.nx;vertices[p++]=v.ny;vertices[p++]=v.nz;
        }
        frame=frameWeights();
    }

    public float frameAt(int corner) { return frame[corner]; }

    /** Bake a narrow falloff from the actual frame once on resource load. A UV
     * split or a normal seam inside the pane does not constitute a glass edge. */
    private float[] frameWeights() {
        record Point(float x,float y,float z) {}
        var points=new HashMap<Point,Integer>();
        int[] index=new int[vertices.length/8];
        float[] v=vertices;
        for(int i=0;i<index.length;i++) {
            int n=i*8;
            var p=new Point(v[n]+0f,v[n+1]+0f,v[n+2]+0f);
            Integer first=points.putIfAbsent(p,n);
            index[i]=first==null?n:first;
        }
        var uses=new HashMap<Long,Integer>();
        for(int q=0;q<quads.length;q+=4) {
            for(int j=0;j<3;j++) {
                int a=index[quads[q+j]], b=index[quads[q+(j+1)%3]];
                if(a==b)continue;
                long key=((long)Math.min(a,b)<<32)|Math.max(a,b);
                uses.merge(key,1,Integer::sum);
            }
        }
        float width=.084f;
        float[] weights=new float[index.length];
        for(var entry:uses.entrySet()) {
            if(entry.getValue()!=1)continue;
            long key=entry.getKey();
            int a=(int)(key>>>32), b=(int)key;
            float dx=v[b]-v[a], dy=v[b+1]-v[a+1], dz=v[b+2]-v[a+2];
            float length2=dx*dx+dy*dy+dz*dz;
            if(length2<1e-14f)continue;
            for(int i=0;i<index.length;i++) {
                int n=i*8;
                float x=v[n]-v[a],y=v[n+1]-v[a+1],z=v[n+2]-v[a+2];
                float t=Math.clamp((x*dx+y*dy+z*dz)/length2,0f,1f);
                x-=t*dx; y-=t*dy; z-=t*dz;
                float d2=x*x+y*y+z*z;
                if(d2>=width*width) continue;
                float f=1-(float)Math.sqrt(d2)/width;
                weights[i]=Math.max(weights[i],f*f*(3-2*f));
            }
        }
        return weights;
    }

    /** The existing Fresnel approximation, with the same float operations and alpha quantization. */
    public static int alpha(float[] v,int n,float cameraX,float cameraY,float cameraZ) {
        float dx=cameraX-v[n],dy=cameraY-v[n+1],dz=cameraZ-v[n+2];
        float dot=Math.abs((dx*v[n+5]+dy*v[n+6]+dz*v[n+7])/(float)Math.sqrt(dx*dx+dy*dy+dz*dz+.00001f));
        return (int)((.52f+.48f*(float)Math.pow(1-Math.min(1,dot),3))*255f);
    }
}
