import com.example.j35a.audio.JetMix;
import com.example.j35a.audio.JetMix.Input;
import com.example.j35a.audio.JetMix.Voice;
import com.example.j35a.entity.WeaponBay;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import static com.example.j35a.audio.JetMix.Voice.*;

public final class JetAudioChecks {
    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    private static Input air(double range, double front, boolean cockpit, boolean boost, double gear) {
        return new Input(range,front,2.4,100,boost,false,false,cockpit,0,gear,.8,.1,0,0,4);
    }
    private static JetMix settle(Input state) {
        JetMix mix = new JetMix();
        for (int i=0;i<80;i++) mix.step(state);
        return mix;
    }
    private static Input bay(boolean cockpit, int door, int drop, int stores) {
        return new Input(6,0,1.7,65,false,false,false,cockpit,0,0,0,0,door,drop,stores);
    }
    private static float checkBay(boolean cockpit) {
        int open=WeaponBay.OPEN_TICKS;
        JetMix mix=settle(bay(cockpit,0,0,4));
        for (int i=1;i<=open;i++) {
            mix.step(bay(cockpit,i,0,4));
            require(mix.gain(HYDRAULIC)>0 && (mix.gain(BAY_LOCK)>0)==(i==open),"bay opening");
        }
        for (int i=1;i<=WeaponBay.DROP_TICKS;i++) {
            mix.step(bay(cockpit,open,i,4));
            require((mix.gain(RACK)>0)==(i==1) && mix.gain(IGNITION)==0 && mix.gain(BAY_LOCK)==0,"rack sequence");
        }
        mix.step(bay(cockpit,open,0,3));
        float peak=mix.gain(IGNITION);
        require(peak>0 && mix.gain(RACK)==0,"ignition at release");
        mix.step(bay(cockpit,open,0,3));
        require(mix.gain(IGNITION)==0,"no repeated ignition");
        mix.step(bay(cockpit,open,1,3));
        mix.step(bay(cockpit,open,0,3));
        require(mix.gain(IGNITION)==0,"cancelled release");
        for (int i=open-1;i>=0;i--) {
            mix.step(bay(cockpit,i,0,3));
            require((mix.gain(BAY_LOCK)>0)==(i==0),"close latch once");
        }
        mix.step(bay(cockpit,0,0,4));
        require(mix.gain(IGNITION)==0 && mix.gain(RACK)==0,"reload");
        mix=new JetMix();
        mix.step(bay(cockpit,open,3,2));
        require(mix.gain(IGNITION)==0 && mix.gain(RACK)==0 && mix.gain(BAY_LOCK)==0,"mid-shot seek");
        mix.step(bay(cockpit,0,0,0));
        require(mix.gain(IGNITION)==0 && mix.gain(BAY_LOCK)==0,"state jump");
        return peak;
    }
    public static void main(String[] args) throws Exception {
        require(checkBay(false)>checkBay(true),"canopy attenuates ignition");
        Path assets=Path.of("src/main/resources/assets/j35a");
        String json=Files.readString(assets.resolve("sounds.json"));
        for (Voice v:Voice.values()) {
            String path = v.path().replace('.','/');
            require(json.contains("\""+v.path()+"\"") && json.contains("\"j35a:"+path+"\""), v.path());
            byte[] file=Files.readAllBytes(assets.resolve("sounds/"+path+".ogg"));
            require(file.length>3000 && file[0]=='O' && file[1]=='g' && file[2]=='g' && file[3]=='S',
                    "Ogg file "+path);
        }
        var inside=settle(air(4,1,true,true,0));
        var front=settle(air(17,1,false,true,0));
        var back=settle(air(17,-1,false,true,0));
        require(inside.gain(CABIN)>.25 && inside.gain(RAIN)>.05 && inside.gain(CORE)<.001, "closed canopy");
        require(front.gain(INLET)>back.gain(INLET) && front.gain(REHEAT)<back.gain(REHEAT), "direction");
        require(front.gain(LIGHTOFF)==0 && back.gain(LIGHTOFF)==0, "no ignition on spawn");
        var full=settle(air(17,-1,false,false,0));
        var idle=settle(new Input(17,-1,0,0,false,false,true,false,0,1,0,0,0,0,4));
        require(full.gain(CORE)>5*idle.gain(CORE) && full.gain(REHEAT)==0,"dry throttle range");
        require(back.gain(REHEAT)>back.gain(CORE) && back.gain(CORE)==full.gain(CORE),
                "sustained reheat over the dry engine");
        var cabinDry=settle(air(4,1,true,false,0));
        require(inside.gain(CABIN)>1.35*cabinDry.gain(CABIN)
                && inside.gain(WIND)==cabinDry.gain(WIND),"pilot hears engine load above steady wind");
        var cutoff=air(17,-1,false,false,0);
        for(int i=0;i<50;i++) {
            float tail=back.gain(REHEAT);
            back.step(cutoff);
            full.step(cutoff);
            require(back.gain(REHEAT)<tail && (i>0 || back.gain(REHEAT)>0),"reheat eases out on cutoff");
            require(back.gain(CORE)==full.gain(CORE),"dry engine continues through cutoff");
        }
        require(back.gain(REHEAT)<.001,"no lingering reheat");
        var far=settle(air(220,1,false,true,0));
        for(Voice v: Voice.values()) require(far.gain(v)==0, "out of range "+v);
        var mix=settle(air(90,1,false,false,0));
        double cruising=mix.pitch(CORE);
        int ignitions=0;
        for(int i=1;i<=25;i++) {
            mix.step(air(90-i*3,1,false,true,0));
            if(mix.gain(LIGHTOFF)>0) ignitions++;
        }
        require(mix.pitch(CORE)>cruising && ignitions==1,"approaching jet");
        for(int i=1;i<=12;i++) mix.step(air(15+i*3,-1,false,false,0));
        require(mix.pitch(CORE)<cruising,"receding jet");
        int locks=0;
        for(int i=1;i<=45;i++) {
            mix.step(air(13,0,false,false,Math.min(i/29.,1)));
            if (mix.gain(LOCK)>0) locks++;
        }
        require(locks==1 && mix.gain(REHEAT)<.001,"single lock and afterburner fade");
        Input contact = new Input(12,0,1,0,false,false,true,false,0,1,0,0,0,0,4);
        mix.step(contact);
        require(mix.gain(TOUCHDOWN)>0,"touchdown");
        for(int i=0;i<30;i++) {
            mix.step(contact);
            require(mix.gain(TOUCHDOWN)==0,"touchdown repeat");
        }
        require(mix.gain(RUNWAY)>.15,"rolling");
        for(int i=0;i<100;i++) mix.step(new Input(12,0,0,0,false,true,true,false,0,1,0,0,0,0,4));
        for(Voice v: Voice.values()) require(mix.gain(v)<.001,"parked "+v);
        Input rainy = new Input(4,0,0,0,false,true,true,true,0,1,1,0,0,0,4);
        Input dry = new Input(4,0,0,0,false,true,true,true,0,1,0,0,0,0,4);
        for(int i=0;i<40;i++) mix.step(rainy);
        require(mix.gain(RAIN)>.2 && mix.gain(CORE)<.001,"rain on a parked aircraft");
        for(int i=0;i<40;i++) mix.step(dry);
        require(mix.gain(RAIN)<.001,"rain clears while still in cockpit");
        Random rng=new Random(350);
        for(int i=0;i<5000;i++) {
            mix.step(new Input(rng.nextDouble()*225,rng.nextDouble()*2-1,rng.nextDouble()*3.8,
                    rng.nextInt(101),rng.nextBoolean(),rng.nextBoolean(),rng.nextBoolean(),
                    rng.nextBoolean(),rng.nextDouble(),rng.nextDouble(),rng.nextDouble(),rng.nextDouble(),
                    rng.nextInt(WeaponBay.OPEN_TICKS+1),rng.nextInt(WeaponBay.DROP_TICKS+1),rng.nextInt(5)));
            for (Voice v : Voice.values()) {
                require(mix.gain(v)>=0 && mix.gain(v)<=1,"gain");
                require(mix.pitch(v)>=.5 && mix.pitch(v)<2,"pitch");
            }
        }
        System.out.println("PASS: jet sound bank, camera, Doppler, bay, ignition, park, 5000 state changes");
    }
}
