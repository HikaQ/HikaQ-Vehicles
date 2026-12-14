import com.example.j35a.visual.RainEffects;
import com.example.j35a.visual.RecordedFlightEffectTrack;
import com.example.j35a.visual.RecordedVisualTrack;
import static com.example.j35a.visual.RecordedVisualTrack.*;

final class RainChecks {
    private static int count;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        count++;
    }
    static void run() {
        var moving = new RainEffects.Motion(1.2f,true);
        check(RainEffects.spray(moving,1,1,10)==1,"rolling");
        check(RainEffects.spray(moving,1,0,10)==0,"dry");
        check(RainEffects.spray(moving,.6f,1,10)==0,"wheel retraction");
        check(RainEffects.spray(moving,1,1,0)==0,"no precocious fan");
        check(RainEffects.spray(new RainEffects.Motion(2,false),1,1,30)==0,"airborne");
        check(RainEffects.spray(RainEffects.STILL,1,1,10)==0,"parked");
        check(RainEffects.spray(new RainEffects.Motion(Float.NaN,true),1,1,30)==0,"bad velocity");
        check(RainEffects.glass(0,1,true)==0 && RainEffects.glass(1,19,true)==0,"dry or far");
        check(RainEffects.glass(1,1,true)>RainEffects.glass(1,1,false),"film strength");
        check(RainEffects.seconds(3.25)==RainEffects.seconds(24000003.25),"long clip clock");
        float last=0;
        for(int i=0;i<=120;i++) {
            var m=new RainEffects.Motion(i*.01f,true);
            float intensity=RainEffects.spray(m,1,1,6);
            check(intensity>=last && intensity<=1,"speed ramp");
            last=intensity;
        }
        var b=new RecordedVisualTrack.Builder();
        for (int i=0;i<=45;i++) {
            b.sample(POSITION,i,0,0,i+(i>=35?100:0));
            b.sample(ATTITUDE,i,0,0,0,1);
            b.sample(EFFECT_CONTROL,i,38,0,i>=40?1:0);
            b.sample(GROUND,i,i>=12?1:0);
        }
        var track=new RecordedFlightEffectTrack(b.build(),45);
        for(int i=45*3;i>=0;i--) {
            double t=i/3.;
            var s=track.rainAt(t);
            track.rainAt(14);
            check(s.equals(track.rainAt(t)),"seek");
            check(s.rolling()==(t>=12 && t<40 && (t<35 || t>=36)),"contact / cut / parked");
        }
        check(track.rainAt(Double.NaN)==RainEffects.STILL && track.rainAt(-1)==RainEffects.STILL,"bad ticks");
        for(int side=-1;side<=1;side++)for(int i=0;i<90;i++) {
            double a=(i+180)*2./3., btime=120+i*2./3.;
            for(int j=0;j<RainEffects.WISPS;j++) {
                var w=RainEffects.wisp(a,87,side,j,1,1,true,80);
                var other=RainEffects.wisp(btime,87,side,j,1,1,true,80);
                check(java.util.Objects.equals(w,other),"same mist across exports");
                if(w==null)continue;
                check(w.rise()>0 && w.behind()>0 && w.height()>0 && w.width()>0 && w.alpha()>0 && w.alpha()<1,"mist bounds");
                var natural=RainEffects.wisp(a,87,side,j,1,1,false,80);
                check(natural==null || natural.behind()==w.behind() && natural.alpha()<w.alpha(),"natural strength");
            }
            for(int j=0;j<RainEffects.DROPS;j++) {
                var d=RainEffects.drop(a,87,side,j,1,1,true,80);
                check(java.util.Objects.equals(d,RainEffects.drop(btime,87,side,j,1,1,true,80)),"same spray across exports");
                check(d==null || d.height()>0 && d.behind()>0 && d.width()>0 && d.alpha()>0 && d.alpha()<1,"drop bounds");
            }
        }
        System.out.println("PASS: "+count+" rain checks");
    }
}
