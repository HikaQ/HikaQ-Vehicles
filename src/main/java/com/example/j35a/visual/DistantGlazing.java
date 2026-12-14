package com.example.j35a.visual;

import org.joml.Vector3f;
import java.util.*;

/** A second, immutable triangle list for small panes. Built once per resource reload.
 * Only existing corners may survive. Keep every edge of the frame and every UV/normal seam.
 * Per-camera tint, canopy animation and translucent sorting stay on the normal path. */
public final class DistantGlazing {
    private DistantGlazing() {}

    /** Estimate pixels per block at the nearest possible point on the moving glazing.
     * Orthographic, invalid and close/zoomed projections always get the full mesh. */
    public static boolean use(float distance,float projectionY,float perspective,int height) {
        return smallEnough(distance-7,projectionY,perspective,height);
    }

    // A chase camera is much farther from the panes than from the aircraft
    // origin. Both panes, including the full opening sweep, fit this sphere.
    // Use the tighter of two conservative lower bounds, at the same pixel limit.
    public static boolean use(org.joml.Vector3fc eye,float projectionY,float perspective,int height) {
        float nearest=Math.max(eye.length()-7,eye.distance(0,1,5.25f)-2.5f);
        return smallEnough(nearest,projectionY,perspective,height);
    }

    private static boolean smallEnough(float nearest,float projectionY,float perspective,int height) {
        return Float.isFinite(nearest) && nearest>=19 && height>0 && Float.isFinite(perspective) && Math.abs(perspective)>.99f
                && Float.isFinite(projectionY) && Math.abs(projectionY)>0
                && height*Math.abs(projectionY)*.5f <= 26*nearest;
    }

    private static final class Corner {
        final Vector3f position,normal;
        final LinkedHashSet<Integer> faces=new LinkedHashSet<>();
        boolean fixed;
        Corner(GlazingMesh mesh,int i) {
            int n=i*8;float[] v=mesh.vertices;
            position=new Vector3f(v[n],v[n+1],v[n+2]);
            normal=new Vector3f(v[n+5],v[n+6],v[n+7]);
            fixed=mesh.frameAt(i)>.24f;
        }
    }
    private record Edge(int a,int b,float cost) {}
    private static long key(int a,int b) {
        return ((long)Math.min(a,b)<<32)|(Math.max(a,b)&0xffffffffL);
    }

    public static GlazingMesh build(GlazingMesh mesh) {
        int size=mesh.vertices.length/8;
        if(size<96 || size>8192)return mesh;
        Corner[] corners=new Corner[size];
        for(int i=0;i<size;i++)corners[i]=new Corner(mesh,i);
        int[] faces=mesh.quads.clone();
        var uses=new LinkedHashMap<Long,Integer>();
        for(int q=0;q<faces.length;q+=4)for(int j=0;j<3;j++) {
            int a=faces[q+j],b=faces[q+(j+1)%3];
            if(a==b)return mesh;
            corners[a].faces.add(q);
            uses.merge(key(a,b),1,Integer::sum);
        }
        var edges=new ArrayList<Edge>();
        for(var use:uses.entrySet()) {
            long e=use.getKey();
            int a=(int)(e>>>32),b=(int)e;
            if(use.getValue()!=2) {
                corners[a].fixed=corners[b].fixed=true;
                continue;
            }
            Corner x=corners[a],y=corners[b];
            float d=x.position.distanceSquared(y.position);
            float cosine=x.normal.dot(y.normal);
            if(d<.105f*.105f && cosine>.974f)edges.add(new Edge(a,b,d+.15f*(1-cosine)));
        }
        edges.sort(Comparator.comparingDouble(Edge::cost));
        int remaining=faces.length/4;
        for(var e:edges) {
            if(remaining<=mesh.quads.length/16)break;
            if(collapse(corners,faces,e.a,e.b)||collapse(corners,faces,e.b,e.a))remaining-=2;
        }
        if(remaining>=faces.length/4)return mesh;
        float[] triangles=new float[remaining*24];int out=0;
        for(int f=0;f<faces.length;f+=4)if(faces[f]>=0)for(int i=0;i<3;i++) {
            System.arraycopy(mesh.vertices,faces[f+i]*8,triangles,out,8);out+=8;
        }
        return new GlazingMesh(triangles);
    }

    private static boolean collapse(Corner[] c,int[] faces,int from,int to) {
        Corner a=c[from],b=c[to];
        // A corner can absorb neighbours, but cannot then move again.
        if(a.fixed||a.faces.isEmpty()||b.faces.isEmpty()||a.faces.size()>12||b.faces.size()>12)return false;
        int shared=0;
        for(int f:a.faces) {
            if(b.faces.contains(f)) {shared++;continue;}
            int k=faces[f]==from?0:faces[f+1]==from?1:2;
            int x=faces[f+(k+1)%3],y=faces[f+(k+2)%3];
            var base=c[x].position;
            var edge=c[y].position.sub(base,new Vector3f());
            var normal=edge.cross(a.position.sub(base,new Vector3f()),new Vector3f());
            var next=edge.cross(b.position.sub(base,new Vector3f()),new Vector3f());
            // Preserve winding both in 3D and on the pane's XZ chart. Avoid
            // slivers and limit the local chord error to 0.006 model units.
            float area=next.lengthSquared();
            if(area<1e-15f || normal.y*next.y<0 ||
                    normal.dot(next)<.97f*Math.sqrt(area*normal.lengthSquared()))return false;
            float offset=next.dot(a.position.sub(base,new Vector3f()));
            if(offset*offset>.006f*.006f*area)return false;
            if(base.distanceSquared(b.position)>.19f*.19f || c[y].position.distanceSquared(b.position)>.19f*.19f)return false;
        }
        if(shared!=2)return false;
        // Edge link condition: merging may only identify the two shared neighbours.
        var adjacent=new HashSet<Integer>();
        for(int f:a.faces)for(int j=0;j<3;j++)adjacent.add(faces[f+j]);
        adjacent.remove(from);adjacent.remove(to);
        int common=0;
        for(int f:b.faces)for(int j=0;j<3;j++)if(adjacent.remove(faces[f+j]))common++;
        if(common!=2)return false;
        for(int f:a.faces) {
            if(b.faces.contains(f)) {
                for(int j=0;j<3;j++)if(faces[f+j]!=from)c[faces[f+j]].faces.remove(f);
                faces[f]=-1;
            } else {
                for(int j=0;j<3;j++)if(faces[f+j]==from)faces[f+j]=to;
                b.faces.add(f);
            }
        }
        a.faces.clear();b.fixed=true;
        return true;
    }
}
