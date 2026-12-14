import com.example.j35a.visual.RecordedVisualTrack;
import static com.example.j35a.visual.RecordedVisualTrack.*;
import org.joml.Quaternionf;
import java.util.*;

public final class RecordedVisualChecks {
    private static int checks;
    private static void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private static void near(double a,double b,String name){check(Double.isFinite(a)&&Math.abs(a-b)<1e-5,name+": "+a+" vs "+b);}
    public static void main(String[] args) {
        var b=new RecordedVisualTrack.Builder();
        b.sample(POSITION,0,0,80,0);b.sample(POSITION,10,10,80,20);b.sample(POSITION,11,12,82,24);
        b.sample(POSITION,20,10000,80,10000);
        b.sample(COCKPIT,0,0,0,0);b.sample(COCKPIT,10,.32,.32,.32);b.sample(COCKPIT,11,.48,.48,.48);
        b.sample(POWER,10,.12);b.sample(POWER,11,.18);
        b.sample(WHEELS,10,1023.9,2,3);b.sample(WHEELS,11,.1,2.5,3.5);
        b.sample(LOOK,10,30,8,0);b.sample(LOOK,11,35,12,0);
        var q=new Quaternionf().rotationZ((float)Math.PI*.5f);
        b.sample(ATTITUDE,10,0,0,0,1);b.sample(ATTITUDE,11,q.x,q.y,q.z,q.w);
        var track=b.build();
        b.sample(EFFECT_CONTROL,10,100,1,0);b.sample(EFFECT_CONTROL,11,0,0,1);
        b.sample(GROUND,10,0);b.sample(GROUND,11,1);
        var switches=b.build();
        near(switches.at(EFFECT_CONTROL,10.99)[0],100,"throttle switch does not anticipate future tick");
        near(switches.at(EFFECT_CONTROL,11)[0],0,"throttle applies on recorded tick");
        near(switches.at(GROUND,10.99)[0],0,"ground contact remains discrete");
        near(track.at(POSITION,10.5)[0],11,"fractional movement");
        near(track.at(POSITION,19.99)[0],12,"warp is a cut");near(track.at(POSITION,20)[0],10000,"warp destination");
        near(track.at(COCKPIT,10.5)[0],.4,"cockpit uses absolute clock");
        near(track.at(POWER,10.5)[0],.15,"power uses absolute clock");
        double wheel=track.at(WHEELS,10.5)[0];check(wheel<.001||wheel>1023.999,"wheel wrap takes shortest path");
        near(track.at(LOOK,10.5)[0],32.5,"pilot look");
        var angle=track.at(ATTITUDE,10.5);near(angle[2],Math.sin(Math.PI/8),"quaternion interpolation");
        check(track.at(READOUT,10)==null,"missing field retains caller fallback");
        check(track.at(POWER,Double.NaN)==null&&track.at(POWER,-1)==null,"invalid time");
        b.sample(POWER,10,.99);near(track.at(POWER,10)[0],.12,"immutable build");
        double[] copy=track.at(POWER,10);copy[0]=0;near(track.at(POWER,10)[0],.12,"immutable sample");
        b.gap(30,false);b.sample(COCKPIT,30,.5,.5,.5);b.gap(40,true);b.sample(COCKPIT,40,1,1,1);
        b.gap(50,true);b.sample(COCKPIT,60,0,0,0);
        var gaps=b.build();near(gaps.at(COCKPIT,29.5)[0],.49,"continuous chunk snapshot");
        near(gaps.at(COCKPIT,39.5)[0],.5,"replacement is a cut");
        check(gaps.at(COCKPIT,55)==null,"absent actor has no invented state");
        b.sample(POWER,70,Double.POSITIVE_INFINITY);check(b.build().at(POWER,70)==null,"invalid metadata");
        b.sample(ATTITUDE,70,0,0,0,0);check(b.build().at(ATTITUDE,70)==null,"invalid quaternion");
        var random=new Random(69);double[] ticks=new double[3000];
        for(int i=0;i<ticks.length;i++)ticks[i]=random.nextInt(1260)/60.0;
        var expected=new ArrayList<double[]>();for(double tick:ticks)expected.add(track.at(COCKPIT,tick));
        for(int i=ticks.length-1;i>=0;i--)check(Arrays.equals(expected.get(i),track.at(COCKPIT,ticks[i])),"reverse seeks");
        for(int i=0;i<60;i++) {
            double tick=10+i/60.0;
            track.at(POSITION,100);track.at(POSITION,0);
            near(track.at(POSITION,tick)[0],10+(tick-10)*2,"segment uses recorded positions after arbitrary seeks");
            near(track.at(COCKPIT,tick)[0],.32+(tick-10)*.16,"segment uses recorded cockpit after arbitrary seeks");
        }
        System.out.println("PASS: "+checks+" recorded visual assertions");
    }
}
