import com.example.j35a.visual.AirframeCamera;
import com.example.j35a.visual.CameraMove;
import com.example.j35a.visual.LandingGearPose;
import com.example.j35a.visual.RecordedVisualTrack;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import java.util.Random;

public final class AirframeCameraChecks {
    private static int checks;
    public static void main(String[] args) {
        Random random = new Random(35047);
        Vector3d mount = new Vector3d(6.4,.65,-3.5), offset = new Vector3d(.2,.3,-.7);
        Vector3d landmark = new Vector3d(0,1,4);
        var reference = AirframeCamera.resolve(new Vector3d(),new Quaternionf(),mount,offset,55,-7,13);
        Vector3d referencePoint = new Quaterniond(reference.rotation()).conjugate()
                .transform(new Vector3d(landmark).sub(reference.position()));
        for (int i=0;i<6000;i++) {
            // Include exact vertical/overhead attitudes as well as arbitrary compound rotations.
            Quaternionf q = i<1440 ? new Quaternionf().rotationX((float)Math.toRadians(i*.5))
                    .rotateZ((float)Math.toRadians(i*.5)) : new Quaternionf().rotationYXZ(
                    random.nextFloat()*6.28f,random.nextFloat()*6.28f,random.nextFloat()*6.28f);
            q.normalize();
            Vector3d origin = new Vector3d(random.nextDouble()*2000,random.nextDouble()*400,random.nextDouble()*2000);
            var pose=AirframeCamera.resolve(origin,q,mount,offset,55,-7,13);
            Quaterniond nativeRotation = new Quaterniond().rotationY(Math.toRadians(180-pose.yaw()))
                    .rotateX(Math.toRadians(-pose.pitch())).rotateZ(Math.toRadians(pose.roll()));
            check(1-Math.abs(nativeRotation.dot(pose.rotation()))<1e-10,"native yaw/pitch/roll reconstruction");
            Vector3d worldPoint=new Quaterniond(q).normalize().transform(new Vector3d(landmark)).add(origin);
            Vector3d cameraPoint=new Quaterniond(nativeRotation).conjugate().transform(worldPoint.sub(pose.position()));
            check(cameraPoint.distance(referencePoint)<1e-8,"airframe landmark stays fixed in camera");
            var repeated=AirframeCamera.resolve(origin,q,mount,offset,55,-7,13);
            check(repeated.position().equals(pose.position()) && repeated.rotation().equals(pose.rotation()),"stateless reverse seeking");
        }
        for(double angle:new double[]{-270,-90,90,270}) {
            var pose=AirframeCamera.resolve(new Vector3d(),new Quaternionf().rotationX((float)Math.toRadians(angle)),
                    mount,new Vector3d(),0,0,0);
            check(Double.isFinite(pose.yaw())&&Double.isFinite(pose.roll()),"vertical attitude finite");
        }
        checkMoves();
        checkTail();
        checkWheelMove();
        checkLandingMove();
        ReplayCameraEventChecks.run();
        MulticamChecks.run();
        GuideLayoutChecks.run();
        System.out.println("Airframe camera: "+checks+" checks passed");
    }
    private static void checkMoves() {
        for(int s=1;s<=20;s++) for(boolean mirror:new boolean[]{false,true}) for(boolean reverse:new boolean[]{false,true}) {
            var options=new CameraMove.Options(s,mirror,reverse);
            int end=17+20*s;
            check(options.fits(17,end,end+1) && !options.fits(17,end,end) && !options.fits(17,end-1,null),"room");
            for(var move:CameraMove.values()) for(int i=0;i<=20;i++) {
                var p=options.key(move,i);
                var q=move.sample((reverse?20-i:i)*4);
                check(p.x()==(mirror?-q.x():q.x()) && p.y()==q.y() && p.z()==q.z()
                        && p.yaw()==(mirror?-q.yaw():q.yaw()) && p.pitch()==q.pitch()
                        && p.pullback()==q.pullback(),"mirror/reverse");
                if(i>0)check(Math.abs(p.yaw()-options.key(move,i-1).yaw())<20,"unwrapped yaw");
            }
        }
        check(CameraMove.DURATION == 80 && CameraMove.DURATION % CameraMove.SPACING == 0,"complete four-second move");
        check(CameraMove.fits(20,100,null) && CameraMove.fits(20,110,101),"exact room");
        check(!CameraMove.fits(21,100,null) && !CameraMove.fits(-1,100,null),"outside replay");
        for (int t=21;t<=100;t++) check(!CameraMove.fits(20,120,t),"protect later key");
        for (CameraMove move : CameraMove.values()) {
            CameraMove.Sample prev = move.sample(0);
            for (int i=1;i<=CameraMove.DURATION;i++) {
                var p=move.sample(i);
                check(p.yaw()>=prev.yaw() && p.yaw()-prev.yaw()<4,"no heading wrap");
                var mount = new Vector3d(p.x(),p.y(),p.z());
                var offset = new Vector3d(0,0,p.pullback());
                check(AirframeCamera.isTailOrbit(mount,offset)==(move==CameraMove.TAIL),"tail orbit detection");
                check(AirframeCamera.isMainWheelOrbit(mount,offset)==(move==CameraMove.GEAR),"wheel orbit detection");
                check(AirframeCamera.isLandingOrbit(mount,offset)==(move==CameraMove.LANDING),"touchdown orbit detection");
                var pose = AirframeCamera.resolve(new Vector3d(),new Quaternionf(),mount,offset,p.yaw(),p.pitch(),0);
                var eye=pose.position();
                Vector3d subject = switch (move) {
                    case ORBIT -> new Vector3d(0,1.027,4.916);
                    case NOSE -> new Vector3d(0,.35,6.95);
                    case PUSH -> new Vector3d(0,.985,4.475);
                    case TAIL -> new Vector3d(0,-.06,-7.45);
                    case GEAR -> new Vector3d(LandingGearPose.wheelCenter(false,-1));
                    case LANDING -> new Vector3d(mount);
                };
                Vector3d aim = subject.sub(eye);
                check(aim.length()>=.84 && (move!=CameraMove.NOSE || p.z()>10),"camera clearance");
                Vector3d forward=pose.rotation().transform(new Vector3d(0,0,-1));
                if (move==CameraMove.NOSE) {
                    double centerX=eye.x+(3.45-eye.z)*forward.x/forward.z;
                    check(Math.abs(centerX)<1e-5 && Math.abs(aim.normalize().y-forward.y)<1e-6,"nose pan and tilt");
                    check((i!=40 || p.yaw()==180) && p.yaw()>146 && p.yaw()<214,"framing across center");
                } else {
                    check(forward.distance(aim.normalize())<1e-6,"subject stays centered");
                }
                check(move.sample(i-1).equals(prev),"repeat after backward seek");
                prev=p;
            }
        }
    }
    private static void checkTail() {
        var track=new RecordedVisualTrack.Builder();
        track.sample(RecordedVisualTrack.POSITION,1,0,-60,0);
        track.sample(RecordedVisualTrack.GROUND,1,1);
        track.sample(RecordedVisualTrack.POSITION,12,0,-59.9,1);
        track.sample(RecordedVisualTrack.GROUND,12,0);
        track.gap(60,true);
        track.sample(RecordedVisualTrack.POSITION,61,0,65,100);
        track.sample(RecordedVisualTrack.GROUND,61,1);
        var history=track.build();
        check(history.runwayY(26.5)==-60 && history.runwayY(11.7)==-60 && history.runwayY(62)==65,"last recorded contact");
        for (double t:new double[]{0,55,60,Double.NaN}) check(Double.isNaN(history.runwayY(t)),"no runway across gaps");
        var origin=new Vector3d(130,-57.87,-15);
        for(boolean mirror:new boolean[]{false,true}) for (boolean reverse:new boolean[]{false,true}) {
            var keys=new CameraMove.Options(4,mirror,reverse);
            for (int i=0;i<=20;i++) {
                var sample=keys.key(CameraMove.TAIL,i);
                var pivot=new Vector3d(sample.x(),sample.y(),sample.z());
                var offset=new Vector3d(0,0,sample.pullback());
                check(!AirframeCamera.isTailOrbit(pivot,new Vector3d()) &&
                        !AirframeCamera.isTailOrbit(pivot,new Vector3d(.2,0,sample.pullback())),"manual offsets unchanged");
                int step=reverse?20-i:i;
                if (step==0) check(Math.abs(sample.yaw())==62 && sample.pullback()>7,"start on rear quarter");
                if (step==20) check(sample.yaw()==0 && sample.pullback()<6,"end behind tail");
                var home=AirframeCamera.resolve(new Vector3d(),new Quaternionf(),pivot,offset,sample.yaw(),sample.pitch(),0);
                for(int side:new int[]{-1,1}) {
                    var tip=new Vector3d(side*3.04,2.657,-6.66).sub(home.position());
                    new Quaterniond(home.rotation()).conjugate().transform(tip);
                    check(-tip.z>0 && tip.y < -tip.z*Math.tan(Math.toRadians(28))*.90,"fin headroom at 56 degrees");
                }
                for(int tilt=0;tilt<=26;tilt++) {
                    var q=new Quaternionf().rotationYXZ(1.15f,(float)Math.toRadians(-tilt),0);
                    var pitch=AirframeCamera.tailPitch(origin,q,pivot,offset.z,sample.yaw(),sample.pitch(),-60);
                    var pose=AirframeCamera.resolve(origin,q,pivot,offset,sample.yaw(),pitch,0);
                    var aim=new Quaterniond(q).normalize().transform(new Vector3d(pivot)).add(origin);
                    check(pose.position().y>=-59.550001,"clear the runway");
                    check(Math.abs(aim.distance(pose.position())-offset.z)<1e-8,"fixed focus distance");
                    check(aim.sub(pose.position()).normalize().distance(pose.rotation().transform(new Vector3d(0,0,-1)))<1e-8,"corrected aim");
                    check(AirframeCamera.tailPitch(origin,q,pivot,offset.z,sample.yaw(),sample.pitch(),Double.NaN)==sample.pitch(),"airborne fallback");
                }
            }
        }
    }
    private static void checkWheelMove() {
        Vector3d closed=AirframeCamera.mainWheelFocus(1,0,0), last=closed;
        for (int n=0;n<=1000;n++) {
            float down=n/1000f;
            Vector3d current=AirframeCamera.mainWheelFocus(1,down,0);
            Vector3d mirrored=AirframeCamera.mainWheelFocus(-1,down,0);
            check(current.distance(-mirrored.x,mirrored.y,mirrored.z)<1e-6,"symmetric focus");
            check(current.distance(last)<.01,"continuous focus through retraction");
            if (LandingGearPose.doorOpen(down)<1) check(current.distance(closed)<1e-6,"stable framing when doors close");
            check(current.equals(AirframeCamera.mainWheelFocus(1,down,0)),"same focus after seek");
            last=current;
        }
        for(boolean mirror:new boolean[]{false,true}) for(boolean reverse:new boolean[]{false,true}) {
            int side=mirror?1:-1;
            var options=new CameraMove.Options(4,mirror,reverse);
            for (int i=0;i<=CameraMove.INTERVALS;i++) {
                var sample=options.key(CameraMove.GEAR,i);
                var pivot=new Vector3d(sample.x(),sample.y(),sample.z());
                var offset=new Vector3d(0,0,sample.pullback());
                check(AirframeCamera.isMainWheelOrbit(pivot,offset)&&Math.signum(pivot.x)==side,"select requested hub");
                check(!AirframeCamera.isMainWheelOrbit(pivot,new Vector3d(.1,0,offset.z))
                        && !AirframeCamera.isMainWheelOrbit(pivot,new Vector3d()),"manual override");
                for (int incline=0;incline<=12;incline++) {
                    var origin=new Vector3d(13,-57.865,25);
                    var q=new Quaternionf().rotationYXZ(2.83f,(float)Math.toRadians(-incline),0);
                    var focus=AirframeCamera.mainWheelFocus(side,1,.055f);
                    var pitch=AirframeCamera.wheelPitch(origin,q,focus,offset.z,sample.yaw(),sample.pitch(),-60);
                    var pose=AirframeCamera.resolve(origin,q,focus,offset,sample.yaw(),pitch,0);
                    var aim=new Quaterniond(q).normalize().transform(new Vector3d(focus)).add(origin);
                    check(pose.position().y>=-59.700001,"low camera stays above ground");
                    check(aim.sub(pose.position()).normalize().distance(pose.rotation().transform(new Vector3d(0,0,-1)))<1e-8,"wheel stays in frame");
                }
            }
        }
    }
    private static void checkLandingMove() {
        for (boolean mirror:new boolean[]{false,true}) for (boolean reverse:new boolean[]{false,true}) {
            int side=mirror?1:-1;
            var options=new CameraMove.Options(4,mirror,reverse);
            for (int i=0;i<=CameraMove.INTERVALS;i++) {
                var key=options.key(CameraMove.LANDING,i);
                int step=reverse?CameraMove.INTERVALS-i:i;
                var pivot=new Vector3d(key.x(),key.y(),key.z());
                var offset=new Vector3d(0,0,key.pullback());
                check(AirframeCamera.isLandingOrbit(pivot,offset) && Math.signum(pivot.x)==side,"touchdown on chosen side");
                check(!AirframeCamera.isLandingOrbit(new Vector3d(pivot).add(.05,0,0),offset)
                        && !AirframeCamera.isLandingOrbit(pivot,new Vector3d(0,.03,2))
                        && !AirframeCamera.isLandingOrbit(pivot,new Vector3d(0,0,-1)),"manual framing opt-out");
                if (step==10 || step==11) check(key.pullback()<2.5,"hold close through compression");
                if (step==20) check(key.pullback()>10 && Math.abs(key.yaw())<30,"rollout rear wide");
                if (i>0) {
                    var prev=options.key(CameraMove.LANDING,i-1);
                    for (int f=1;f<10;f++) {
                        var between=new Vector3d(prev.x(),prev.y(),prev.z()).lerp(pivot,f*.1);
                        check(AirframeCamera.isLandingOrbit(between,offset),"continuous pivot on a fractional tick");
                    }
                }
                for (int n=-12;n<=12;n++) {
                    var origin=new Vector3d(87,-60+2.19,-24);
                    var q=new Quaternionf().rotationYXZ(2.12f,(float)Math.toRadians(n),(float)Math.toRadians(7-n));
                    var heading=AirframeCamera.landingHeading(q);
                    var pitch=AirframeCamera.landingPitch(origin,heading,pivot,offset.z,key.yaw(),key.pitch(),-60);
                    var shot=AirframeCamera.resolve(origin,heading,pivot,offset,key.yaw(),pitch,0);
                    check(shot.position().y>=-59.700001,"touchdown above runway");
                    check(Math.abs(shot.roll())<1e-5,"level horizon");
                    var level=new Quaternionf().rotationY(2.12f);
                    var stable=AirframeCamera.resolve(origin,level,pivot,offset,key.yaw(),pitch,0);
                    check(shot.position().distance(stable.position())<1e-5,"independent of bank and nose settle");
                    var tyre=new Quaterniond(q).normalize().transform(new Vector3d(LandingGearPose.wheelCenter(false,side)))
                            .add(origin).sub(shot.position());
                    new Quaterniond(shot.rotation()).conjugate().transform(tyre);
                    double halfHeight=-tyre.z*Math.tan(Math.toRadians(28));
                    check(Math.abs(tyre.x)+.4<halfHeight*16/9,"tyre horizontal framing");
                    check(Math.abs(tyre.y)+.4<halfHeight,"tyre vertical framing");
                    if (n==0 && step==20) {
                        for (int sign:new int[]{-1,1}) for (var tip:new Vector3d[]{
                                new Vector3d(sign*6.3,0,-4), new Vector3d(sign*3.04,2.657,-6.66)}) {
                            new Quaterniond(level).transform(tip).add(origin).sub(shot.position());
                            new Quaterniond(shot.rotation()).conjugate().transform(tip);
                            double height=-tip.z*Math.tan(Math.toRadians(28));
                            check(Math.abs(tip.x)<height*16/9*.92 && Math.abs(tip.y)<height*.92,"wide shot headroom");
                        }
                    }
                    check(heading.equals(AirframeCamera.landingHeading(q)),"seek without previous frame");
                }
            }
        }
        var vertical=new Quaternionf().rotationX((float)(Math.PI/2));
        check(AirframeCamera.landingHeading(vertical).isFinite(),"near-vertical fallback");
    }
    private static void check(boolean condition,String description) {
        checks++;if(!condition)throw new AssertionError(description+" at check "+checks);
    }
}
