import com.example.j35a.visual.CockpitPose;
import com.example.j35a.visual.CockpitLighting;
import com.example.j35a.visual.CabinSequence;
import com.example.j35a.visual.CockpitSunlight;
import com.example.j35a.visual.CockpitDisplay;
import com.example.j35a.visual.HorizonWindow;
import com.example.j35a.visual.AircraftLights;
import com.example.j35a.visual.CockpitKeys;
import com.example.j35a.visual.CockpitKeys.Key;
import com.example.j35a.visual.CockpitKeys.Lamp;
import com.example.j35a.visual.LampFinish;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** End effector attachment and invariant limb length across the full input envelope. */
public final class CockpitPoseChecks {
    private static int checks;
    public static void main(String[] args) throws Exception {
        for(int p=-10;p<=10;p++)for(int r=-10;r<=10;r++)for(int power=0;power<=10;power++) {
            var pose=new CockpitPose(new Vector3f(p/10f,r/10f,0),power/10f);
            for(String side:new String[]{"port","starboard"}) {
                var arm=side.equals("port")?pose.port:pose.starboard;
                require(Math.abs(arm.shoulder().distance(arm.elbow())-CockpitPose.scalar("upper_arm"))<1e-5,"upper arm length");
                require(Math.abs(arm.wrist().distance(arm.elbow())-CockpitPose.scalar("forearm"))<1e-5,"forearm length");
                var wrist=pose.transform("pilot_hand_"+side).transformPosition(CockpitPose.point("wrist_"+side));
                require(wrist.distance(arm.wrist())<1e-5,"hand remains attached to control");
                var rest=CockpitPose.solve(CockpitPose.point("shoulder_"+side),CockpitPose.point("wrist_"+side));
                require(pose.transform("pilot_forearm_"+side).transformPosition(rest.elbow()).distance(arm.elbow())<1e-5,"elbow seam closed");
                require(pose.transform("pilot_forearm_"+side).transformPosition(rest.wrist()).distance(arm.wrist())<1e-5,"wrist seam closed");
                require(arm.elbow().y>.54,"elbow stays above console");
            }
        }
        var pull=new CockpitPose(new Vector3f(-1,0,0),0);var push=new CockpitPose(new Vector3f(1,0,0),0);
        require(pull.transform("cockpit_stick").transformPosition(CockpitPose.point("stick_grip")).z<CockpitPose.point("stick_grip").z,"nose-up pulls aft");
        require(push.transform("cockpit_stick").transformPosition(CockpitPose.point("stick_grip")).z>CockpitPose.point("stick_grip").z,"nose-down pushes forward");
        var left=new CockpitPose(new Vector3f(0,-1,0),0);var right=new CockpitPose(new Vector3f(0,1,0),1);
        require(left.starboard.wrist().x>right.starboard.wrist().x,"right bank moves stick to starboard");
        require(right.port.wrist().z>left.port.wrist().z,"power advances throttle forward");
        var again=new CockpitPose(new Vector3f(-1,0,0),0);
        require(again.starboard.wrist().equals(pull.starboard.wrist()),"pose independent of evaluation/seek history");
        if(args.length>0) {
            var rows=new com.google.gson.JsonArray();
            for(int p=-1;p<=1;p++)for(int r=-1;r<=1;r++)for(int t=0;t<=2;t++) {
                var pose=new CockpitPose(new Vector3f(p,r,0),t/2f);var row=new com.google.gson.JsonObject();
                row.addProperty("pitch",p);row.addProperty("roll",r);row.addProperty("power",t/2f);
                for(String group:new String[]{"cockpit_stick","cockpit_throttle","pilot_upper_port","pilot_forearm_port","pilot_hand_port","pilot_upper_starboard","pilot_forearm_starboard","pilot_hand_starboard"}) {
                    var array=new com.google.gson.JsonArray();for(float value:pose.transform(group).get(new float[16]))array.add(value);row.add(group,array);
                }
                rows.add(row);
            }
            var output=java.nio.file.Path.of(args[0]);java.nio.file.Files.createDirectories(output.toAbsolutePath().getParent());
            java.nio.file.Files.writeString(output,new com.google.gson.Gson().toJson(rows));
        }
        System.out.println("PASS: "+checks+" cockpit rig assertions");
        checkLighting();
        checkKeys();
        checkDisplays();
        checkWindow();
        checkFinish();
        checkSunlight();
    }
    private static void checkKeys() {
        var positions=java.util.EnumSet.noneOf(Key.class);
        for(int s=-1;s<=1;s+=2)for(int i=0;i<3;i++)
            require(positions.add(CockpitKeys.at(s,i)), "one unique key per slot");
        require(positions.size()==Key.values().length,"each state has a socket");
        var off=new AircraftLights.State(false,false);
        var empty=new CockpitKeys(false,off,0,false,0,0);
        for(Key key:positions)require(empty.lamp(key)==Lamp.OFF,"inactive key stays unlit");
        var parked=new CockpitKeys(true,new AircraftLights.State(true,true),0,false,1,1);
        require(parked.lamp(Key.HOLD)==Lamp.AMBER && parked.lamp(Key.GLASS)==Lamp.AMBER,"stationary view");
        require(parked.lamp(Key.LANDING)==Lamp.ICE && parked.lamp(Key.NAV)==Lamp.MINT,"exterior lamps");
        int samples=0;
        for(int i=0;i<=1000;i++)for(int dir=-1;dir<=1;dir+=2) {
            float gear=dir==1?i/1000f:(1000-i)/1000f;
            var state=new CockpitKeys(false,off,75,false,gear,0);
            require(state.lamp(Key.GEAR)==(gear==1?Lamp.MINT:gear==0?Lamp.OFF:Lamp.AMBER),"match display");
            require(state.lamp(Key.POWER)==Lamp.ICE && state.lamp(Key.GLASS)==Lamp.OFF,"running state");
            require(state.lamp(Key.LANDING)==Lamp.OFF,"manual light state is respected");
            require(new CockpitKeys(false,off,100,true,gear,0).lamp(Key.POWER)==Lamp.AMBER,"boost colour");
            samples++;
        }
        require(parked.lamp(Key.GEAR)==Lamp.MINT && empty.lamp(Key.GEAR)==Lamp.OFF,"backwards seek");
        require(CockpitKeys.ink(0)!=CockpitKeys.ink(1),"day and night keys");
        System.out.println("PASS: "+samples+" cockpit key states");
    }

    private static void checkWindow() {
        int samples=0;
        for(int step=0;step<=720;step++) {
            float bank=step*.5f;
            for(int pitch=-90;pitch<=90;pitch+=3) {
                checkWindowAt(CockpitDisplay.horizonFraction(pitch),bank);
                samples++;
            }
        }
        // Also hit vertices exactly so a shared endpoint cannot cause an extra split.
        for(int i=0;i<HorizonWindow.SIDES;i++) {
            int x=HorizonWindow.x(i), y=HorizonWindow.y(i);
            checkWindowAt(0,(float)Math.toDegrees(Math.atan2(-y,x)));
            samples++;
        }
        System.out.println("PASS: "+samples+" clipped horizon samples");
    }
    private static void checkWindowAt(float fraction,float bank) {
        double nx=Math.sin(Math.toRadians(bank)),ny=Math.cos(Math.toRadians(bank));
        int w=HorizonWindow.HALF_WIDTH,h=HorizonWindow.HALF_HEIGHT,cut=HorizonWindow.CUT;
        double shift=h*fraction;
        double[] area={0,0};
        HorizonWindow.draw(fraction,bank,(px,py,x0,y0,x1,y1,sky)->{
            double tri=((x0-px)*(y1-py)-(y0-py)*(x1-px))*.5;
            require(tri>=-.001,"consistent winding");
            require(Math.abs(px*nx+py*ny-shift)<.0001,"fan centre on horizon");
            double d=(x0+x1)*nx+(y0+y1)*ny-2*shift;
            require(sky?d<=.0001:d>=-.0001,"correct side of horizon");
            area[sky?0:1]+=tri;
        },(x0,y0,x1,y1)->{
            require(Math.abs(nx*x0+ny*y0-shift)<.0001 && Math.abs(nx*x1+ny*y1-shift)<.0001,"horizon endpoints");
            require(Math.hypot(x0-x1,y0-y1)>1,"horizon remains visible");
            require(onRim(x0,y0) && onRim(x1,y1),"line reaches opposite edges");
        });
        require(Math.abs(area[0]+area[1]-(4*w*h-2*cut*cut))<.01,"complete cut-corner coverage");
        require(area[0]>0 && area[1]>0,"both fills present");
        if(fraction==0)require(Math.abs(area[0]-area[1])<.01,"centred horizon bisects the panel");
    }
    private static boolean onRim(float x,float y) {
        float dx=HorizonWindow.HALF_WIDTH-Math.abs(x),dy=HorizonWindow.HALF_HEIGHT-Math.abs(y);
        return Math.abs(Math.min(Math.min(dx,dy),dx+dy-HorizonWindow.CUT))<.0001;
    }
    private static void checkSunlight() {
        var upright=new Quaternionf();
        var noon=CockpitSunlight.at(upright,0,0,1);
        require(noon.direct()==1 && noon.warmth()==0,"clear midday sky");
        require(CockpitSunlight.at(upright,0,1,1).direct()==0,"overcast");
        require(CockpitSunlight.at(upright,0,0,0).direct()==0,"covered deck");
        require(CockpitSunlight.at(upright,(float)Math.PI,0,1).direct()==0,"night");
        var dawn=CockpitSunlight.at(upright,-1.12f,0,1);
        var dusk=CockpitSunlight.at(upright,1.12f,0,1);
        require(dawn.reflection(-.62f,0,0,0)>dusk.reflection(-.62f,0,0,0),"morning reflection");
        require(dawn.reflection(.62f,0,0,0)<dusk.reflection(.62f,0,0,0),"evening reflection");
        require(dawn.warmth()>.5f && dawn.tint()==dusk.tint(),"low-sun tint");
        var palette=CockpitLighting.at(0);
        float last=1;
        for(int i=0;i<=720;i++) {
            var q=new Quaternionf().rotationZ((float)(i*Math.PI/360));
            var sun=CockpitSunlight.at(q,0,0,1);
            require(Math.abs(last-sun.direct())<.03f,"no step during bank");
            if(i==360)require(sun.direct()==0,"no overhead glare when inverted");
            last=sun.direct();
            for(int j=-10;j<=10;j++) {
                int fill=palette.panelFill(j*.1f,-.72f,.15f,.55f,0,1,sun);
                require(brightness(fill)+800<brightness(palette.secondary()),"legibility through roll");
                require(palette.panelFill(j*.1f,0,0,0,0,0,sun)==palette.background(),"long shot fade");
            }
        }
        require(noon.equals(CockpitSunlight.at(upright,0,0,1)),"sun independent of previous frames");
        int count=0;
        for(int p=-10;p<=10;p++)for(int r=-10;r<=10;r++)for(int t=0;t<=10;t++) {
            var axes=new Vector3f(p*.1f,r*.1f,0);
            var pose=new CockpitPose(axes,t*.1f);
            for(int side=-1;side<=1;side+=2) {
                boolean left=side>0;
                String part=left?"throttle":"stick";
                var hand=pose.transform("cockpit_"+part).transformPosition(CockpitPose.point(part+"_grip"));
                var anchor=CockpitPose.grip(left,axes,t*.1f);
                require(hand.equals(anchor),"shadow follows the rendered hand");
                require(Math.abs(anchor.x-dawn.shadowX(hand,side))<.05f,"contact stays on armrest");
                require(Math.abs(anchor.z-dusk.shadowZ(hand))<.055f,"forearm follows grip travel");
                require(noon.contact(hand)>0 && noon.contact(hand)<.5f,"bounded contact shade");
                count++;
            }
        }
        System.out.println("PASS: 721 roll angles and "+count+" contact anchors");
    }
    private static void checkFinish() {
        require(CockpitLighting.nearGlass(.8f,-.2f)==0,"no light on back of panel");
        require(CockpitLighting.nearGlass(16,2)==0,"no coating at long range");
        require(CockpitLighting.nearGlass(1,.7f)==1,"full strength at player eye");
        require(CockpitLighting.nearGlass(Float.NaN,1)==0,"invalid camera");
        var day=CockpitLighting.at(0);
        require(day.underGlass(0x00ffffff)==day.background(),"no tint at distance");
        require(day.underGlass(0xffcbe0ff)==0xffcbe0ff,"opaque edge swatch");
        int samples=0;
        for(int i=-10;i<=10;i++) for(int j=-10;j<=10;j++) for(int k=-5;k<=5;k++) {
            float u=i/10f,v=j/10f,eye=k/5f;
            int base=CockpitLighting.coating(u,v,eye,.4f,0,0,0,1);
            int night=CockpitLighting.coating(u,v,eye,.4f,0,1,0,1);
            int low=CockpitLighting.coating(u,v,eye,.4f,eye,0,1,1);
            require((night>>>24)<=(base>>>24) && (night>>>24)<11,"low reflection at night");
            require((base>>>24)<35 && (low>>>24)<35,"preserve screen contrast");
            require((low>>16&255)>(base>>16&255),"warmer reflected sunset");
            require(brightness(day.underGlass(base))+800<brightness(day.secondary()),"label contrast");
            require(base==CockpitLighting.coating(u,v,eye,.4f,0,0,0,1),"stable after seek");
            samples++;
        }
        System.out.println("PASS: "+samples+" panel reflection samples");
    }
    private static void checkDisplays() {
        require(CockpitDisplay.heading(359.7f).equals("000"),"rounded heading wraps");
        require(CockpitDisplay.heading(-1).equals("359"),"negative heading");
        require(CockpitDisplay.heading(721).equals("001"),"multiple turns");
        require(CockpitDisplay.signed(-.1f,2).equals("+00"),"no negative zero");
        require(CockpitDisplay.signed(-2.5f,2).equals("-03"),"symmetric rounding");
        require(CockpitDisplay.clearance(-1).equals("----"),"unavailable clearance");
        require(CockpitDisplay.clearance(Float.POSITIVE_INFINITY).equals("----"),"invalid clearance");
        require(CockpitDisplay.clearance(Float.NaN).equals("----"),"missing height");
        require(CockpitDisplay.clearance(0).equals("0000"),"ground level");
        require(CockpitDisplay.clearance(12020).equals("12020"),"no digit truncation");
        checkPilotView();
        float last=-1;
        for (int p=-90;p<=90;p++) {
            float h=CockpitDisplay.horizonFraction(p);
            require(h>=last && Math.abs(h)<1 && h==-CockpitDisplay.horizonFraction(-p),"disc remains bounded");
            last=h;
        }
        var top=CockpitPose.point("heading_display");
        var lower=CockpitPose.point("standby_display");
        double tilt=Math.toRadians(CockpitPose.scalar("standby_tilt_degrees"));
        require(top.y-.026>.8 && lower.y+.060*Math.cos(tilt)<.44,"no overlap with main display");
        require(tilt>0 && tilt<Math.PI/2 && lower.z>4.5f,"lower glass faces the eye");
        System.out.println("PASS: instrument layout, readouts and 181 pitch samples");
    }
    private static void checkPilotView() {
        float previousTrim=8;
        for(int fov=30;fov<=110;fov++) {
            float trim=CockpitDisplay.viewPitch(0,fov);
            require(trim>=0 && trim<=previousTrim,"wide views need less adjustment");
            previousTrim=trim;
            if(fov>=85)require(trim==0,"wide view remains level");
            if(fov>=70) {
                double bottom=Math.atan2(.531,.753)-Math.toRadians(trim);
                double y=.5+.5*Math.tan(bottom)/Math.tan(Math.toRadians(fov*.5));
                require(y<=.891,"lower edge clear of normal hotbar");
            }
            float previous=-81;
            for(int n=-320;n<=320;n++) {
                float pitch=.25f*n;
                float corrected=CockpitDisplay.viewPitch(pitch,fov);
                require(corrected>previous && corrected<=80 && corrected>=-80,"free look stays monotonic");
                if(Math.abs(n)==320 || fov>=85)require(corrected==pitch,"unchanged free look limits");
                previous=corrected;
            }
        }
        System.out.println("PASS: cockpit framing across 81 FOV values and 641 look angles each");
    }
    private static int brightness(int color) {
        return 3*(color>>16&255)+6*(color>>8&255)+(color&255);
    }
    private static void checkLighting() {
        require(CabinSequence.at(0,0)==CabinSequence.LIVE,"legacy recording");
        int phase=CabinSequence.next(-1,false,true,true);
        float previousLight=0;
        for(int i=0;i<68;i++) {
            var a=CabinSequence.at(phase,.5f);
            require(a.light()>=previousLight && a.light()<=1,"startup progress");
            previousLight=a.light();
            if(i<44)require(Math.abs(a.seated()-CabinSequence.at(144-i,.5f).seated())<.00001f,"reverse travel");
            phase=CabinSequence.next(phase,true,true,true);
        }
        require(phase==0 && CabinSequence.next(110,true,true,false)==0,"ready and cancel");
        require(CabinSequence.next(0,true,false,true)==201 && CabinSequence.next(216,false,false,false)==-1,"quick exit");
        require(CabinSequence.next(144,true,false,true)==-1 && CabinSequence.next(-1,false,true,false)==45,"closed canopy");
        for(float n:new float[]{0,.5f,1}) {
            var base=CockpitLighting.at(n);
            require(base.scale(1).equals(base) && base.scale(0).text()==0xff000000,"neutral, black");
            require((base.scale(1.2f).text()&255)>=(base.text()&255),"clip without wrap");
        }
        var day=CockpitLighting.at(LampFinish.night(0));
        var night=CockpitLighting.at(LampFinish.night((float)Math.PI));
        require(day.background()==0xff0b141c && !day.equals(night),"daylight palette");
        require(brightness(night.sky())<brightness(day.sky()),"dim wide fills at night");
        require(brightness(night.cyan())>brightness(night.secondary()),"readout hierarchy");
        var last=day;
        for(int i=0;i<=256;i++) {
            float t=i/256f;
            var current=CockpitLighting.at(t);
            require(brightness(current.background())<=brightness(last.background()),"panel fade");
            require(brightness(current.secondary())-brightness(current.header())>900,"labels remain legible");
            require(brightness(current.sky())<brightness(current.text()),"horizon contrast");
            require((current.hud()>>>24)==255 && (current.amber()>>>24)==255,"opaque digits");
            require(current.equals(CockpitLighting.at(t)),"palette reproducible on seek");
            last=current;
        }
        float previous=1;
        for(int i=0;i<=90;i++) {
            float d=i*.1f;
            float lit=CockpitLighting.backlight(1,d*d);
            require(lit<=previous && lit>=0 && previous-lit<.042f,"continuous falloff");
            require(CockpitLighting.backlight(0,d*d)==0,"no key glow by day");
            previous=lit;
        }
        require(previous==0 && CockpitLighting.backlight(1,1)==1,"near and far");
        require(CockpitLighting.backlight(1,Float.NaN)==0,"invalid camera");
        System.out.println("PASS: 257 cockpit palette samples and 91 viewing distances");
    }
    private static void require(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
}
