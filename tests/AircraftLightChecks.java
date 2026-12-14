import com.example.j35a.visual.AircraftLights;
import com.example.j35a.visual.LampFinish;
import java.util.HashSet;
public class AircraftLightChecks {
    static int checks;
    static void expect(int mode,boolean pilot,boolean parked,int throttle,float gear,boolean nav,boolean landing) {
        var state=AircraftLights.state(mode,pilot,parked,throttle,gear);checks++;
        if(state.navigation()!=nav||state.landing()!=landing)throw new AssertionError("Unexpected lamp state: "+state);
    }
    public static void main(String[] args) {
        expect(0,false,true,0,1,false,false); // Empty parked aircraft.
        expect(0,true,true,0,1,true,true); // Occupied cockpit, engine idle.
        expect(0,false,false,0,1,true,true); // Taxi/flight, including older recordings.
        expect(0,false,true,50,1,true,true);
        expect(1,false,true,0,1,true,true); // Static filming override.
        for(int mode:new int[]{0,1})for(float gear:new float[]{0,.1f,.5f,.994f,Float.NaN})
            expect(mode,true,false,80,gear,true,false);
        for(float gear:new float[]{0,.5f,1})expect(2,true,false,100,gear,false,false);
        expect(-12,true,false,0,1,true,true);
        expect(127,false,true,0,1,false,false);
        if(AircraftLights.nextMode(0)!=1||AircraftLights.nextMode(1)!=2||AircraftLights.nextMode(2)!=0)
            throw new AssertionError("Mode cycle");
        System.out.println("PASS: "+checks+" aircraft lighting scenarios and mode cycle");
        testLampFinish();
    }
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Lamp finish regression");
    }
    private static long tile(int x,int z) {
        return ((long)x<<32) | (z&0xffffffffL);
    }
    private static void testLampFinish() {
        float noon=LampFinish.night(0), midnight=LampFinish.night((float)Math.PI);
        require(noon==0 && midnight==1);
        require(Math.abs(LampFinish.night((float)Math.PI/2)-.5)<1e-5);
        require(LampFinish.headOn(-1)==0 && LampFinish.headOn(1)==1);
        require(LampFinish.aboveWing(-.1)==0 && LampFinish.aboveWing(.6)==1);
        require(LampFinish.aboveWing(.08)>.8);
        for(float night : new float[]{0,.5f,1}) {
            int port=LampFinish.navTint(true,night), starboard=LampFinish.navTint(false,night);
            require((port>>>24)==255 && (starboard>>>24)==255);
            require((port>>16&255)>(port>>8&255) && (starboard>>8&255)>(starboard>>16&255));
        }
        require(LampFinish.visibility(160)==0 && LampFinish.visibility(30)==1);
        require(LampFinish.pavement(noon,4,.95,1)==0);
        require(LampFinish.pavement(midnight,4,.95,1)>0);
        require(LampFinish.pavement(midnight,4,3,1)==0);
        require(LampFinish.pavement(midnight,4,.95,.2)==0);
        require(LampFinish.pavement(midnight,75,.95,1)==0);
        require(LampFinish.pavement(midnight,4,Double.NaN,1)==0);
        require(LampFinish.Footprint.project(0,0,0,.1)==null);
        require(LampFinish.Footprint.project(Double.NaN,0,0,1)==null);
        // Test partially covered tiles, holes, sub-block movement and negative coordinates.
        for(int i=0;i<360;i++) {
            double a=Math.toRadians(i), dx=Math.sin(a), dz=Math.cos(a);
            double x=-4689.5+i*.014, z=3527.99-i*.021;
            var patch=LampFinish.Footprint.project(x,z,dx,dz);
            require(patch!=null && patch.u(x,z)==.5f && patch.v(x,z)==0f);
            require(Math.abs(patch.u(x+6*dx,z+6*dz)-.5f)<1e-6);
            require(patch.v(x+7*dx,z+7*dz)>.5f);
            var drawn=new HashSet<Long>();
            LampFinish.Surface exposed=(bx,bz)->Math.floorMod(7*bx+3*bz,11)!=0;
            patch.spans(exposed,(left,right,row)->{
                require(left<right);
                for(int j=left;j<right;j++)require(exposed.exposed(j,row) && drawn.add(tile(j,row)));
            });
            require(drawn.size()<200);
            for(int j=0;j<=80;j++)for(int k=0;k<=20;k++) {
                double ahead=.05+j*.165, side=(k-10)*.42;
                int bx=(int)Math.floor(x+dx*ahead+dz*side);
                int bz=(int)Math.floor(z+dz*ahead-dx*side);
                require(exposed.exposed(bx,bz)==drawn.contains(tile(bx,bz)));
            }
        }
        System.out.println("PASS: lamp fade, surface holes and 360 decal headings");
    }
}
