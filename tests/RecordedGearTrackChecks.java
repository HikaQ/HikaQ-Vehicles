import com.example.j35a.visual.RecordedGearTrack;
import com.example.j35a.visual.ReplayGearAnimation;
import java.util.*;

public final class RecordedGearTrackChecks {
    private static int checks;
    private static void eq(float actual,float expected,String name) {
        checks++;if(Math.abs(actual-expected)>1e-6f)throw new AssertionError(name+": "+actual+" != "+expected);
    }
    public static void main(String[] args) {
        NavigableMap<Integer,Float> source=new TreeMap<>();
        source.put(10,1f);source.put(21,.965f);source.put(22,.93f);source.put(23,.965f);
        source.put(24,1f);source.put(30,Float.NaN);source.put(40,0f);source.put(50,1f);
        RecordedGearTrack track=new RecordedGearTrack(source);
        source.clear(); // Published tracks must not change with the parser's working map.
        eq(track.at(9.75,.6f),.6f,"before identity exists");
        eq(track.at(10,0),1,"initial state");
        eq(track.at(19.5,0),1,"hold across sparse constant samples");
        eq(track.at(20.5,0),.9825f,"fractional recorded movement");
        eq(track.at(21,0),.965f,"integer tick equals original metadata");
        eq(track.at(22.5,0),.9475f,"reversal follows original samples");
        eq(track.at(29.75,0),1,"no invented fade before disappearance");
        eq(track.at(35,.6f),.6f,"absent actor uses fallback");
        eq(track.at(40,1),0,"respawn snapshot replaces old state");
        eq(track.at(49.9,1),0,"snapshot jump does not invent animation");
        eq(track.at(50,0),1,"jump at exact snapshot tick");
        for(double tick:new double[]{-1,Double.NaN,Double.POSITIVE_INFINITY,1e15})
            eq(track.at(tick,.7f),.7f,"invalid clock fallback");
        eq(new RecordedGearTrack(new TreeMap<>()).at(20,.4f),.4f,"legacy recording fallback");
        float[] reference=new float[241];
        for(int i=0;i<reference.length;i++)reference[i]=track.at(i/3.0,.6f);
        List<Integer> shuffled=new ArrayList<>();for(int i=0;i<reference.length;i++)shuffled.add(i);
        Collections.shuffle(shuffled,new Random(62));
        for(int i:shuffled)eq(track.at(i/3.0,.6f),reference[i],"random seek matches full export");
        for(int start:new int[]{0,10,19,21,22,30,40})
            for(int frame=0;frame<30;frame++)eq(track.at(start+frame/3.0,.6f),reference[start*3+frame],"segmented 60fps export matches full");
        UUID replay=UUID.randomUUID(),plane=UUID.randomUUID();
        var correction=new ReplayGearAnimation(replay,plane,20,4,30);
        eq(correction.progress(replay,plane,22,track.at(22,1)),.5f,"manual rescue takes priority over original recording");
        eq(correction.progress(replay,plane,40,track.at(40,1)),0,"outside rescue range use original recording");
        System.out.println("PASS: "+checks+" recorded gear timeline checks");
    }
}
