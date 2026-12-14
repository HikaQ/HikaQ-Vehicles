package com.example.j35a.visual;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Rigid vanilla limbs; all dimensions are game-model calibration, not human anatomy. */
public final class PlayerPilotPose {
    public static final float SCALE=.64f,NECK_Y=.77f,SEAT_Z=4.50f;
    public static final float NECK_FORWARD=.02f;
    public static final float MAX_YAW=50,MIN_PITCH=-12,MAX_PITCH=22;
    public static final float PALM_Y=7;
    public record Part(Vector3f position,Quaternionf rotation) {
        /** ModelPart applies Z-Y-X. Use the explicit inverse for Minecraft's bundled JOML. */
        public Vector3f modelAngles() {
            double x=rotation.x,y=rotation.y,z=rotation.z,w=rotation.w;
            return new Vector3f((float)Math.atan2(2*(w*x+y*z),1-2*(x*x+y*y)),
                    (float)Math.asin(Math.max(-1,Math.min(1,2*(w*y-z*x)))),
                    (float)Math.atan2(2*(w*z+x*y),1-2*(y*y+z*z)));
        }
        /** Transform vanilla mesh coordinates (pixels) into aircraft model coordinates. */
        public Matrix4f matrix() {
            return new Matrix4f().translation(0,NECK_Y,SEAT_Z).scale(SCALE,-SCALE,-SCALE)
                    .translate(new Vector3f(position).div(16)).rotate(rotation).scale(1f/16);
        }
    }
    private PlayerPilotPose() { }
    public static Vector3f palm(boolean left,boolean slim) {return new Vector3f((left?1:-1)*(slim?.5f:1),PALM_Y,0);}
    public static Part arm(boolean left,boolean slim,float shoulderX,float shoulderY,Vector3fc grip) {
        Vector3f palm=palm(left,slim);
        float radius=palm.length()*SCALE/16;
        float dx=grip.x()-shoulderX*SCALE/16,dy=grip.y()-(NECK_Y-shoulderY*SCALE/16);
        float reach=radius*radius-dx*dx-dy*dy;
        if(!Float.isFinite(reach)||reach<=0)throw new IllegalArgumentException("Unreachable vanilla pilot grip");
        float shoulderZ=grip.z()-(float)Math.sqrt(reach);
        Vector3f position=new Vector3f(shoulderX,shoulderY,(SEAT_Z-shoulderZ)*16/SCALE);
        Vector3f direction=new Vector3f(dx,-dy,-(grip.z()-shoulderZ)).normalize();
        return new Part(position,new Quaternionf().rotationTo(palm.normalize(),direction));
    }
    public static Vector3f limitLook(float yaw,float pitch) {
        return new Vector3f(limit(yaw,-MAX_YAW,MAX_YAW),limit(pitch,MIN_PITCH,MAX_PITCH),0);
    }
    public static Part head(Vector3fc look) {
        Vector3f angles=limitLook(look.x(),look.y());
        Quaternionf q=new Quaternionf().rotationYXZ((float)Math.toRadians(angles.x),(float)Math.toRadians(angles.y),0);
        // Keep the neck attached to the torso. The upper seat is fitted to the
        // full head/hat sweep; looking sideways must not push the skull forward.
        return new Part(new Vector3f(0,0,-NECK_FORWARD*16/SCALE),q);
    }
    private static float limit(float value,float min,float max) {return Float.isFinite(value)?Math.max(min,Math.min(max,value)):0;}
}
