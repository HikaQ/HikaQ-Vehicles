import com.example.j35a.entity.FlightController;
import com.example.j35a.network.FlightInputC2SPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import java.util.Random;

/** Real controller and packet codec: no mock physics. Run with gradle flightChecks. */
public final class FlightControllerChecks {
    private static int assertions;
    public static void main(String[] args) {
        runway(); continuousLoops(); continuousRolls(); stability(); packets();
        System.out.println("PASS: " + assertions + " assertions; takeoff, continuous attitude, finite dynamics, packet validation");
    }
    private static FlightController.State state(FlightController.Result r) {
        return new FlightController.State(r.velocity(), r.attitude(), r.rates(), r.throttle());
    }
    private static FlightController.State initial() {
        return new FlightController.State(new Vec3(0, 0, 1.8), new Quaternionf(), Vec3.ZERO, 85);
    }
    private static void runway() {
        var s = new FlightController.State(Vec3.ZERO, new Quaternionf(), Vec3.ZERO, 0);
        boolean lifted = false; double distance = 0;
        for (int i = 0; i < 200; i++) {
            var r = FlightController.step(s, new FlightController.Input(1, -1, 0, 0, false), true);
            check(r.velocity().y == 0, "Ground math stays on runway until entity transitions");
            distance += r.velocity().length();
            check(!FlightController.canTakeOff(r, false), "No runway rotation with gear retracted");
            if (FlightController.canTakeOff(r, true)) { lifted = true; break; }
            s = state(r);
        }
        check(lifted && distance < 160, "Normal thrust permits takeoff on the demo runway");
        s = new FlightController.State(new Vec3(0, 0, 1), new Quaternionf(), Vec3.ZERO, 0);
        for (int i = 0; i < 50; i++) s = state(FlightController.step(s, FlightController.Input.NONE, true));
        check(s.velocity().length() < .002, "Idle ground braking stops aircraft");
    }
    private static void continuousLoops() {
        var s = initial(); int zeniths = 0, nadirs = 0; boolean high = false, low = false;
        for (int i = 0; i < 900; i++) {
            var r = FlightController.step(s, new FlightController.Input(0, -1, 0, 0, true), false);
            double y = FlightController.transform(r.attitude(), new Vec3(0, 0, 1)).y;
            if (y > .95 && !high) zeniths++;
            if (y < -.95 && !low) nadirs++;
            high = y > .95; low = y < -.95;
            check(Math.abs(r.attitude().lengthSquared() - 1) < 1e-5, "Loop attitude stays normalized");
            check(Math.abs(r.attitude().dot(s.attitude())) > .99, "No attitude jump at vertical or inverted flight");
            s = state(r);
        }
        check(zeniths >= 4 && nadirs >= 4, "At least four uninterrupted full loops");
    }
    private static void continuousRolls() {
        var s = initial(); int inverted = 0; boolean previous = false;
        for (int i = 0; i < 600; i++) {
            var r = FlightController.step(s, new FlightController.Input(0, 0, 0, 1, true), false);
            boolean upsideDown = FlightController.transform(r.attitude(), new Vec3(0, 1, 0)).y < -.90;
            if (upsideDown && !previous) inverted++;
            previous = upsideDown;
            check(Math.abs(r.attitude().dot(s.attitude())) > .99, "Continuous roll has no Euler wrap jump");
            s = state(r);
        }
        check(inverted >= 6, "At least six uninterrupted rolls");
        for (int i = 0; i < 60; i++) s = state(FlightController.step(s, FlightController.Input.NONE, false));
        check(s.rates().length() < 1e-5, "Angular inputs decay when released");
        Quaternionf q = new Quaternionf().rotateXYZ(.6f, .8f, 2f);
        Quaternionf antipodal = new Quaternionf(-q.x, -q.y, -q.z, -q.w);
        check(Math.abs(new Quaternionf(q).slerp(antipodal, .5f).dot(q)) > .9999, "Client interpolation takes shortest quaternion arc");
    }
    private static void stability() {
        var random = new Random(3501); var s = initial();
        for (int i = 0; i < 20000; i++) {
            var r = FlightController.step(s, new FlightController.Input(random.nextInt(3)-1, random.nextInt(3)-1,
                    random.nextInt(3)-1, random.nextInt(3)-1, random.nextBoolean()), false);
            check(Double.isFinite(r.velocity().length()) && r.velocity().length() <= 3.800001, "Bounded finite velocity");
            check(r.attitude().isFinite() && Math.abs(r.attitude().lengthSquared() - 1) < .00001, "Bounded finite attitude");
            check(r.throttle() >= 0 && r.throttle() <= 100, "Throttle limits"); s = state(r);
        }
        check(FlightController.capSpeed(new Vec3(Double.NaN, 0, 0)).equals(Vec3.ZERO), "Invalid velocity recovers safely");
        check(FlightController.safeAttitude(new Quaternionf(0, 0, 0, 0)).equals(new Quaternionf()), "Invalid quaternion recovers safely");
    }
    private static void packets() {
        for (int a=-1;a<=1;a++) for (int b=-1;b<=1;b++) for (int c=-1;c<=1;c++) for (int d=-1;d<=1;d++) {
            var p = new FlightInputC2SPacket(35, a, b, c, d, true, true);
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try { p.write(buf); check(p.equals(FlightInputC2SPacket.read(buf)), "All discrete controls round trip"); }
            finally { buf.release(); }
        }
        for (int size=0;size<20;size++) if (size != FlightInputC2SPacket.PAYLOAD_SIZE) {
            var b = new FriendlyByteBuf(Unpooled.buffer());
            try { b.writeZero(size); check(FlightInputC2SPacket.read(b) == null, "Wrong-length packet rejected"); }
            finally { b.release(); }
        }
        for (int offset=4;offset<9;offset++) {
            var b = new FriendlyByteBuf(Unpooled.buffer());
            try { new FlightInputC2SPacket(1,0,0,0,0,false,false).write(b); b.setByte(offset,127);
                check(FlightInputC2SPacket.read(b)==null,"Invalid axes and flags rejected"); }
            finally { b.release(); }
        }
    }
    private static void check(boolean condition, String label) {
        assertions++; if (!condition) throw new AssertionError(label);
    }
}
