import com.example.j35a.visual.GlazingMesh;
import com.example.j35a.visual.DistantGlazing;
import com.example.j35a.visual.CanopyFinish;
import com.example.j35a.visual.CameraMove;
import org.joml.Intersectionf;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.nio.file.*;
import java.util.*;

/** Compare every corner of the shipped glass against the original unindexed stream. */
public final class GlazingMeshChecks {
    private static int checks;
    public static void main(String[] args)throws Exception {
        List<float[]> positions=new ArrayList<>(),uvs=new ArrayList<>(),normals=new ArrayList<>();
        Map<String,List<Float>> parts=new LinkedHashMap<>();String group="airframe",material="skin";
        try(var lines=Files.lines(Path.of(args[0]))) {
            for(String line:(Iterable<String>)lines::iterator) {
                if(line.isBlank()||line.startsWith("#"))continue;
                String[] w=line.trim().split("\\s+");
                switch(w[0]) {
                    case "v" -> positions.add(new float[]{Float.parseFloat(w[1]),Float.parseFloat(w[2]),Float.parseFloat(w[3])});
                    case "vt" -> uvs.add(new float[]{Float.parseFloat(w[1]),1-Float.parseFloat(w[2])});
                    case "vn" -> normals.add(new float[]{Float.parseFloat(w[1]),Float.parseFloat(w[2]),Float.parseFloat(w[3])});
                    case "g" -> group=w[1];case "usemtl" -> material=w[1];
                    case "f" -> {
                        if(!material.contains("glass"))continue;
                        check(w.length==4);var target=parts.computeIfAbsent(group+"/"+material,k->new ArrayList<>());
                        for(int i=1;i<4;i++) {
                            String[] ids=w[i].split("/");
                            for(float f:positions.get(Integer.parseInt(ids[0])-1))target.add(f);
                            for(float f:uvs.get(Integer.parseInt(ids[1])-1))target.add(f);
                            for(float f:normals.get(Integer.parseInt(ids[2])-1))target.add(f);
                        }
                    }
                }
            }
        }
        int original=0,shared=0,submitted=0,panes=0;
        Random random=new Random(79);
        for(var part:parts.entrySet()) {
            float[] source=new float[part.getValue().size()];for(int i=0;i<source.length;i++)source[i]=part.getValue().get(i);
            float[] saved=source.clone();var mesh=new GlazingMesh(source);
            if(Set.of("windscreen/glass","canopy/glass").contains(part.getKey())) {
                verifyFinish(mesh);
                verifyDistance(part.getKey(),mesh);
                verifyCameraClearance(part.getKey(),source);
                panes++;
            }
            check(Arrays.equals(saved,source));check(mesh.quads.length==source.length/24*4);
            for(int i=0;i<mesh.quads.length;i++) {
                int before=i/4*24+Math.min(i%4,2)*8,after=mesh.quads[i]*8;
                for(int f=0;f<8;f++)check(Float.floatToRawIntBits(source[before+f])==Float.floatToRawIntBits(mesh.vertices[after+f]));
            }
            for(int camera=0;camera<32;camera++) {
                float x=(random.nextFloat()-.5f)*60,y=(random.nextFloat()-.5f)*40,z=(random.nextFloat()-.5f)*60;
                for(int i=0;i<mesh.quads.length;i++) {
                    int n=i/4*24+Math.min(i%4,2)*8;
                    float dx=x-source[n],dy=y-source[n+1],dz=z-source[n+2];
                    float dot=Math.abs((dx*source[n+5]+dy*source[n+6]+dz*source[n+7])/(float)Math.sqrt(dx*dx+dy*dy+dz*dz+.00001f));
                    int alpha=(int)((.52f+.48f*(float)Math.pow(1-Math.min(1,dot),3))*255f);
                    check(alpha==GlazingMesh.alpha(mesh.vertices,mesh.quads[i]*8,x,y,z));
                }
            }
            original+=source.length/8;shared+=mesh.vertices.length/8;submitted+=mesh.quads.length;
            System.out.println(part.getKey()+": "+source.length/8+" source corners -> "+mesh.vertices.length/8+" shared; sorted output "+mesh.quads.length);
        }
        check(parts.size()==4);check(panes==2);check(shared<original/2);
        verifyFrame();
        // Close positions with different UV, normals or signed-zero coordinates must remain distinct.
        float[] seam=new float[24];seam[8]=Float.MIN_VALUE;seam[19]=1;
        check(new GlazingMesh(seam).vertices.length==24);
        seam=new float[24];seam[13]=1;seam[16]=-0.0f;
        check(new GlazingMesh(seam).vertices.length==24);
        check(new GlazingMesh(new float[0]).quads.length==0);
        boolean rejected=false;try{new GlazingMesh(new float[8]);}catch(IllegalArgumentException e){rejected=true;}check(rejected);
        rejected=false;seam[0]=Float.NaN;try{new GlazingMesh(seam);}catch(IllegalArgumentException e){rejected=true;}check(rejected);
        System.out.println("Glass: "+checks+" checks; "+shared+" computations instead of "+submitted+"; corner order and quantized alpha preserved");
    }
    private static void verifyFrame() {
        // Four faces share a centre position with four different UVs. The
        // radial seams must not get the highlight belonging to the outside rim.
        float[][] corners={{-1,-1},{1,-1},{1,1},{-1,1}};
        float[] stream=new float[4*24];
        for(int i=0;i<4;i++) {
            int p=i*24;
            stream[p+3]=.25f*i;
            stream[p+6]=1;
            for(int j=0;j<2;j++) {
                int q=p+8+j*8;
                stream[q]=corners[(i+j)%4][0];
                stream[q+2]=corners[(i+j)%4][1];
                stream[q+6]=1;
            }
        }
        var panel=new GlazingMesh(stream);
        for(int i=0;i<panel.quads.length;i+=4) {
            check(panel.frameAt(panel.quads[i])==0);
            check(panel.frameAt(panel.quads[i+1])==1 && panel.frameAt(panel.quads[i+2])==1);
        }
        int[] colors=new int[panel.vertices.length/8];
        var eye=new Vector3f(0,2,0);
        var rotation=new Quaternionf();
        CanopyFinish.shade(panel,colors,eye,rotation,0,0,0);
        int peak=colors[0];
        CanopyFinish.shade(panel,colors,eye,rotation,0,.5f,0);
        check((peak>>>24)>(colors[0]>>>24)+20 && (peak&255)>(colors[0]&255));
        check((colors[0]>>>24)<60);
        CanopyFinish.shade(panel,colors,eye,rotation,0,0,1);
        check((peak>>>24)>(colors[0]>>>24)+20);
    }
    private static void verifyDistance(String label,GlazingMesh mesh) {
        var small=DistantGlazing.build(mesh);
        System.out.println(label+" sorted faces: "+mesh.quads.length/4+" -> "+small.quads.length/4);
        check(small.quads.length<mesh.quads.length*.7f);
        check(edges(mesh).equals(edges(small)));
        check(Arrays.equals(small.quads,DistantGlazing.build(mesh).quads));
        var source=new HashSet<String>();
        for(int i=0;i<mesh.vertices.length;i+=8)source.add(Arrays.toString(Arrays.copyOfRange(mesh.vertices,i,i+8)));
        for(int i=0;i<small.vertices.length;i+=8)
            check(source.contains(Arrays.toString(Arrays.copyOfRange(small.vertices,i,i+8))));
        check(CanopyFinish.movesWithLid(label.split("/")[0]));
        check(!CanopyFinish.movesWithLid("airframe"));
        for (int n=0;n<mesh.vertices.length;n+=8) {
            var p=new Vector3f(mesh.vertices[n],mesh.vertices[n+1],mesh.vertices[n+2]);
            for(int i=0;i<=20;i++) {
                var q=new Vector3f(p);
                q.sub(0,CanopyFinish.HINGE_Y,CanopyFinish.HINGE_Z)
                        .rotateX(CanopyFinish.angle(i/20f)).add(0,CanopyFinish.HINGE_Y,CanopyFinish.HINGE_Z);
                check(q.y >= p.y-1e-5f);
                check(q.distance(0,1.01f,4.5f)>.21f);
                if(i==20 && p.z<4.01f) check(q.z>p.z+.54f && q.y>p.y+1.2f);
                if(p.z>=6.6399f) check(q.distance(p)<1e-5f);
                check(q.distance(0,1,5.25f)<2.49f);
            }
        }
        var behind=new Vector3f(0,1,-23);
        check(DistantGlazing.use(behind,1.42f,-1,900));
        check(!DistantGlazing.use(behind,1.42f,-1,2160));
        check(!DistantGlazing.use(behind,3,-1,900));
        check(!DistantGlazing.use(behind,1.42f,0,900));
        check(!DistantGlazing.use(new Vector3f(0,1,23),1.42f,-1,900));
        check(!DistantGlazing.use(new Vector3f(0,1,5),.1f,-1,900));
        check(!DistantGlazing.use(20,1.42f,-1,900));
        check(DistantGlazing.use(40,1.42f,-1,900));
        check(!DistantGlazing.use(40,4.2f,-1,900));
        check(!DistantGlazing.use(40,1.42f,-1,2160));
        check(!DistantGlazing.use(40,1,0,900));
        check(!DistantGlazing.use(Float.NaN,1,-1,900));
        check(!DistantGlazing.use(40,1,-1,0));
    }
    private static Set<String> edges(GlazingMesh mesh) {
        var uses=new HashMap<String,Integer>();
        var key=new String[mesh.vertices.length/8];
        var points=new Vector3f[key.length];
        for(int i=0;i<key.length;i++) {
            int j=i*8;key[i]=Arrays.toString(Arrays.copyOfRange(mesh.vertices,j,j+8));
            points[i]=new Vector3f(mesh.vertices[j],mesh.vertices[j+1],mesh.vertices[j+2]);
        }
        for(int f=0;f<mesh.quads.length;f+=4) {
            Vector3f a=points[mesh.quads[f]],b=points[mesh.quads[f+1]],c=points[mesh.quads[f+2]];
            var normal=b.sub(a,new Vector3f()).cross(c.sub(a,new Vector3f()));
            check(normal.lengthSquared()>0 && normal.y>=-1e-7f);
            for(int j=0;j<3;j++) {
                String x=key[mesh.quads[f+j]],y=key[mesh.quads[f+(j+1)%3]];
                uses.merge(x.compareTo(y)<0?x+y:y+x,1,Integer::sum);
            }
        }
        check(uses.values().stream().allMatch(count->count<=2));
        uses.values().removeIf(n->n==2);
        return uses.keySet();
    }
    private static void verifyFinish(GlazingMesh mesh) {
        float[] source=mesh.vertices.clone();
        int[] first=new int[source.length/8],next=first.clone();
        var eye=new Vector3f(2.2f,1.35f,5.4f);
        var orientation=new Quaternionf();
        CanopyFinish.shade(mesh,first,eye,orientation,0,0,0);
        int lo=255,hi=0;
        for(int col:first) {
            int alpha=col>>>24;lo=Math.min(lo,alpha);hi=Math.max(hi,alpha);
            check(alpha>=28&&alpha<229);
        }
        check(hi-lo>50);
        CanopyFinish.shade(mesh,next,eye,orientation,0,(float)Math.PI,0);
        check(!Arrays.equals(first,next));
        int[] night=next.clone();
        int dark=255,bright=0;
        for(int color:night) {
            dark=Math.min(dark,color&255);bright=Math.max(bright,color&255);
            check((color>>>24)>=28 && (color>>>24)<210);
        }
        check(bright-dark>35);
        CanopyFinish.shade(mesh,next,eye,orientation,0,(float)Math.PI,1);
        check(!Arrays.equals(night,next));
        CanopyFinish.shade(mesh,next,eye,orientation,1,(float)Math.PI,0);
        check(!Arrays.equals(night,next));
        CanopyFinish.shade(mesh,next,eye,orientation,0,(float)Math.PI,0);
        check(Arrays.equals(night,next));
        CanopyFinish.shade(mesh,next,eye,orientation,1,0,0);
        check(!Arrays.equals(first,next));
        // A pane opened in place must match an identically oriented whole
        // model with the camera transformed back into the closed coordinates.
        var rotated=new Quaternionf().rotationX(CanopyFinish.SWING);
        var local=new Vector3f(eye).sub(0,CanopyFinish.HINGE_Y,CanopyFinish.HINGE_Z)
                .rotateX(-CanopyFinish.SWING).add(0,CanopyFinish.HINGE_Y,CanopyFinish.HINGE_Z);
        int[] expected=next.clone();
        CanopyFinish.shade(mesh,expected,local,rotated,0,0,0);
        for(int i=0;i<next.length;i++)for(int bit=0;bit<32;bit+=8)
            check(Math.abs(((expected[i]>>>bit)&255)-((next[i]>>>bit)&255))<=1);
        // Revisiting an earlier camera keyframe must be deterministic.
        CanopyFinish.shade(mesh,next,eye,orientation,0,0,0);
        check(Arrays.equals(first,next)&&Arrays.equals(mesh.vertices,source));
        int frame=0,clear=0;
        for(int i=0;i<first.length;i++) {
            float w=mesh.frameAt(i);
            check(w>=0&&w<=1);
            if(w>.99f)frame++;
            if(w==0)clear++;
        }
        check(frame>40 && clear>first.length/2);
        int[] prior=new int[next.length];
        for(int step=0;step<=320;step++) {
            float angle=.7f+.006f*step;
            var camera=new Vector3f(1.7f*(float)Math.sin(angle),1.3f,4.9f-1.7f*(float)Math.cos(angle));
            CanopyFinish.shade(mesh,next,camera,orientation,0,0,0);
            if(step>0)for(int i=0;i<next.length;i++)for(int shift=0;shift<32;shift+=8)
                check(Math.abs(((next[i]>>>shift)&255)-((prior[i]>>>shift)&255))<=18);
            System.arraycopy(next,0,prior,0,next.length);
        }
        CanopyFinish.shade(mesh,next,eye,orientation,0,0,0);
        check(Arrays.equals(first,next));
        System.out.println("PASS: 321 canopy camera positions, "+frame+" frame corners and "+clear+" clear corners");
        // Check the actual pane corners through both low-sun transitions,
        // including a discontinuous seek back into twilight.
        for(int sign:new int[]{-1,1}) {
            int[] previous=new int[next.length], saved=null;
            for(int step=0;step<=480;step++) {
                float angle=sign*(.8f+step*.003f);
                CanopyFinish.shade(mesh,next,eye,orientation,0,angle,0);
                if(step==230)saved=next.clone();
                for(int i=0;i<next.length;i++) {
                    int alpha=next[i]>>>24;
                    check(alpha>=28&&alpha<234);
                    if(step>0)for(int shift=0;shift<32;shift+=8) {
                        int delta=((next[i]>>>shift)&255)-((previous[i]>>>shift)&255);
                        check(Math.abs(delta)<=6);
                    }
                }
                System.arraycopy(next,0,previous,0,next.length);
            }
            CanopyFinish.shade(mesh,next,eye,orientation,0,sign*(.8f+230*.003f),0);
            check(Arrays.equals(next,saved));
        }
    }
    /** Bound the clearance of the actual piecewise linear path, including between rendered frames. */
    private static void verifyCameraClearance(String pane,float[] triangles) {
        final int steps=16;
        Vector3f nearest=new Vector3f();
        for (CameraMove move : CameraMove.values()) {
            float clearance=Float.POSITIVE_INFINITY;
            for(int t=0;t<CameraMove.DURATION;t+=CameraMove.SPACING) {
                var a=move.sample(t);
                var b=move.sample(t+CameraMove.SPACING);
                Vector3f start=new Vector3f((float)a.x(),(float)a.y(),(float)a.z());
                Vector3f end=new Vector3f((float)b.x(),(float)b.y(),(float)b.z());
                float halfStep=start.distance(end)/(2*steps);
                for (int s=0;s<=steps;s++) {
                    var eye=new Vector3f(start).lerp(end,(float)s/steps);
                    float distance2=Float.POSITIVE_INFINITY;
                    for(int i=0;i<triangles.length;i+=24) {
                        Intersectionf.findClosestPointOnTriangle(
                                triangles[i],triangles[i+1],triangles[i+2],
                                triangles[i+8],triangles[i+9],triangles[i+10],
                                triangles[i+16],triangles[i+17],triangles[i+18],
                                eye.x,eye.y,eye.z,nearest);
                        distance2=Math.min(distance2,nearest.distanceSquared(eye));
                    }
                    clearance=Math.min(clearance,(float)Math.sqrt(distance2)-halfStep);
                }
            }
            if (!(clearance>.12f)) throw new AssertionError(move+" too close to "+pane+" at "+clearance);
            System.out.println("Camera clearance "+move+" "+pane+" > "+clearance);
        }
    }
    private static void check(boolean value) {checks++;if(!value)throw new AssertionError("Glass check "+checks);}
}
