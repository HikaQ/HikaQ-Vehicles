import com.example.j35a.visual.HeatHaze;
import com.example.j35a.visual.RecordedFlightEffectTrack;
import com.example.j35a.visual.RecordedVisualTrack;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.Random;
import static com.example.j35a.visual.RecordedVisualTrack.*;

final class HeatHazeChecks {
    private static int checks;
    private static void check(boolean ok,String what) {
        checks++;
        if(!ok)throw new AssertionError(what);
    }

    static void run() {
        check(HeatHaze.step(0,0,false,false)==0,"cold");
        check(HeatHaze.step(1,100,true,true)==0,"parked");
        float a=0;
        for (int i=0;i<50;i++) a=HeatHaze.step(a,47,false,false);
        check(a>.3f && a<.45f,"non-burning haze");
        float b=a;
        for (int i=0;i<50;i++) b=HeatHaze.step(b,100,true,false);
        check(b>.99f && b<=1,"high setting");
        check(HeatHaze.step(b,47,false,false)>a && HeatHaze.step(b,47,false,false)<b,"release");
        check(HeatHaze.gain(a,10,true)>HeatHaze.gain(a,10,false),"filming gain");
        check(HeatHaze.gain(b,75,true)==0 && HeatHaze.gain(b,.25,true)==0,"cull");
        check(HeatHaze.gain(Float.NaN,4,true)==0,"invalid heat");
        check(HeatHaze.seconds(1.25)==HeatHaze.seconds(1.25+1280*10000),"bounded clock");
        var builder=new RecordedVisualTrack.Builder();
        for(int i=0;i<140;i++) {
            if(i==80)builder.gap(i,true);
            builder.sample(POSITION,i,i,0,0);
            builder.sample(ATTITUDE,i,0,0,0,1);
            builder.sample(GROUND,i,1);
            builder.sample(EFFECT_CONTROL,i,i<30?47:100,i<30?0:1,i>=110?1:0);
        }
        var track=new RecordedFlightEffectTrack(builder.build(),139);
        check(track.at(24,true).burner()==0 && track.at(24,true).haze()>.3,"regular power without flame");
        check(track.at(79.5,true).haze()>.99 && track.at(80,true).haze()<.3,"cut resets envelope");
        check(track.at(110,false).haze()==0,"no parked refraction");
        for(int i=412;i>=0;i--) {
            double t=i/3.;
            var h=track.at(t,true).haze();
            track.at(12,true);
            check(h==track.at(t,false).haze() && h>=0 && h<=1,"seek and preset independent");
        }

        var projection=new Matrix4f().perspective((float)Math.toRadians(65),16f/9,.05f,300);
        check(HeatHaze.project(projection,1600,900,0,0,14,.75f,6,6)==null,"behind camera");
        check(HeatHaze.project(projection,1600,900,0,0,1,.75f,6,6)!=null,"near plane crossing");
        check(HeatHaze.project(projection,1600,900,80,0,-4,.75f,6,6)==null,"outside frustum");
        check(HeatHaze.project(projection,0,900,0,0,-5,.75f,6,6)==null,"no framebuffer");
        var rnd=new Random(132);
        for(int i=0;i<300;i++) {
            var m=new Matrix4f(projection).translate(rnd.nextFloat()*12-6,rnd.nextFloat()*6-3,
                    -rnd.nextFloat()*22).rotateY(rnd.nextFloat()*6).rotateX(rnd.nextFloat()-.5f);
            int w=i%2==0 ? 1280 : 1600,h=w*9/16;
            float length=HeatHaze.length(rnd.nextFloat());
            var box=HeatHaze.project(m,w,h,0,0,0,.75f,length,12);
            if(box!=null)check(box.x()>=0 && box.y()>=0 && box.x()+box.width()<=w &&
                    box.y()+box.height()<=h,"subimage stays in framebuffer");
            for(int k=0;k<100;k++) {
                var p=new Vector4f(rnd.nextFloat()*4-2,rnd.nextFloat()*2.9f-1.25f,-length*rnd.nextFloat(),1).mul(m);
                if(p.w<=0 || p.z< -p.w || Math.abs(p.x)>p.w || Math.abs(p.y)>p.w)continue;
                float x=(1+p.x/p.w)*w*.5f,y=(1+p.y/p.w)*h*.5f;
                check(box!=null && x>=box.x() && x<=box.x()+box.width() && y>=box.y() &&
                        y<=box.y()+box.height(),"visible point inside cropped copy");
            }
        }
        System.out.println("PASS: "+checks+" heat haze checks");
    }
}
