import com.example.j35a.visual.CameraMove;
import com.example.j35a.visual.RecordedGearTrack;
import com.example.j35a.visual.RecordedVisualTrack;
import com.example.j35a.visual.ReplayCameraEvents;
import com.example.j35a.visual.ReplayGearAnimation;

import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import static com.example.j35a.visual.ReplayCameraEvents.Kind.*;
import static com.example.j35a.visual.RecordedVisualTrack.*;

final class ReplayCameraEventChecks {
    private static final UUID REPLAY=new UUID(1,1), PLANE=new UUID(2,2);
    private static int count;
    private static void check(boolean b,String message) {
        if(!b)throw new AssertionError(message);
        count++;
    }
    static void run() {
        var samples=new RecordedVisualTrack.Builder();
        var gear=new TreeMap<Integer,Float>();
        for(int tick=0;tick<=480;tick++) {
            int t=tick%240;
            double y=t<60||t>=164 ? 0 : .07*Math.min(t-59,164-t);
            samples.sample(POSITION,tick,0,y,tick);
            samples.sample(GROUND,tick,y==0?1:0);
            if(t==0) gear.put(tick,1f);
            if(t>=80 && t<=110)gear.put(tick,(110-t)/30f);
            if(t>=121 && t<=151)gear.put(tick,(t-121)/30f);
        }
        var track=samples.build();
        var recorded=new RecordedGearTrack(gear);
        var events=new ReplayCameraEvents(track,recorded,480,REPLAY,PLANE,List.of());
        for(var k:ReplayCameraEvents.Kind.values()) {
            int expected=switch(k){case LIFTOFF->60;case RETRACT->80;case TOUCHDOWN->164;};
            var list=events.of(k);
            check(list.size()==2 && list.getFirst().tick()==expected && list.getLast().tick()==expected+240,"two circuits");
            var aligned=list.getFirst().shot(CameraMove.DEFAULT);
            check(aligned.start()==switch(k){case LIFTOFF->40;case RETRACT->44;case TOUCHDOWN->124;},"camera lead time");
            check(events.nearest(k,expected+120)==0 && events.nearest(k,expected+121)==1,"nearest and tie");
            for(int seconds=1;seconds<=20;seconds++) {
                var options=new CameraMove.Options(seconds,true,true);
                var shot=list.getFirst().shot(options);
                check(shot.start()>=0 && shot.end()<=480 && shot.includes(expected),"clipped bounds");
                check(shot.end()-shot.start()==seconds*20,"duration");
                var path=new TreeMap<Integer,Boolean>();
                int selected=shot.start()+3;
                path.put(selected,true);path.put(shot.start()-1,true);path.put(shot.end()+1,true);
                check(shot.conflict(path,selected)==null,"ignore keys outside");
                for(int i:new int[]{shot.start(),shot.start()+1,shot.end()-1,shot.end()}) {
                    path.put(i,true);
                    check(shot.conflict(path,selected)==i,"protect occupied interval");
                    path.remove(i);
                }
                for(int t=0;t<=options.ticks();t++) {
                    var sample=options.at(k.move,t);
                    int n=t/seconds;
                    var a=options.key(k.move,n);
                    if(t%seconds==0) check(a.equals(sample),"grid unchanged");
                    else {
                        var b=options.key(k.move,n+1);
                        double f=(double)(t%seconds)/seconds;
                        check(Math.abs(sample.yaw()-(a.yaw()*(1-f)+b.yaw()*f))<.00002 &&
                                Math.abs(sample.pullback()-(a.pullback()*(1-f)+b.pullback()*f))<1e-8,"subdivision");
                    }
                }
            }
        }
        var edit=new ReplayGearAnimation(REPLAY,PLANE,73,38,120);
        check(LIFTOFF.move==CameraMove.TAIL && RETRACT.move==CameraMove.GEAR && TOUCHDOWN.move==CameraMove.LANDING,"distinct shots");
        var edited=new ReplayCameraEvents(track,recorded,480,REPLAY,PLANE,List.of(edit));
        check(edited.of(RETRACT).size()==2 && edited.of(RETRACT).getFirst().tick()==73,"override instead of stale gear");
        check(new ReplayCameraEvents(track,recorded,480,PLANE,PLANE,List.of(edit)).of(RETRACT).equals(events.of(RETRACT)),"other replay");
        check(new ReplayCameraEvents(track,recorded,480,REPLAY,REPLAY,List.of(edit)).of(RETRACT).equals(events.of(RETRACT)),"other actor");
        check(new ReplayCameraEvents(track,null,480,REPLAY,PLANE,List.of(edit)).of(RETRACT).size()==1,"edit only");
        var gaps=new RecordedVisualTrack.Builder();
        for(int t=0;t<150;t++) {
            if(t==32 || t==94) gaps.gap(t,true);
            int ground=(t>=10 && t<=12 || t>=32 && t<60 || t>=72 && t<94)?0:1;
            gaps.sample(POSITION,t,0,t<94?0:12,t);
            gaps.sample(GROUND,t,ground);
        }
        var fake=new TreeMap<Integer,Float>();
        fake.put(0,1f);fake.put(48,0f);fake.put(65,1f);fake.put(77,.98f);fake.put(78,1f);
        var bad=new ReplayCameraEvents(gaps.build(),new RecordedGearTrack(fake),150,REPLAY,PLANE,List.of());
        for(var k:ReplayCameraEvents.Kind.values())check(bad.nearest(k,44)==-1,"no phantom events");
        check(new ReplayCameraEvents.Event(TOUCHDOWN,56,0,78).shot(CameraMove.DEFAULT)==null,"short segment");
        System.out.println("Replay camera events: "+count+" checks passed");
    }
}
