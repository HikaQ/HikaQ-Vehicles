import com.example.j35a.visual.CameraMove;
import com.example.j35a.visual.MulticamView;
import com.example.j35a.visual.ReplayCameraEvents.Event;
import com.example.j35a.visual.ReplayCameraEvents.Kind;
import java.util.List;
import java.util.HashSet;

public final class MulticamChecks {
    private static int checks;
    static void run() {
        check(MulticamView.leadIn(0)==0);
        check(MulticamView.leadIn(39)==0);
        check(MulticamView.leadIn(40)==0);
        check(MulticamView.leadIn(89)==49);
        check(MulticamView.nextPrefix(List.of("Scene 1")).equals("J35-01"));
        check(MulticamView.nextPrefix(List.of("J35-01 · Tail","J35-03 · Left")).equals("J35-02"));
        check(MulticamView.nextPrefix(List.of("J35-01","J35-02 · Cockpit","J35-030")).equals("J35-03"));
        for(int seconds=1;seconds<=20;seconds++) for(int bits=0;bits<4;bits++) for(Kind kind:Kind.values()) {
            var options=new CameraMove.Options(seconds,(bits&1)!=0,(bits&2)!=0);
            var shot=new Event(kind,614,20,1300).shot(options);
            var group=MulticamView.group(options.mirror(),kind==Kind.TOUCHDOWN);
            check(group.size()==4 && new HashSet<>(group).size()==4);
            check(group.get(0).move==CameraMove.TAIL);
            check(group.get(1)==(options.mirror()?MulticamView.RIGHT:MulticamView.LEFT));
            check(group.get(2)==MulticamView.COCKPIT);
            check(group.get(3).move==(kind==Kind.TOUCHDOWN?CameraMove.LANDING:CameraMove.GEAR));
            for(var view:group) {
                int spacing=view.spacing(options);
                check(spacing>0 && (shot.end()-shot.start())%spacing==0);
                if(view.move==null) {
                    check(spacing==shot.end()-shot.start() && view.fov==70);
                } else {
                    check(spacing*CameraMove.INTERVALS==shot.end()-shot.start() && view.fov==56);
                    check((614-shot.start())%spacing==0);
                    check(options.at(view.move,shot.end()-shot.start()).equals(options.key(view.move,CameraMove.INTERVALS)));
                }
            }
        }
        System.out.println("Multicam: "+checks+" checks passed");
    }
    private static void check(boolean ok) {
        if(!ok) throw new AssertionError("Multicam check "+checks);
        checks++;
    }
}
