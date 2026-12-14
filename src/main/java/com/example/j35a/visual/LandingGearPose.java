package com.example.j35a.visual;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Quaternionf;

/** Stateless model-space linkage. +Z is forward; input is 1 down / 0 stowed.
 * All poses depend only on progress, including during reverse playback and seeks.
 * Visual linkage dimensions belong to our model, not a claim of factory dimensions.
 */
public final class LandingGearPose {
    public static final float MAIN_ANGLE = (float)Math.toRadians(-104);
    public static final float NOSE_ANGLE = (float)Math.toRadians(-92);
    public static final float WHEEL_CANT = (float)-Math.atan(1 / 1.56);
    public static final float FOLD_END = .78f;
    private LandingGearPose() { }
    private static float smooth(float t) { t=Math.max(0,Math.min(1,t));return t*t*(3-2*t); }
    public static float fold(float down) { return smooth((1-down)/FOLD_END); }
    public static float doorOpen(float down) { return 1-smooth((1-down-FOLD_END)/(1-FOLD_END)); }
    public static Vector3f pivot(boolean nose,int side) {
        return nose?new Vector3f(0,-.4f,4.80f):new Vector3f(side*1.15f,-.48f,-1.35f);
    }
    public static Matrix4f leg(boolean nose,int side,float down) {
        Vector3f h=pivot(nose,side);
        return new Matrix4f().translation(h).rotateX((nose?NOSE_ANGLE:MAIN_ANGLE)*fold(down)).translate(-h.x,-h.y,-h.z);
    }
    public static Matrix4f wheel(int side,float down) {
        Matrix4f leg=leg(false,side,down);
        Vector3f spindle=new Vector3f(side*1.15f,-1.79f,-1.21f);
        Vector3f moved=leg.transformPosition(new Vector3f(spindle));
        // Turn the wheel/spindle about its inner bearing to fit the sloping
        // side bay. The strut stays on its own side throughout the movement.
        return new Matrix4f().translation(moved).rotateZ(side*WHEEL_CANT*fold(down))
                .translate(-moved.x,-moved.y,-moved.z).mul(leg);
    }
    public static Vector3f braceAnchor(boolean nose,int side) {
        return nose?new Vector3f(0,-.32f,4.70f):new Vector3f(side*1.15f,-.35f,-.90f);
    }
    public static Vector3f braceAttachment(boolean nose,int side) {
        return nose?new Vector3f(0,-1.70f,5.25f):new Vector3f(side*1.15f,-1.56f,-1.25f);
    }
    public static Vector3f[] brace(boolean nose,int side,float down) {
        return brace(nose,side,down,0);
    }
    public static Vector3f[] brace(boolean nose,int side,float down,float compression) {
        Vector3f a=braceAnchor(nose,side),b=leg(nose,side,down).transformPosition(braceAttachment(nose,side).add(0,compression,0));
        float dy=b.y-a.y,dz=b.z-a.z,d=(float)Math.hypot(dy,dz),length=nose?.80f:.70f;
        float height=(float)Math.sqrt(Math.max(0,length*length-d*d*.25f));
        float sign=nose?-1:1;
        Vector3f knee=new Vector3f(a).add(b).mul(.5f).add(0,sign*dz/d*height,-sign*dy/d*height);
        return new Vector3f[]{a,knee,b};
    }
    public static Matrix4f braceTransform(boolean nose,int side,boolean lower,float down) {
        return braceTransform(nose,side,lower,down,0);
    }
    public static Matrix4f braceTransform(boolean nose,int side,boolean lower,float down,float compression) {
        Vector3f[] rest=brace(nose,side,1),pose=brace(nose,side,down,compression);
        return linkTransform(rest,pose,lower);
    }
    private static Matrix4f linkTransform(Vector3f[] rest,Vector3f[] pose,boolean lower) {
        int i=lower?1:0;
        Vector3f from=new Vector3f(rest[i+1]).sub(rest[i]),to=new Vector3f(pose[i+1]).sub(pose[i]);
        Quaternionf turn=new Quaternionf().rotationTo(from,to);
        return new Matrix4f().translation(pose[i]).rotate(turn).translate(-rest[i].x,-rest[i].y,-rest[i].z);
    }
    public static Matrix4f part(String name,float down) {
        return part(name,down,0,0,0);
    }
    public static Vector3f wheelCenter(boolean nose,int side) {
        return nose?new Vector3f(0,-1.89f,5.25f):new Vector3f(side*1.37f,-1.79f,-1.21f);
    }
    public static Vector3f[] torque(boolean nose,int side,float compression) {
        float x=nose?0:side*1.15f,z=nose?5.25f:-1.21f;
        Vector3f a=new Vector3f(x,nose?-1.20f:-1.18f,nose?z-.1f:z),b=new Vector3f(x,(nose?-1.74f:-1.63f)+compression,z);
        float length=nose?.30f:.27f,d=a.distance(b),height=(float)Math.sqrt(length*length-d*d*.25f);
        float sign=nose?-1:1;
        return new Vector3f[]{a,new Vector3f(a).add(b).mul(.5f).add(0,sign*(b.z-a.z)/d*height,-sign*(b.y-a.y)/d*height),b};
    }
    public static Matrix4f part(String name,float down,float steering,float compression,float turns) {
        int side=name.contains("starboard")?-1:1;
        boolean nose=name.contains("nose");float gate=AircraftMechanics.downGate(down);
        compression*=gate;steering*=gate;
        if(name.startsWith("gear_brace_"))return braceTransform(nose,side,name.endsWith("lower"),down,compression);
        if(name.startsWith("gear_torque_"))return leg(nose,side,down).mul(linkTransform(torque(nose,side,0),torque(nose,side,compression),name.endsWith("lower")));
        if(name.startsWith("gear_wheel_")||name.startsWith("gear_axle_")) {
            Matrix4f result=nose?leg(true,side,down):wheel(side,down);
            result.translate(0,compression,0);Vector3f center=wheelCenter(nose,side);
            result.translate(center);if(nose)result.rotateY(steering);
            if(name.startsWith("gear_wheel_"))result.rotateX((float)((turns-Math.floor(turns))*Math.PI*2));
            return result.translate(-center.x,-center.y,-center.z);
        }
        if(name.startsWith("gear_lower_"))return leg(nose,side,down).translate(0,compression,0);
        return leg(nose,side,down);
    }
}
