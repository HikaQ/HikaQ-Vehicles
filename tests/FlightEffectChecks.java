import com.example.j35a.visual.FlightEffectEnvelope;

public class FlightEffectChecks {
    private static int checks;
    private static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    private static FlightEffectEnvelope.Targets fx(double speed, double aoa, double turn, boolean ground, boolean parked, int throttle, boolean ab, boolean film) {
        return FlightEffectEnvelope.targets(speed, aoa, turn, ground, parked, throttle, ab, film, true);
    }
    public static void main(String[] args) {
        TouchdownSmokeChecks.run();
        RainChecks.run();
        HeatHazeChecks.run();
        var clear=com.example.j35a.visual.EffectWeather.of(0,0,0);
        var rain=com.example.j35a.visual.EffectWeather.of(1,1,0);
        var dark=com.example.j35a.visual.EffectWeather.of(1,1,1);
        check(clear.fire()==1 && clear.glow()==1 && rain.fire()>dark.fire() && dark.fire()>0,"weather fade");
        check(rain.vapour()>clear.vapour() && rain.trail()>clear.trail(),"wet air");
        var level = fx(2.5,0,0,false,false,90,false,false);
        check(level.trail()==0 && level.cloud()==0,"Straight flight must not always condense");
        check(fx(2,0,0,false,false,100,false,false).burner()==0,"Normal flight, including full dry throttle, has no flame");
        var ground = fx(2,.6,.1,true,false,100,true,true);
        check(ground.trail()==0 && ground.cloud()==0 && ground.burner()>0,"Ground AB, without wing vapor");
        check(fx(2,.6,.1,false,true,100,true,true).burner()==0,"Parked aircraft must stop effects");
        check(fx(.1,.6,.1,false,false,100,false,true).trail()==0,"No condensation while stalled nearly motionless");
        check(fx(2,.6,.1,false,false,79,true,true).burner()==0,"Respect existing burner throttle gate");
        check(fx(0,0,0,true,false,100,true,false).burner()==1,"Aircraft speed is not a Mach-diamond gate");
        var pull = fx(2.3,.25,.02,false,false,90,false,false);
        check(pull.trail()>.9 && pull.cloud()>0,"Positive pull produces trail and thin cloud");
        check(fx(2.3,-.4,-.05,false,false,90,false,false).cloud()==0,"Negative load must not produce the upper-wing patch");
        check(fx(2,.12,0,false,false,90,false,true).trail()>fx(2,.12,0,false,false,90,false,false).trail(),"Filming preset remains stronger");
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            var bad=fx(invalid,.2,.02,false,false,100,true,true);
            check(bad.burner()==0 && bad.trail()==0 && bad.cloud()==0,"Finite input guard");
        }
        var off=FlightEffectEnvelope.targets(3,.6,.1,false,false,100,true,true,false);
        check(off.burner()==0 && off.trail()==0 && off.cloud()==0,"Disabled mode");
        for (int i=0;i<1000;i++) {
            double angle=i*.001;
            var a=fx(2,angle,0,false,false,100,true,false);
            check(a.trail()>=0 && a.trail()<=1 && a.cloud()>=0 && a.cloud()<=1,"Bounded strength");
        }
        float alpha=0;
        for (int i=0;i<60;i++) { float next=FlightEffectEnvelope.approach(alpha,1,.18f,.25f); check(next>=alpha && next<=1,"Smooth rise"); alpha=next; }
        for (int i=0;i<40;i++) { float next=FlightEffectEnvelope.approach(alpha,0,.18f,.25f); check(next<=alpha && next>=0,"Smooth release"); alpha=next; }
        check(alpha<.001,"No stuck glow after release");
        recordedEffects();
        wingtipVortices();
        wingRootCondensation();
        System.out.println("Flight effects: "+checks+" checks passed");
    }
    private static void wingRootCondensation() {
        var random=new java.util.Random(76);
        for(int i=0;i<700;i++) {
            double u=random.nextDouble(),v=random.nextDouble(),time=random.nextDouble()*10000;
            long identity=random.nextLong();
            for(int layer=0;layer<2;layer++) {
                var p=com.example.j35a.visual.WingCondensation.sheet(u,v,layer,1,time,identity);
                check(p.y()>com.example.j35a.visual.WingCondensation.height(u,v)+.07,"Veil stays above the authored upper skin");
                check(p.x()>=1.8&&p.x()<=4.5&&p.z()>=-3.96&&p.z()<=.36&&p.alpha()>=0&&p.alpha()<=.20,"Veil has a bounded inner-wing footprint and transparency");
                check(p.equals(com.example.j35a.visual.WingCondensation.sheet(u,v,layer,1,time,identity)),"Wing sheet has no history-dependent random numbers");
                var next=com.example.j35a.visual.WingCondensation.sheet(u,v,layer,1,time+.001,identity);
                check(Math.abs(p.y()-next.y())<.001&&Math.abs(p.alpha()-next.alpha())<.001,"Veil moves continuously at fractional replay time");
                for(double edge:new double[]{0,1}) {
                    check(com.example.j35a.visual.WingCondensation.sheet(edge,v,layer,1,time,identity).alpha()<1e-12,"No hard spanwise sheet edge");
                    check(com.example.j35a.visual.WingCondensation.sheet(u,edge,layer,1,time,identity).alpha()<1e-12,"No hard leading/trailing sheet edge");
                }
                var root=com.example.j35a.visual.WingCondensation.root(v,layer,1,time,identity);
                check(root.x()>1.55&&root.x()<2.5&&root.z()>-3.81&&root.z()<3.83,"Strake wisp runs from the inlet shoulder through the inner wing");
                check(root.y()>=.34&&root.y()<.57,"Visible streamline stays below the dorsal fuselage, without a floating plume above it");
                check(root.alpha()>=0&&root.alpha()<=.64&&root.width()>0&&root.width()<.48,"Short vortex width and opacity remain bounded");
                com.example.j35a.visual.WingCondensation.root(v,layer,1,time+200,identity);
                check(root.equals(com.example.j35a.visual.WingCondensation.root(v,layer,1,time,identity)),"Backward seeks recreate the identical root wisp");
                check(com.example.j35a.visual.WingCondensation.root(0,layer,1,time,identity).alpha()==0&&com.example.j35a.visual.WingCondensation.root(1,layer,1,time,identity).alpha()==0,"Both ends dissolve without abrupt caps");
                var start=com.example.j35a.visual.WingCondensation.root(0,layer,1,time,identity);
                double distance=Math.sqrt(Math.pow(start.x()-1.616928,2)+Math.pow(start.y()-.29965,2)+Math.pow(start.z()-3.859448,2));
                check(distance<.08&&start.width()<.04,"The attachment remains within eight centimetres of the model's outer upper inlet corner");
                var nearby=com.example.j35a.visual.WingCondensation.root(v,layer,1,time+.001,identity);
                check(Math.abs(root.x()-nearby.x())+Math.abs(root.y()-nearby.y())<.001&&Math.abs(root.alpha()-nearby.alpha())<.001,"Strake wisps remain continuous at fractional replay times");
            }
        }
        for(double strength:new double[]{0,-1,Double.NaN,Double.POSITIVE_INFINITY}) {
            check(com.example.j35a.visual.WingCondensation.sheet(.5,.5,0,strength,100,76).alpha()==0,"Off/invalid envelope cannot leave fog");
            check(com.example.j35a.visual.WingCondensation.root(.5,0,strength,100,76).alpha()==0,"Off/invalid envelope cannot leave root wisps");
        }
        check(com.example.j35a.visual.WingCondensation.detail(0)==1&&com.example.j35a.visual.WingCondensation.detail(180)==0,"Far cameras omit fine sheet geometry");
    }
    private static void wingtipVortices() {
        var random=new java.util.Random(75);
        for(int i=0;i<500;i++) {
            var rotation=new org.joml.Quaterniond().rotationXYZ(random.nextDouble()*6,random.nextDouble()*6,random.nextDouble()*6);
            var span=rotation.transform(new org.joml.Vector3d(1,0,0));
            var forward=rotation.transform(new org.joml.Vector3d(0,0,1));
            var up=rotation.transform(new org.joml.Vector3d(0,1,0));
            var f=com.example.j35a.visual.WingtipVortex.frame(span.x,span.y,span.z,forward.x,forward.y,forward.z);
            check(new org.joml.Vector3d(f.ux(),f.uy(),f.uz()).distance(up)<1e-10,"Historic emission frame follows roll/loop without a camera-dependent rotation");
            double age=random.nextDouble()*43,emitted=random.nextDouble()*10000;long id=random.nextLong();
            for(int strand=0;strand<3;strand++) {
                var a=com.example.j35a.visual.WingtipVortex.section(age,emitted,id,0,strand,1,true);
                var b=com.example.j35a.visual.WingtipVortex.section(age,emitted,id,1,strand,1,true);
                check(a.span()==-b.span()&&a.up()==b.up()&&a.alpha()==b.alpha()&&a.width()==b.width(),"Left/right filaments counter-rotate symmetrically");
                check(Math.hypot(a.span(),a.up())+a.width()<com.example.j35a.visual.WingtipVortex.BOUNDS_PADDING,
                        "Frustum padding must cover both edges of each wisp");
                check(Math.hypot(a.span(),a.up())<.9&&a.width()>=0&&a.width()<.3&&a.alpha()>=0&&a.alpha()<=.62,"Bounded wisps, without large spring geometry");
                var next=com.example.j35a.visual.WingtipVortex.section(age+.001,emitted,id,0,strand,1,true);
                check(Math.hypot(a.span()-next.span(),a.up()-next.up())<.001&&Math.abs(a.alpha()-next.alpha())<.001,"Fractional-frame vortex motion stays continuous");
                com.example.j35a.visual.WingtipVortex.section(40,emitted+100,id,0,strand,1,true);
                check(a.equals(com.example.j35a.visual.WingtipVortex.section(age,emitted,id,0,strand,1,true)),"Seeking and exporting require no warm-up history");
            }
        }
        for(int strand=0;strand<3;strand++) {
            var start=com.example.j35a.visual.WingtipVortex.section(0,100,75,0,strand,1,true);
            check(start.span()==0&&start.up()==0,"Every filament starts exactly on the wingtip");
            if(strand>0)check(start.alpha()==0,"Wisps gradually form behind the attachment, not as a floating ring");
            for(double age:new double[]{-1,44,100,Double.NaN,Double.POSITIVE_INFINITY})
                check(com.example.j35a.visual.WingtipVortex.section(age,100,75,0,strand,1,true).alpha()==0,"Future/expired/invalid samples are invisible");
            check(com.example.j35a.visual.WingtipVortex.section(12,100,75,0,strand,0,true).alpha()==0,"No condensation when the envelope is off");
            for(double distance:new double[]{0,72,100,140,180,240,384}) {
                double d=com.example.j35a.visual.WingtipVortex.detail(strand,distance);
                check(d>=0&&d<=1,"Distance detail is bounded");
                check(com.example.j35a.visual.WingtipVortex.detail(strand,distance+.001)<=d,"Distant detail fades progressively");
            }
        }
        for(double[] values:new double[][]{{0,0,0,0,0,0},{1,0,0,1,0,0},{Double.NaN,0,0,0,1,0},{1,0,0,Double.NaN,0,0}}) {
            var f=com.example.j35a.visual.WingtipVortex.frame(values[0],values[1],values[2],values[3],values[4],values[5]);
            check(Double.isFinite(f.sx()+f.sy()+f.sz()+f.ux()+f.uy()+f.uz()+f.tx()+f.ty()+f.tz()),"Degenerate sample does not poison rendering");
            check(Math.abs(f.sx()*f.ux()+f.sy()*f.uy()+f.sz()*f.uz())<1e-8,"Fallback frame remains orthogonal");
        }
        double lastAlpha=1,lastWidth=0;
        for(int age=0;age<44;age++) {
            var s=com.example.j35a.visual.WingtipVortex.section(age,100,75,0,0,1,true);
            check(s.alpha()<=lastAlpha&&s.width()>=lastWidth,"White core broadens and fades with age");
            lastAlpha=s.alpha();lastWidth=s.width();
        }
    }
    private static void recordedEffects() {
        var builder=new com.example.j35a.visual.RecordedVisualTrack.Builder();
        var q=new org.joml.Quaternionf().rotationX(-.30f);
        for(int tick=0;tick<=180;tick++) {
            if(tick==120||tick==140)builder.gap(tick,true);
            if(tick>=120&&tick<125)continue;
            builder.sample(com.example.j35a.visual.RecordedVisualTrack.POSITION,tick,tick>=90?2000:0,80,tick*2);
            builder.sample(com.example.j35a.visual.RecordedVisualTrack.ATTITUDE,tick,q.x,q.y,q.z,q.w);
            builder.sample(com.example.j35a.visual.RecordedVisualTrack.EFFECT_CONTROL,tick,100,tick<100?1:0,tick>=150?1:0);
            builder.sample(com.example.j35a.visual.RecordedVisualTrack.GROUND,tick,tick>=60&&tick<80?1:0);
        }
        var track=new com.example.j35a.visual.RecordedFlightEffectTrack(builder.build(),180);
        check(track.at(40,true).trail()>.95f&&track.at(40,true).cloud()>.7f,"Pull produces recorded condensation");
        check(!track.at(60,true).emitting()&&!track.at(70,true).emitting(),"Ground never emits a fresh trail");
        check(track.at(89,true).emitting()&&!track.at(90,true).emitting(),"Teleport does not emit a connecting segment");
        check(track.at(89,true).strip()!=track.at(92,true).strip(),"Trail strip breaks across warp");
        check(track.at(122,true)==null,"Removed actor leaves no invented effect");
        check(!track.at(140,true).emitting(),"Replacement cuts the old trail");
        check(track.at(179,true).burner()<1e-6f&&track.at(179,true).trail()<.01f,"Parked effects fade out");
        check(track.at(Double.NaN,true)==null&&track.at(-1,true)==null&&track.at(181,true)==null,"Invalid replay time");
        check(track.at(99,true).burner()>track.at(100,true).burner()&&track.at(100,true).burner()>0,"Burner release fades instead of switching off instantly");
        check(track.at(110,true).heat()>track.at(110,true).burner(),"Residual red heat fades more slowly than the released plume");
        check(track.at(99,true).heat()>track.at(100,true).heat()&&track.at(100,true).heat()>0,"AB interior cools without snapping");
        check(track.at(119,true).heat()<track.at(110,true).heat()&&track.at(119,true).heat()>0,"Cooling continues while normal throttle stays high");
        check(track.at(5,true).heat()>track.at(5,true).burner(),"Interior heats before the long flame builds");
        check(track.at(180,true).heat()<.005f,"Recorded parked heat eventually extinguishes");
        var random=new java.util.Random(71);
        for(int i=0;i<2500;i++) {
            double at=random.nextInt(10800)/60.0;boolean film=random.nextBoolean();var sample=track.at(at,film);
            track.at(180,film);track.at(0,film);track.at(122,film);
            check(java.util.Objects.equals(sample,track.at(at,film)),"Seeks and segment exports give identical envelopes");
            if(sample!=null) {
                check(sample.burner()>=0&&sample.burner()<=1&&sample.trail()>=0&&sample.trail()<=1&&sample.cloud()>=0&&sample.cloud()<=1&&sample.heat()>=0&&sample.heat()<=1,"Recorded values finite and bounded");
                double next=Math.min(180,at+.001);var nearby=track.at(next,film);
                if(nearby!=null&&sample.strip()==nearby.strip()) {
                    check(Math.abs(sample.burner()-nearby.burner())<.001,"Subframe smoothness");
                    check(Math.abs(sample.heat()-nearby.heat())<.001,"Hot nozzle subframe smoothness");
                }
            }
        }
    }
}
