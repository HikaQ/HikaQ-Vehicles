import com.example.j35a.visual.RecordedFlightEffectTrack;
import com.example.j35a.visual.RecordedVisualTrack;
import com.example.j35a.visual.TouchdownSmoke;
import static com.example.j35a.visual.RecordedVisualTrack.*;

final class TouchdownSmokeChecks {
    private static int checks;
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static TouchdownSmoke.Burst approach(int ticks, double speed, double descent,
                                                 boolean parked, boolean gear, double jump) {
        var detector = new TouchdownSmoke.Detector();
        for (int i=0; i<ticks; i++) {
            check(detector.step(i, 0, 64 + (ticks-i)*descent, i*speed, 0, 1,
                    false, false, gear) == null, "no airborne smoke");
        }
        return detector.step(ticks, 0, 64, ticks*speed + jump, 0, 1, true, parked, gear);
    }

    private static RecordedFlightEffectTrack replay(int cut) {
        var b = new RecordedVisualTrack.Builder();
        for (int i=0; i<=120; i++) {
            if (i==cut) b.gap(i, true);
            int t = i % 60;
            b.sample(POSITION, i, 5, 72.5 + Math.max(0,20-t)*.08, i);
            b.sample(ATTITUDE, i, 0, 0, 0, 1);
            b.sample(EFFECT_CONTROL, i, 20, 0, 0);
            b.sample(GROUND, i, t>=20 ? 1 : 0);
        }
        return new RecordedFlightEffectTrack(b.build(), 120);
    }

    static void run() {
        var hit = approach(12, 1, .08, false, true, 0);
        check(hit != null && hit.tick()==12 && hit.y()==64, "runway reference");
        check(approach(2, 1, .08, false, true, 0)==null,"bounce");
        check(approach(12, 1, .08, true, true, 0)==null,"parked");
        check(approach(12, 1, .08, false, false, 0)==null,"gear up");
        check(approach(12, 1, .08, false, true, 6)==null,"teleport");
        check(approach(12, 1, 0, false, true, 0)==null,"taxi without descent");
        check(approach(12, .1, .1, false, true, 0)==null,"taxi speed");
        check(approach(12, -1, .1, false, true, 0)==null,"backwards");
        check(approach(12, .7, .02, false, true, 0).strength()<hit.strength(),"soft touch");
        var d = new TouchdownSmoke.Detector();
        for (int i=0; i<=20; i++) d.step(i,i,66-i*.1,0,1,0,false,false,true);
        check(d.step(22,22,64,0,1,0,true,false,true)==null,"missing sample");
        d.reset();
        for (int i=0; i<=20; i++) d.step(i,i,66-i*.1,0,1,0,false,false,true);
        var east = d.step(21,21,64,0,1,0,true,false,true);
        check(east != null, "east landing");
        for (int i=22; i<100; i++) {
            var active = d.step(i,i,64,0,1,0,i!=23,false,true);
            check(active == (east.active(i) ? east : null), "one event despite contact noise and rollout");
        }
        var left = TouchdownSmoke.puff(east,21.5,42,1,0,true);
        var right = TouchdownSmoke.puff(east,21.5,42,-1,0,true);
        check(left.z() < -1.1 && right.z() > 1.1 && Math.abs(right.x()-19.79)<.5, "both wheel origins rotate with heading");
        check(TouchdownSmoke.puff(hit,11.99,42,1,0,true)==null && TouchdownSmoke.puff(hit,40,42,1,0,true)==null,"bounded time");
        for (int side : new int[]{-1,1}) for (int i=0; i<TouchdownSmoke.PUFFS; i++) {
            for (double age=.25; age<28; age+=.25) {
                var a = TouchdownSmoke.puff(hit, hit.tick()+age, 99, side, i, true);
                var b = TouchdownSmoke.puff(hit, hit.tick()+age, 99, side, i, false);
                if (a==null) { check(b==null, "faint wisps culled"); continue; }
                check(a.alpha()>0 && a.alpha()<1 && a.width()>0 && a.height()>0, "bounded puff");
                check(Math.abs(a.z()-hit.z())+a.width()+a.height() < 12 && a.y()>64 && a.y()<67, "fixed world region");
                if (b!=null) check(b.alpha()<a.alpha() && b.x()==a.x() && b.z()==a.z(), "strength only");
            }
        }
        var track = replay(-1);
        var first = track.touchdownAt(20);
        check(first!=null && first.y()==72.5 && first.z()==20, "first replay contact");
        check(track.touchdownAt(80).tick()==80 && track.touchdownAt(33.5)==first, "seek back after second landing");
        check(track.touchdownAt(19.999)==null && track.touchdownAt(48)==null, "no early or leftover wisps");
        check(track.touchdownAt(-1)==null && track.touchdownAt(Double.NaN)==null && track.touchdownAt(121)==null,"invalid seek");
        check(replay(20).touchdownAt(20)==null && replay(27).touchdownAt(27)==null,"no cross-cut smoke");
        for (int i=0; i<31; i++) {
            double full = (i+36)*2.0/3.0, excerpt = 24 + i*2.0/3.0;
            for (int j=0; j<TouchdownSmoke.PUFFS; j++) {
                var a=TouchdownSmoke.puff(first,full,29,-1,j,true);
                var b=TouchdownSmoke.puff(first,excerpt,29,-1,j,true);
                check(java.util.Objects.equals(a,b),"same fractional frame from different export starts");
            }
        }
        for (int i=3*120; i>=0; i--) {
            double t=i/3.0;
            var e=track.touchdownAt(t);
            check((e!=null)==(t>=20 && t<48 || t>=80 && t<108), "direct fractional seek");
            if (e!=null) {
                var p=TouchdownSmoke.puff(e,t,29,1,3,true);
                track.touchdownAt(90);
                check(java.util.Objects.equals(p,TouchdownSmoke.puff(track.touchdownAt(t),t,29,1,3,true)),"seek-stable visual");
            }
        }
        System.out.println("PASS: "+checks+" touchdown checks");
    }
}
