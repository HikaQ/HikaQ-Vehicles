import com.example.j35a.visual.MeshTangents;
import java.util.Random;

public final class MeshTangentChecks {
    private static int checks;
    public static void main(String[] args) {
        Random random=new Random(35);
        for (int i=0;i<500;i++) {
            float u=.1f+random.nextFloat()*3,v=.1f+random.nextFloat()*3;
            float[] mesh={0,0,0,0,0,0,0,1, 2,0,0,u,0,0,0,1, 0,3,0,0,v,0,0,1};
            float[] copy=mesh.clone(),t=MeshTangents.build(mesh);
            check(java.util.Arrays.equals(mesh,copy));
            for (int corner=0;corner<3;corner++) {
                int o=corner*4;check(Math.abs(t[o]-1)<1e-5 && Math.abs(t[o+1])<1e-5 && Math.abs(t[o+2])<1e-5 && t[o+3]==1);
            }
            mesh[11]=-u;t=MeshTangents.build(mesh);check(t[0]<-.999f && t[3]==-1);
            mesh[11]=mesh[20]=0;t=MeshTangents.build(mesh);
            for (int c=0;c<3;c++) { int o=c*4;check(Float.isFinite(t[o]) && Math.abs(t[o]*t[o]+t[o+1]*t[o+1]+t[o+2]*t[o+2]-1)<1e-5); }
        }
        boolean rejected=false;try { MeshTangents.build(new float[8]); } catch (IllegalArgumentException expected) { rejected=true; }
        check(rejected);check(MeshTangents.build(new float[0]).length==0);
        System.out.println("Mesh tangents: "+checks+" checks passed");
    }
    private static void check(boolean condition) { checks++;if(!condition)throw new AssertionError("check "+checks); }
}
