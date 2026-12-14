package com.example.j35a.visual;

import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** A camera bolted to the airframe. No heading projection or previous-frame state. */
public final class AirframeCamera {
    public record Pose(Vector3d position, Quaterniond rotation, double yaw, double pitch, double roll) { }
    private AirframeCamera() { }

    /** Moving the pivot or adding a lateral offset returns full control to the editor. */
    public static boolean isTailOrbit(Vector3dc pivot, Vector3dc offset) {
        return Math.abs(pivot.x())<1e-6 && Math.abs(pivot.y()-CameraMove.TAIL_Y)<1e-6
                && Math.abs(pivot.z()-CameraMove.TAIL_Z)<1e-6 && offset.z()>0
                && Math.abs(offset.x())<1e-6 && Math.abs(offset.y())<1e-6;
    }

    public static boolean isMainWheelOrbit(Vector3dc pivot, Vector3dc offset) {
        if (offset.z()<=0 || Math.abs(offset.x())>=1e-6 || Math.abs(offset.y())>=1e-6) return false;
        var hub=LandingGearPose.wheelCenter(false,pivot.x()<0?-1:1);
        return pivot.distanceSquared(hub.x,hub.y,hub.z)<1e-12;
    }

    public static boolean isLandingOrbit(Vector3dc pivot, Vector3dc offset) {
        if (offset.z()<=0 || Math.abs(offset.x())>=1e-6 || Math.abs(offset.y())>=1e-6) return false;
        // Flashback may supply any interpolated point on the line between
        // the close-up and the final wide shot, including on a cold seek.
        double t=(pivot.y()-CameraMove.LANDING_Y)/(CameraMove.ROLLOUT_Y-CameraMove.LANDING_Y);
        return t>=-1e-6 && t<=1+1e-6
                && Math.abs(Math.abs(pivot.x())-Math.fma(t,CameraMove.ROLLOUT_X-CameraMove.LANDING_X,CameraMove.LANDING_X))<1e-6
                && Math.abs(pivot.z()-Math.fma(t,CameraMove.ROLLOUT_Z-CameraMove.LANDING_Z,CameraMove.LANDING_Z))<1e-6;
    }

    /** Track heading in the runway plane. Pitch and bank change abruptly at
     * touchdown and should be visible on the aircraft, not on the horizon. */
    public static Quaternionf landingHeading(Quaternionfc attitude) {
        var q=new Quaterniond(attitude).normalize();
        var forward=q.transform(new Vector3d(0,0,1));
        double yaw;
        if (Math.hypot(forward.x,forward.z)>1e-6) {
            yaw=Math.atan2(forward.x,forward.z);
        } else {
            var right=q.transform(new Vector3d(1,0,0));
            yaw=Math.atan2(-right.z,right.x);
        }
        return new Quaternionf().rotationY((float)yaw);
    }

    public static double landingPitch(Vector3dc origin, Quaternionfc heading, Vector3dc pivot,
                                      double radius, double yaw, double pitch, double wheelBottom) {
        return clearRunway(origin,heading,pivot,radius,yaw,pitch,wheelBottom,.30,.20);
    }

    /** Frame the moving hub with a little space for the strut. Settle on the
     * centre of the bay before the doors move, independent of wheel rotation. */
    public static Vector3d mainWheelFocus(int side,float down,float compression) {
        float fold=LandingGearPose.fold(down);
        var hub=LandingGearPose.wheelCenter(false,side);
        hub.y+=compression*AircraftMechanics.downGate(down);
        // A straight pan between the two compositions avoids chasing the hub
        // forward and then pulling back again during the last few frames.
        return new Vector3d(hub.x,hub.y+.17,hub.z).lerp(new Vector3d(side*1.30,-.57,-.48),fold);
    }

    public static double wheelPitch(Vector3dc origin, Quaternionfc attitude, Vector3dc pivot, double radius,
                                    double yaw, double pitch, double runwayY) {
        // Ease out of the low tracking shot using recorded height, not time
        // since playback started. A slow takeoff must not expose the ground.
        if (Double.isFinite(runwayY) && pitch < -8) {
            // Allow more height at the end of the move as the climb accelerates.
            double rise=Math.clamp((origin.y()-runwayY-2.19)/8.0,0,1);
            pitch=-8+(pitch+8)*rise*(3-2*Math.sqrt(rise));
        }
        return clearRunway(origin,attitude,pivot,radius,yaw,pitch,runwayY,.30,.40);
    }

    public static double tailPitch(Vector3dc origin, Quaternionfc attitude, Vector3dc pivot, double radius,
                                   double yaw, double pitch, double runwayY) {
        return clearRunway(origin,attitude,pivot,radius,yaw,pitch,runwayY,.45,.70);
    }

    /** Tilt the boom around the subject, without moving the target or changing the FOV.
     * The cosine and sine coefficients are the two boom axes projected onto world up. */
    private static double clearRunway(Vector3dc origin, Quaternionfc attitude, Vector3dc pivot, double radius,
                                     double yaw, double pitch, double runwayY, double clearance, double blend) {
        if (!Double.isFinite(runwayY) || radius<=0) return pitch;
        Vector3d up=new Quaterniond(attitude).normalize().conjugate().transform(new Vector3d(0,1,0));
        double angle=Math.toRadians(yaw), tilt=Math.toRadians(pitch);
        double a=up.y, b=up.x*Math.sin(angle)-up.z*Math.cos(angle);
        double focus=origin.y()-runwayY+up.dot(pivot);
        double height=focus+radius*(a*Math.sin(tilt)+b*Math.cos(tilt));
        // Smooth join with an unmodified orbit. Never steer an inverted or steeply banked shot.
        if (height>=clearance+blend || a<.55 || a*Math.cos(tilt)-b*Math.sin(tilt)<=0) return pitch;
        double safe=clearance+Math.pow(Math.max(0,height-clearance+blend),2)/(4*blend);
        double sine=(safe-focus)/(radius*Math.hypot(a,b));
        double limited=Math.toDegrees(Math.asin(Math.clamp(sine,-1,1))-Math.atan2(b,a));
        return Math.max(pitch,limited);
    }


    public static Pose resolve(Vector3dc origin, Quaternionfc attitude, Vector3dc mount, Vector3dc viewOffset,
                               double yawOffset, double pitchOffset, double rollOffset) {
        Quaterniond aircraft = new Quaterniond(attitude).normalize();
        // Airframe forward is +Z; Minecraft's camera looks down its local -Z.
        Quaterniond view = new Quaterniond(aircraft).rotateY(Math.toRadians(-yawOffset))
                .rotateX(Math.toRadians(pitchOffset)).rotateY(Math.PI);
        Vector3d position = aircraft.transform(new Vector3d(mount)).add(origin)
                .add(view.transform(new Vector3d(viewOffset)));
        view.rotateZ(Math.toRadians(rollOffset)).normalize();
        Vector3d forward = view.transform(new Vector3d(0, 0, -1));
        double horizontal = Math.hypot(forward.x, forward.z);
        double yaw = horizontal < 1e-10 ? 0 : Math.toDegrees(Math.atan2(-forward.x, forward.z));
        double pitch = Math.toDegrees(Math.atan2(-forward.y, horizontal));
        Quaterniond base = new Quaterniond().rotationY(Math.toRadians(180-yaw)).rotateX(Math.toRadians(-pitch));
        Quaterniond residual = base.conjugate().mul(view);
        double roll = Math.toDegrees(2 * Math.atan2(residual.z, residual.w));
        // Yaw/roll may change branches at vertical, but their composed rotation
        // stays continuous. Flashback applies all three in the same frame.
        roll = ((roll + 180) % 360 + 360) % 360 - 180;
        return new Pose(position, view, yaw, pitch, roll);
    }
}
