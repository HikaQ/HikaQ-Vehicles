import com.example.j35a.entity.FlightPositionInterpolator;
import net.minecraft.world.phys.Vec3;

/** Regressions for steady high-speed flight, delayed packets, stops and replay seeks. */
public final class FlightPositionChecks {
    private static int assertions;
    public static void main(String[] args) {
        for (double speed : new double[]{.2,2.16,3.0,3.8}) {
            for (int interval : new int[]{1,2,3,5}) steady(speed,interval);
        }
        delayedBatch(); stop(); teleports();
        for (double speed : new double[]{1.5,2.9153,3.8}) {
            cruise(speed, new int[]{2,0,1,0,2,1,3,0,0,1});
            cruise(speed, new int[]{0,0,3,1,2,1,0,1});
        }
        leaveCruise();
        System.out.println("PASS: " + assertions + " flight position assertions");
    }
    private static void steady(double speed,int interval) {
        var smoother=new FlightPositionInterpolator(); Vec3 rendered=Vec3.ZERO;
        for(int tick=1;tick<=500;tick++) {
            if(tick%interval==0) check(!smoother.accept(rendered,new Vec3(0,0,tick*speed),3),"ordinary flight never snaps");
            Vec3 next=smoother.tick(rendered);
            check(next.z>=rendered.z,"forward flight never reverses");
            check(next.z<=tick*speed+1e-8,"no speculative overshoot");
            double step=next.z-rendered.z;
            if(interval==1 && tick>100) check(Math.abs(step-speed)<1e-8,"steady speed remains steady above 8-block render lag");
            rendered=next;
        }
    }
    private static void cruise(double speed,int[] repeat) {
        var s=new FlightPositionInterpolator();
        Vec3 p=Vec3.ZERO, target=p;
        Vec3 step=new Vec3(.36,.48,.8).scale(speed);
        for(int tick=0;tick<600;tick++) {
            int count=tick<120?1:repeat[(tick-120)%repeat.length];
            for(int j=0;j<count;j++) {
                target=target.add(step);
                check(!s.accept(p,target,3,true),"ordinary burst");
            }
            var next=s.tick(p);
            if(tick>=120)check(next.subtract(p).distanceTo(step)<1e-7,"constant stride across uneven delivery");
            check(target.subtract(next).dot(step)>-1e-7,"no movement beyond target");
            p=next;
        }
        for(int i=0;i<5;i++)p=s.tick(p);
        check(p.distanceTo(target)<1e-7,"empty stream comes to rest");
    }
    private static void leaveCruise() {
        for (boolean local : new boolean[]{true,false}) {
            var s=new FlightPositionInterpolator();
            Vec3 p=Vec3.ZERO;
            for(int i=1;i<=80;i++) {
                s.accept(p,new Vec3(0,0,3*i),3,local);p=s.tick(p);
            }
            s.accept(p,new Vec3(0,0,243),3,local);
            s.accept(p,new Vec3(0,0,246),3,local);
            check(Math.abs(s.tick(p).z-p.z-(local?3:4))<1e-7,"only local flight absorbs jitter");
            Vec3 stop=new Vec3(0,0,246.1);
            s.accept(p,stop,3,true);
            for(int i=0;i<3;i++)p=s.tick(p);
            check(p.equals(stop),"slow movement returns to three ticks");
            for(int i=1;i<=25;i++)s.accept(p,stop.add(0,0,3*i),3,local);
            for(int i=0;i<5;i++)p=s.tick(p);
            check(p.equals(stop.add(0,0,75)),"bounded after long stall");
            check(s.accept(p,p.add(80,0,0),3,true),"teleport while cruising");
            check(s.accept(p,p,0,true) && s.tick(p).equals(p),"frozen seek");
        }
    }
    private static void delayedBatch() {
        var s=new FlightPositionInterpolator();Vec3 p=Vec3.ZERO;
        for(int tick=1;tick<=160;tick++) {
            // Several packets may be drained together after a slow render frame.
            if(tick%4==0) for(int n=tick-3;n<=tick;n++)
                check(!s.accept(p,new Vec3(0,0,n*3.8),3),"batched normal updates stay smooth");
            Vec3 next=s.tick(p);check(next.z>=p.z,"packet batch does not rewind");p=next;
        }
    }
    private static void stop() {
        var s=new FlightPositionInterpolator();Vec3 p=Vec3.ZERO;
        s.accept(p,new Vec3(0,0,9),3);
        for(int i=0;i<20;i++)p=s.tick(p);
        check(p.equals(new Vec3(0,0,9)),"stops at last authoritative position without drifting");
    }
    private static void teleports() {
        var s=new FlightPositionInterpolator();Vec3 p=Vec3.ZERO;
        check(s.accept(p,new Vec3(500,200,800),3),"distant teleport resets immediately");
        p=new Vec3(500,200,800);
        check(s.tick(p).equals(p),"no old target survives teleport");
        check(!s.accept(p,p.add(0,0,3.8),3),"normal flight resumes after teleport");
        check(s.accept(p,p.add(1,0,1),0),"short frozen replay seek is immediate");
        check(s.tick(p.add(1,0,1)).equals(p.add(1,0,1)),"seek cancels pending interpolation");
    }
    private static void check(boolean value,String message) {
        assertions++;if(!value)throw new AssertionError(message);
    }
}
