import com.example.j35a.entity.WeaponBay;
import com.example.j35a.visual.MissilePlume;
import com.example.j35a.visual.MissileTrail;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public final class WeaponBayChecks {
    // OBJ positions are exported to six decimals. Compare the exact endpoints
    // so a tiny break or a T junction cannot pass by matching total area.
    private record Point(long x, long y, long z) {
        Point(double x,double y,double z) {
            this(Math.round(x*1e6),Math.round(y*1e6),Math.round(z*1e6));
        }
    }
    private record Edge(Point a, Point b) {
        Edge reverse() { return new Edge(b,a); }
    }
    private static void addEdges(Set<Edge> edges,Point[] v) {
        for(int i=0;i<3;i++) {
            var edge=new Edge(v[i],v[(i+1)%3]);
            require(!edge.a.equals(edge.b));
            if (!edges.remove(edge.reverse())) require(edges.add(edge));
        }
    }
    private static double inset(double x) {
        return .078*(1-Math.abs(Math.abs(x*10)%2-1));
    }
    private static double clearance(double x,double z) {
        return Math.min(.8-Math.abs(x),Math.min(z+2,2.33-z)-inset(x));
    }

    private static void require(boolean value) {
        if (!value) throw new AssertionError("Weapon bay regression");
    }

    public static void main(String[] args) throws Exception {
        int step=0;
        for(int i=0;i<WeaponBay.OPEN_TICKS;i++) {
            int next=WeaponBay.advance(step,true);
            require(WeaponBay.angle(next)>WeaponBay.angle(step));
            require(WeaponBay.advance(next,false)==step);
            step=next;
        }
        require(WeaponBay.advance(step,true)==step && WeaponBay.advance(0,false)==0);
        require(WeaponBay.angle(0)==0 && WeaponBay.angle(step)>Math.PI/2);
        var used=new HashSet<Float>();
        for(int i=0;i<WeaponBay.CAPACITY;i++) {
            float x=WeaponBay.slot(i);
            for(float old:used) require(Math.abs(x-old)>.32f);
            require(Math.abs(x)+.16f<WeaponBay.HINGE_X-.07f && used.add(x));
            if(i%2==1)require(x==-WeaponBay.slot(i-1));
        }
        for (int i=0;i<WeaponBay.DROP_TICKS;i++)
            require(WeaponBay.height(i+1)<WeaponBay.height(i));
        require(WeaponBay.height(0)==WeaponBay.RACK_Y);
        require(WeaponBay.height(WeaponBay.DROP_TICKS)+.16f<WeaponBay.FLOOR);
        for(boolean fire : new boolean[]{false,true}) for(boolean hit : new boolean[]{false,true})
            require(WeaponBay.mayBreakBlocks(fire,hit)==(fire && hit));

        Path model=Path.of(args[0]);
        checkSkin(model);
        checkAtlas(model.getParent().getParent().getParent().resolve("textures/entity/bay_equipment.png"));
        checkSmoke(model.getParent().getParent().getParent().resolve("textures/entity/exhaust_trail.png"));
        checkIgnition();
        System.out.println("Weapon bay: solid doors, atlas, four slots, release, terrain gates, ignition and smoke playback passed");
    }

    private static void checkIgnition() {
        for (double t:new double[]{Double.NaN,Double.POSITIVE_INFINITY,-1,0})
            require(MissilePlume.at(t,49,false)==null);
        var lit=MissilePlume.at(.5,49,false);
        var steady=MissilePlume.at(5,49,false);
        require(lit.spark()>.98 && steady.spark()==0 && steady.length()>lit.length());
        require(MissilePlume.at(.04,49,false).gain()<.05);
        require(MissilePlume.at(5,49,true).gain()>steady.gain());
        require(MissilePlume.at(.5,49,false).equals(lit));
        require(Math.abs(WeaponBay.NOSE+2.46-MissilePlume.EXIT-.579)<1e-5);
        for(int seed:new int[]{0,19,-601,47015}) {
            double previous=0;
            for(int k=1;k<=400;k++) {
                var frame=MissilePlume.at(k/40.,seed,true);
                require(frame.length()>0 && frame.length()<2.8 && Math.abs(frame.length()-previous)<.09);
                previous=frame.length();
                require(MissilePlume.row(frame,0).offset()==0 && MissilePlume.row(frame,1).light()==0);
                for(int i=0;i<=24;i++) {
                    var row=MissilePlume.row(frame,i/24.);
                    require(row.radius()>0 && row.radius()<.26 && row.light()>=0 && row.light()<1.7);
                }
            }
        }
    }

    private static void checkSmoke(Path mask) throws Exception {
        var texture=ImageIO.read(mask.toFile());
        require(texture.getWidth()==128 && texture.getHeight()==512);
        for(int y=0;y<512;y++) {
            require((texture.getRGB(0,y)>>>24)==0 && (texture.getRGB(127,y)>>>24)==0);
        }
        for(int x=0;x<128;x++)
            require(Math.abs((texture.getRGB(x,0)>>>24)-(texture.getRGB(x,511)>>>24))<36);
        var trace=new MissileTrail(new java.util.UUID(14,51));
        trace.orientation(new Quaternionf().rotationY((float)(Math.PI/2)));
        trace.add(20,Vec3.ZERO);
        trace.add(21,new Vec3(2,0,0));
        trace.add(21,new Vec3(5,0,0));
        trace.add(22,new Vec3(10,0,0));
        require(trace.size()==3 && !trace.active(20) && trace.active(21));
        require(trace.tipAt(19)==null && trace.tipAt(23)==null);
        require(trace.tipAt(20).equals(Vec3.ZERO) && trace.tipAt(22).equals(new Vec3(10,0,0)));
        require(trace.tipAt(20.75).equals(new Vec3(3.75,0,0)));
        require(trace.origin(trace.sample(1)).distanceTo(new Vec3(.65,0,0))<1e-5);
        require(trace.section(1,.9,20.5,false)==null);
        require(trace.section(1,.5,20.5,false).alpha()==0);
        require(trace.section(1,1,21,false).alpha()>0);
        var fresh=trace.section(1,.75,21,false);
        var old=trace.section(1,.75,34,false);
        require(old.alpha()<fresh.alpha() && old.radius()>fresh.radius());
        require(trace.section(1,.75,21,true).alpha()>fresh.alpha());
        require(trace.section(1,1,22,false).equals(trace.section(2,0,22,false)));
        require(trace.section(1,.75,21,false).equals(fresh));
        require(trace.section(1,1,21+MissileTrail.LIFE,false)==null);
        require(!trace.active(22+MissileTrail.LIFE));
        trace.add(23,new Vec3(85,0,0));
        trace.add(25,new Vec3(87,0,0));
        require(trace.tipAt(22.5)==null && trace.tipAt(24)==null);
        require(trace.section(3,1,23,false)==null && trace.section(4,1,25,false)==null);
        for (int tick=26;tick<300;tick++) {
            trace.add(tick,new Vec3(tick,0,0));
            require(!trace.expire(tick) && trace.size()<=MissileTrail.LIFE+3);
        }
        require(trace.section(trace.size()-1,.5,299,false).alpha()>.2f);
        require(trace.expire(330));
    }

    private static void checkAtlas(Path path) throws Exception {
        var atlas=ImageIO.read(path.toFile());
        require(atlas!=null && atlas.getWidth()==2048 && atlas.getHeight()==1024);
        // The ends of the cylinder wrap meet above the load. Check both
        // neighbouring texels since the entity texture uses linear filtering.
        for(int x=64;x<1984;x++) {
            require(atlas.getRGB(x,23)==atlas.getRGB(x,343));
            require(atlas.getRGB(x,24)==atlas.getRGB(x,344));
        }
        for(int y=928;y<992;y++) for(int x=1952;x<2016;x++)
            require(atlas.getRGB(x,y)==0xffffffff);
        for(int y:new int[]{184,594,918}) {
            var colors=new HashSet<Integer>();
            for(int x=64;x<1680;x++)colors.add(atlas.getRGB(x,y));
            require(colors.size()>=8);
        }
    }

    private static void checkSkin(Path file) throws Exception {
        var fixed=new HashSet<Edge>();
        var outside=new HashSet<Edge>();
        var solids=java.util.List.of(new HashSet<Edge>(),new HashSet<Edge>());
        int side=0, groups=0, n=0;
        String mat="";
        double[] x=new double[3],y=new double[3],z=new double[3],area=new double[2];
        try(var reader=Files.newBufferedReader(file)) {
            for(String line; (line=reader.readLine())!=null;) {
                if(line.startsWith("g ")) {
                    side=switch(line) {case "g weapon_port" -> 1; case "g weapon_starboard" -> -1; default -> 0;};
                    if(side!=0)groups++;
                } else if(line.startsWith("usemtl ")) {
                    mat=line.substring(7);
                } else if(line.startsWith("v ")) {
                    String[] v=line.split(" ");
                    x[n]=Double.parseDouble(v[1]); y[n]=Double.parseDouble(v[2]); z[n]=Double.parseDouble(v[3]);
                    n++;
                } else if(line.startsWith("f ")) {
                    require(n==3);
                    n=0;
                    if(side==0 && !mat.equals("skin_belly"))continue;
                    double cx=(x[0]+x[1]+x[2])/3,cz=(z[0]+z[1]+z[2])/3;
                    if(side==0 && (Math.abs(cx)>1.1 || cz< -2.3 || cz>2.63)) continue;
                    Point[] points=new Point[3];
                    for(int j=0;j<3;j++)points[j]=new Point(x[j],y[j],z[j]);
                    if(side!=0) {
                        int index=side>0?0:1;
                        addEdges(solids.get(index),points);
                        for(int j=0;j<3;j++)require(x[j]*side>=-1e-5 && clearance(x[j],z[j])>=-2e-6);
                        if(mat.equals("bay_door"))continue;
                        require(mat.equals("skin_belly"));
                        for(double h:y)require(Math.abs(h-WeaponBay.FLOOR)<.012);
                        addEdges(outside,points);
                        double cross=(x[1]-x[0])*(z[2]-z[0])-(x[2]-x[0])*(z[1]-z[0]);
                        require(cross>0);
                        area[index]+=cross*.5;
                    } else {
                        require(clearance(cx,cz)<=2e-6);
                        addEdges(fixed,points);
                    }
                }
            }
        }
        require(groups==2 && !outside.isEmpty());
        for(var part:solids) require(part.isEmpty());
        for(var edge:outside) {
            require(fixed.contains(edge.reverse()));
            require(Math.abs(clearance((edge.a.x+edge.b.x)/2e6,(edge.a.z+edge.b.z)/2e6))<2e-6);
        }
        // Each end removes four triangles per leaf with base .20 and depth .078.
        for(double a:area)require(Math.abs(a-(4.33*.80-8*.20*.078/2))<.00001);
    }
}
