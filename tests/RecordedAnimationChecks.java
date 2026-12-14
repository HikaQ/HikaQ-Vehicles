import com.example.j35a.visual.RecordedAnimationTrack;
import org.joml.Vector3f;
import java.util.*;

public final class RecordedAnimationChecks {
    private static int checks;
    private static void eq(float a,float b,String name) {
        checks++;if(!Float.isFinite(a)||Math.abs(a-b)>1e-6f)throw new AssertionError(name+": "+a+" != "+b);
    }
    private static void legacy(RecordedAnimationTrack.Builder b,int t,boolean open,boolean parked,Vector3f input) {
        b.sample(t,false,0,new Vector3f(),open,parked,input);
    }
    public static void main(String[] args) {
        var b=new RecordedAnimationTrack.Builder();
        legacy(b,0,false,true,new Vector3f());legacy(b,22,true,true,new Vector3f());
        legacy(b,102,false,true,new Vector3f());
        legacy(b,164,false,false,new Vector3f(1,-1,.5f));legacy(b,204,false,false,new Vector3f(-1,1,-.5f));
        legacy(b,244,false,true,new Vector3f(-1,1,-.5f));
        var old=b.build();
        eq(old.at(0,22,9),0,"old target change starts from known phase");
        eq(old.at(0,50,9),.7f,"regression: seek at 50 equals full playback, not 0.525");
        eq(old.at(0,130,9),.3f,"closing seek does not depend on earlier preview");
        eq(old.at(1,170,9),.96f,"servo in-flight seek is not prematurely at full deflection");
        eq(old.at(2,167,9),-.48f,"opposite aileron");eq(old.at(3,168,9),.5f,"partial rudder target");
        eq(old.at(1,210,9),.04f,"servo reverses from its current phase");
        eq(old.at(1,247,9),-.52f,"parking returns to neutral at servo speed");
        eq(old.at(1,251,9),0,"parked neutral");
        // Reversing a canopy before its first movement completes.
        var reverse=new RecordedAnimationTrack.Builder();legacy(reverse,0,false,true,new Vector3f());
        legacy(reverse,10,true,true,new Vector3f());legacy(reverse,30,false,true,new Vector3f());
        eq(reverse.build().at(0,40,9),.25f,"partial canopy reversal");
        // Exact new metadata is authoritative even when its target disagrees.
        var recorded=new RecordedAnimationTrack.Builder();
        recorded.sample(10,true,.4f,new Vector3f(.5f,-.5f,0),false,true,new Vector3f());
        recorded.sample(11,true,.425f,new Vector3f(.66f,-.66f,.16f),false,true,new Vector3f());
        recorded.sample(20,true,.9f,new Vector3f(-1),false,true,new Vector3f());
        recorded.gap(21,true);recorded.sample(30,true,.2f,new Vector3f(),true,true,new Vector3f());
        var exact=recorded.build();
        eq(exact.at(0,9.9f,.8f),.8f,"no actor yet");eq(exact.at(0,10.5,9),.4125f,"exact half frame");
        eq(exact.at(1,10.5,9),.58f,"fractional servo sample");
        eq(exact.at(0,19.5,9),.425f,"no invented movement before snapshot jump");
        eq(exact.at(0,25,.6f),.6f,"removed aircraft fallback");eq(exact.at(0,30,9),.2f,"restored phase");
        recorded.sample(30,true,1,new Vector3f(1),true,true,new Vector3f());
        eq(exact.at(0,30,9),.2f,"published track is immutable");
        for(double tick:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY,1e15})eq(exact.at(0,tick,.3f),.3f,"invalid clock");
        // A continuous chunk snapshot must not restart a known old animation.
        var chunks=new RecordedAnimationTrack.Builder();legacy(chunks,0,false,true,new Vector3f());legacy(chunks,10,true,true,new Vector3f());
        chunks.gap(20,false);legacy(chunks,20,true,true,new Vector3f());
        eq(chunks.build().at(0,30,9),.5f,"continuous snapshot retains history");
        chunks.gap(32,true);legacy(chunks,32,true,true,new Vector3f());
        eq(chunks.build().at(0,32,9),1,"actual respawn resets unknown legacy phase");
        float[][] reference=new float[4][1801];
        for(int c=0;c<4;c++)for(int i=0;i<1801;i++)reference[c][i]=old.at(c,i/3.0,0);
        var shuffled=new ArrayList<Integer>();for(int i=0;i<1801;i++)shuffled.add(i);Collections.shuffle(shuffled,new Random(69));
        for(int c=0;c<4;c++)for(int i:shuffled)eq(old.at(c,i/3.0,0),reference[c][i],"random 60fps seek");
        for(int start:new int[]{0,22,48,102,128,164,168,204,244})for(int frame=0;frame<60;frame++)for(int c=0;c<4;c++)
            eq(old.at(c,start+frame/3.0,0),reference[c][start*3+frame],"segment equals whole export");
        System.out.println("PASS: "+checks+" recorded canopy and surface assertions");
    }
}
