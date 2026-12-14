import com.example.j35a.visual.*;
import org.joml.Vector3f;
import java.util.*;

public final class AircraftMechanicsChecks {
    static int checks;
    static AircraftMechanics.Input input(double d,double yaw,boolean ground,int throttle,boolean burner) {
        return new AircraftMechanics.Input(d,yaw,Math.abs(d),0,ground,true,0,throttle,burner);
    }
    public static void main(String[] args) {
        float rest=AircraftMechanics.REST_COMPRESSION;
        var still=new AircraftMechanics.Pose(new Vector3f(0,2,0),0,rest,0);
        require(still.strutsAtRest(1)&&still.wheelsAtRestAngle(),"integral turns at rest");
        require(!still.strutsAtRest(.999f)&&!still.strutsAtRest(0),"animated gear always draws independently");
        require(!new AircraftMechanics.Pose(new Vector3f(),.01f,rest,0).strutsAtRest(1),"steering invalidates strut pose");
        require(!new AircraftMechanics.Pose(new Vector3f(),0,rest+.001f,0).strutsAtRest(1),"suspension invalidates strut pose");
        for(int i=0;i<3;i++) {
            var rolled=new AircraftMechanics.Pose(new Vector3f().setComponent(i,.5f),0,rest,0);
            require(rolled.strutsAtRest(1)&&!rolled.wheelsAtRestAngle(),"independent wheel "+i);
        }
        var state=new AircraftMechanics.State();
        for(int i=0;i<100;i++)state.step(input(.2,0,true,0,false));
        near(state.phases().x,20/(Math.PI*.8),2e-5,"main travel odometer");
        near(state.phases().z,20/(Math.PI*.6),2e-5,"nose radius odometer");
        near(state.controls().y,AircraftMechanics.REST_COMPRESSION,1e-6,"static loading settles");
        float stopped=state.phases().x;
        for(int i=0;i<20;i++)state.step(input(0,0,true,0,false));
        near(state.phases().x,stopped,1e-6,"stopped wheel holds phase");
        var turn=new AircraftMechanics.State();
        for(int i=0;i<15;i++)turn.step(input(.2,.3,true,30,false));
        require(turn.phases().x>turn.phases().y,"outside wheel travels farther");
        require(turn.controls().x<0,"positive heading turn steers toward starboard");
        var reverse=new AircraftMechanics.State();reverse.step(input(-.2,0,true,0,false));
        require(reverse.phases().x>1023,"reverse rolls backward across zero");
        near(AircraftMechanics.phase(1023.9f,.1f,.5f),0,.0001,"phase wrap interpolates forward");
        var landing=new AircraftMechanics.State();
        landing.step(input(0,0,false,70,false));float max=0;
        for(int i=0;i<60;i++) {
            landing.step(new AircraftMechanics.Input(.1,0,.1,.3,true,true,0,30,false));
            max=Math.max(max,landing.controls().y);
            require(landing.controls().y>=0&&landing.controls().y<=AircraftMechanics.MAX_COMPRESSION,"bounded shock travel");
        }
        require(max>AircraftMechanics.REST_COMPRESSION+.015,"touchdown compresses beyond static sag");
        for(int i=0;i<60;i++)landing.step(input(0,0,false,100,true));
        near(landing.controls().y,0,1e-6,"unloaded suspension extends");
        near(landing.controls().z,1,1e-6,"afterburner opens nozzle");
        for(int i=0;i<60;i++)landing.step(input(0,0,false,100,false));
        near(landing.controls().z,.18,1e-6,"military visual setting contracts nozzle");
        var restored=new AircraftMechanics.State();restored.restore(turn.phases(),turn.controls());
        require(restored.phases().equals(turn.phases())&&restored.controls().equals(turn.controls()),"recorded state restores without elapsed-time dependency");
        for(float down:new float[]{0,.2f,.5f,.92f,.95f,1})for(float compression:new float[]{0,.055f,.12f})for(boolean nose:new boolean[]{false,true})for(int side:new int[]{-1,1}) {
            float c=compression*AircraftMechanics.downGate(down);
            Vector3f[] b=LandingGearPose.brace(nose,side,down,c);
            near(b[0].distance(b[1]),nose?.8:.7,2e-6,"upper brace length");
            near(b[1].distance(b[2]),nose?.8:.7,2e-6,"lower brace length");
            Vector3f[] t=LandingGearPose.torque(nose,side,c);
            near(t[0].distance(t[1]),nose?.3:.27,2e-6,"upper torque link length");
            near(t[1].distance(t[2]),nose?.3:.27,2e-6,"lower torque link length");
            String name="gear_wheel_"+(nose?"nose":side>0?"port":"starboard");
            var center=LandingGearPose.wheelCenter(nose,side);
            var a=LandingGearPose.part(name,down,.5f,compression,0).transformPosition(new Vector3f(center));
            var r=LandingGearPose.part(name,down,.5f,compression,.37f).transformPosition(new Vector3f(center));
            near(a.distance(r),0,2e-6,"rolling does not displace wheel center");
            if(down==1)near(a.y+2.19-c-(nose?.3:.4),0,2e-6,"sag leaves tire on runway");
            if(down<.92f)require(LandingGearPose.part(name,down,.5f,compression,0).equals(LandingGearPose.part(name,down,0,0,0),1e-6f),"steering and loading clear before retraction");
        }
        float[] v={1,0,-1,0,0,1,0,0, 1,0,-2,1,0,1,0,0, .98f,.2f,-2,1,1,.98f,.2f,0};
        float[] tangent=MeshTangents.build(v),target=v.clone(),tg=tangent.clone();
        float previous=0;
        for(int k=0;k<=100;k++) {
            float opening=k/100f;NozzleDeformation.apply(v,tangent,target,tg,0,-1,-2,opening);
            near(target[0],1,1e-7,"nozzle root stays fixed");
            require(target[8]>=previous,"mouth expands monotonically");previous=target[8];
            for(int i=0;i<v.length;i+=8) {
                near(target[i+2],v[i+2],0,"nozzle does not move longitudinally");
                var n=new Vector3f(target[i+5],target[i+6],target[i+7]);int j=i/2;
                near(n.length(),1,2e-6,"deformed normal normalized");
                near(n.dot(new Vector3f(tg[j],tg[j+1],tg[j+2])),0,2e-6,"tangent remains perpendicular");
            }
        }
        NozzleDeformation.apply(v,tangent,target,tg,0,-1,-2,.35f);float[] expected=target.clone();
        for(int k:new int[]{90,0,10,60,35})NozzleDeformation.apply(v,tangent,target,tg,0,-1,-2,k/100f);
        require(Arrays.equals(expected,target),"nozzle pose independent of evaluation order");
        var cache=new com.example.j35a.visual.NozzlePoseCache(v,tangent,0,-1,-2);
        var wide=cache.at(1);var narrow=cache.at(.18f);
        float[] wideMesh=wide.vertices.clone(),narrowMesh=narrow.vertices.clone();
        for(int i=0;i<200;i++) {
            require(cache.at(1)==wide&&cache.at(.18f)==narrow,"two aircraft retain separate stable nozzle buffers");
            require(Arrays.equals(wide.vertices,wideMesh)&&Arrays.equals(narrow.vertices,narrowMesh),"alternating planes cannot overwrite each other's nozzle geometry");
        }
        require(cache.updates()==2,"stable formation causes no extra nozzle deformation or GPU revision");
        var identities=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<float[],Boolean>());
        identities.add(wide.vertices);identities.add(narrow.vertices);
        long revisions=0;
        for(float opening:new float[]{.35f,.9f,.2f,.51f,.32f,.77f,.6f,.28f,.35f,1,.18f}) {
            var pose=cache.at(opening);identities.add(pose.vertices);revisions+=pose.revision;
            NozzleDeformation.apply(v,tangent,target,tg,0,-1,-2,Math.round(opening*10000)/10000f);
            require(Arrays.equals(target,pose.vertices)&&Arrays.equals(tg,pose.tangents),"cache and eviction preserve original vertices, normals and tangents exactly");
        }
        require(identities.size()==com.example.j35a.visual.NozzlePoseCache.CAPACITY&&revisions>identities.size(),"pose memory stays bounded and evicted buffers invalidate GPU uploads");
        System.out.println("PASS: "+checks+" mechanical motion assertions");
    }
    static void near(double a,double b,double e,String message){require(Double.isFinite(a)&&Math.abs(a-b)<=e,message+" "+a+" vs "+b);}
    static void require(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
}
