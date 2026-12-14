import com.example.j35a.visual.LandingGearPose;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.nio.file.*;
import java.util.*;

public final class LandingGearChecks {
    private static int checks;
    private static final List<String> PARTS=List.of("gear_nose","gear_port","gear_starboard",
            "gear_wheel_port","gear_wheel_starboard","gear_brace_nose_upper","gear_brace_nose_lower",
            "gear_brace_port_upper","gear_brace_port_lower","gear_brace_starboard_upper","gear_brace_starboard_lower",
            "gear_wheel_nose","gear_axle_nose","gear_axle_port","gear_axle_starboard",
            "gear_lower_nose","gear_lower_port","gear_lower_starboard","gear_torque_nose_upper","gear_torque_nose_lower",
            "gear_torque_port_upper","gear_torque_port_lower","gear_torque_starboard_upper","gear_torque_starboard_lower");
    public static void main(String[] args)throws Exception {
        List<String> samples=new ArrayList<>();
        for(int i=0;i<=100;i++) {
            float down=i/100f;
            require(LandingGearPose.doorOpen(down)==1||LandingGearPose.fold(down)==1,"doors cannot close on moving gear");
            for(boolean nose:new boolean[]{false,true})for(int side:new int[]{-1,1}) {
                Matrix4f m=LandingGearPose.leg(nose,side,down);
                Vector3f h=LandingGearPose.pivot(nose,side);
                near(m.transformPosition(new Vector3f(h)),h,"trunnion stays attached to airframe");
                Vector3f[] link=LandingGearPose.brace(nose,side,down),rest=LandingGearPose.brace(nose,side,1);
                near(link[0],rest[0],"brace root remains fixed");
                for(int k=0;k<2;k++) {
                    require(Math.abs(link[k].distance(link[k+1])-(nose?.80:.70))<1e-5,"rigid links retain length");
                    Matrix4f lm=LandingGearPose.braceTransform(nose,side,k==1,down);
                    near(lm.transformPosition(new Vector3f(rest[k])),link[k],"brace start meets hinge");
                    near(lm.transformPosition(new Vector3f(rest[k+1])),link[k+1],"brace end meets hinge");
                }
            }
            Vector3f left=LandingGearPose.wheel(1,down).transformPosition(new Vector3f(1.37f,-1.79f,-1.21f));
            Vector3f right=LandingGearPose.wheel(-1,down).transformPosition(new Vector3f(-1.37f,-1.79f,-1.21f));
            near(new Vector3f(-left.x,left.y,left.z),right,"left/right wheels retract symmetrically");
            require(left.x>.9&&right.x<-.9,"main wheels never enter central belly");
            require(left.z>=-1.21001,"main wheels move forward, not sideways or aft");
            List<String> entries=new ArrayList<>();
            for(String part:PARTS) {
                Matrix4f m=LandingGearPose.part(part,down);
                for(float n:m.get(new float[16]))require(Float.isFinite(n),"finite transform at every pose");
                if(i==100)require(m.equals(new Matrix4f(),1e-5f),"deployed mesh pose is preserved");
                entries.add("\""+part+"\":"+Arrays.toString(m.get(new float[16])));
            }
            samples.add("{\"down\":"+down+",\"doorOpen\":"+LandingGearPose.doorOpen(down)+",\"parts\":{"+String.join(",",entries)+"}}");
        }
        require(LandingGearPose.doorOpen(0)==0,"stowed doors shut");
        require(LandingGearPose.doorOpen(1)==1,"deployed doors open");
        Vector3f stowed=LandingGearPose.wheel(1,0).transformPosition(new Vector3f(1.37f,-1.79f,-1.21f));
        require(stowed.z>-.3&&stowed.y>-.3,"main wheel reaches forward side bay");
        Vector3f nose=LandingGearPose.leg(true,1,0).transformPosition(new Vector3f(0,-1.89f,5.25f));
        require(nose.z>6.2&&nose.z<6.4&&nose.y>-.3,"nose wheel reaches forward bay behind optical pod");
        // A seek into the middle must reproduce the same complete linkage,
        // even after seeing both endpoints and a reversed playback order.
        for(String name:PARTS) {
            Matrix4f expected=LandingGearPose.part(name,.5f);
            for(float down:new float[]{0,1,.1f,.9f,.22f,0,1})LandingGearPose.part(name,down);
            require(expected.equals(LandingGearPose.part(name,.5f)),"seek order does not affect linkage");
        }
        for(float down:new float[]{1,.98f,.95f,.92f})for(float load:new float[]{0,.055f,.12f})for(float steer:new float[]{-.6283f,0,.6283f})for(float turns:new float[]{0,.375f}) {
            List<String> entries=new ArrayList<>();
            for(String part:PARTS) {
                Matrix4f m=LandingGearPose.part(part,down,steer,load,turns);
                entries.add("\""+part+"\":"+Arrays.toString(m.get(new float[16])));
            }
            samples.add("{\"down\":"+down+",\"compression\":"+load+",\"steering\":"+steer+",\"doorOpen\":"+LandingGearPose.doorOpen(down)+",\"parts\":{"+String.join(",",entries)+"}}");
        }
        if(args.length>0) {
            Path out=Path.of(args[0]);Files.createDirectories(out.getParent());
            Files.writeString(out,"["+String.join(",\n",samples)+"]");
        }
        System.out.println("PASS: "+checks+" landing-gear geometry and sequence assertions");
    }
    private static void near(Vector3f a,Vector3f b,String message){require(a.distance(b)<1e-5,message+": "+a+" vs "+b);}
    private static void require(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
}
