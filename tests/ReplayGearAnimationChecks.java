import com.example.j35a.visual.ReplayGearAnimation;
import java.util.UUID;

public final class ReplayGearAnimationChecks {
    private static int checks;
    public static void main(String[] args) {
        UUID replay=UUID.randomUUID(),plane=UUID.randomUUID();
        var a=new ReplayGearAnimation(replay,plane,194,40,2193);
        require(a.progress(replay,plane,193.99,1)==1,"takeoff wheels retained");
        require(a.progress(replay,plane,194,1)==1,"start fully extended");
        require(a.progress(replay,plane,214,1)==.5f,"halfway through retraction");
        require(a.progress(replay,plane,234,1)==0,"fully retracted");
        require(a.progress(replay,plane,2193,1)==1,"ground section restores original");
        require(a.progress(UUID.randomUUID(),plane,210,.72f)==.72f,"unrelated recording unchanged");
        require(a.progress(replay,UUID.randomUUID(),210,.72f)==.72f,"other aircraft unchanged");
        require(a.progress(null,plane,210,.72f)==.72f,"live gameplay unchanged");
        require(a.progress(replay,plane,Double.NaN,.72f)==.72f,"missing replay clock unchanged");
        float previous=1;
        for(int frame=0;frame<=120;frame++) {
            double time=194+frame/3.0;float progress=a.progress(replay,plane,time,1);
            require(progress>=0&&progress<=previous,"60fps animation is continuous and monotonic");previous=progress;
            a.progress(replay,plane,1800,1);a.progress(replay,plane,50,1);
            require(a.progress(replay,plane,time,1)==progress,"seek order cannot change the result");
        }
        for(double duration:new double[]{0,-1,Double.NaN,Double.POSITIVE_INFINITY}) {
            boolean failed=false;try{new ReplayGearAnimation(replay,plane,194,duration,2193);}catch(IllegalArgumentException e){failed=true;}
            require(failed,"invalid duration rejected");
        }
        System.out.println("PASS: "+checks+" replay gear assertions");
    }
    private static void require(boolean b,String message){checks++;if(!b)throw new AssertionError(message);}
}
