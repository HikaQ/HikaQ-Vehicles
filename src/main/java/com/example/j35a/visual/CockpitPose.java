package com.example.j35a.visual;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Rigid control hardware and fixed-length pilot arms. All values are visual calibration. */
public final class CockpitPose {
    private static final JsonObject RIG=load();
    public record Arm(Vector3f shoulder,Vector3f elbow,Vector3f wrist) { }
    private final Map<String,Matrix4f> transforms=new HashMap<>();
    public final Arm port,starboard;
    public CockpitPose(Vector3fc axes,float power) { this(axes,power,true); }
    /** A player skin has its own skeleton. Only the legacy seated mesh uses the auxiliary arm bones. */
    public CockpitPose(Vector3fc axes,float power,boolean legacyArms) {
        var stick=control(false,axes,power);
        var throttle=control(true,axes,power);
        transforms.put("cockpit_stick",stick);transforms.put("cockpit_throttle",throttle);
        port=legacyArms?bind("port",throttle):null;
        starboard=legacyArms?bind("starboard",stick):null;
    }
    private static Matrix4f control(boolean left,Vector3fc axes,float power) {
        if(left)return rotation("throttle_pivot",new Quaternionf().rotationX((clamp(power,0,1)*2-1)*scalar("throttle_angle")));
        return rotation("stick_pivot",new Quaternionf().rotationXYZ(clamp(axes.x(),-1,1)*scalar("stick_angle"),0,
                clamp(axes.y(),-1,1)*scalar("stick_angle")));
    }
    /** Same contact point as the player renderer, without building a second skeleton. */
    public static Vector3f grip(boolean left,Vector3fc axes,float power) {
        return control(left,axes,power).transformPosition(point(left?"throttle_grip":"stick_grip"));
    }
    private Arm bind(String side,Matrix4f control) {
        var shoulder=point("shoulder_"+side);var wrist=point("wrist_"+side);
        var rest=solve(shoulder,wrist);var current=solve(shoulder,control.transformPosition(new Vector3f(wrist)));
        transforms.put("pilot_upper_"+side,bone(rest.shoulder,rest.elbow,current.shoulder,current.elbow));
        transforms.put("pilot_forearm_"+side,bone(rest.elbow,rest.wrist,current.elbow,current.wrist));
        transforms.put("pilot_hand_"+side,control);
        return current;
    }
    public Matrix4f transform(String group){return transforms.get(group);}
    public static Arm solve(Vector3fc start,Vector3fc end) {
        Vector3f shoulder=new Vector3f(start),wrist=new Vector3f(end),axis=new Vector3f(end).sub(start);
        float length=axis.length(),upper=scalar("upper_arm"),lower=scalar("forearm");
        // Never silently stretch a limb to mask an invalid rig.
        if(!Float.isFinite(length)||length<.0001f||length>=upper+lower||length<=Math.abs(upper-lower))
            throw new IllegalArgumentException("Unreachable cockpit grip: "+length);
        axis.div(length);
        Vector3f pole=point("elbow_pole");pole.fma(-pole.dot(axis),axis).normalize();
        float along=(upper*upper-lower*lower+length*length)/(2*length);
        float height=(float)Math.sqrt(Math.max(0,upper*upper-along*along));
        return new Arm(shoulder,new Vector3f(shoulder).fma(along,axis).fma(height,pole),wrist);
    }
    private static Matrix4f bone(Vector3f a,Vector3f b,Vector3f c,Vector3f d) {
        Quaternionf q=new Quaternionf().rotationTo(new Vector3f(b).sub(a).normalize(),new Vector3f(d).sub(c).normalize());
        return new Matrix4f().translation(c).rotate(q).translate(-a.x,-a.y,-a.z);
    }
    private static Matrix4f rotation(String pivot,Quaternionf q) {
        Vector3f p=point(pivot);return new Matrix4f().translation(p).rotate(q).translate(-p.x,-p.y,-p.z);
    }
    public static Vector3f point(String key) {
        var a=RIG.getAsJsonArray(key);return new Vector3f(a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat());
    }
    public static float scalar(String key){return RIG.get(key).getAsFloat();}
    public static float clamp(float v,float lo,float hi){return Float.isFinite(v)?Math.max(lo,Math.min(hi,v)):lo;}
    private static JsonObject load() {
        try(var stream=CockpitPose.class.getResourceAsStream("/assets/j35a/models/entity/j35a_cockpit.json")) {
            if(stream==null)throw new IllegalStateException("Missing cockpit rig");
            return JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
        } catch(Exception ex){throw new IllegalStateException("Invalid cockpit rig",ex);}
    }
}
