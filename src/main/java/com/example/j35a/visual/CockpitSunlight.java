package com.example.j35a.visual;

import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Instantaneous illumination in the model frame. Never integrate between replay ticks. */
public record CockpitSunlight(float x, float y, float z, float direct, float warmth, int tint) {
    public static CockpitSunlight at(Quaternionfc attitude, float angle, float rain, float skyAccess) {
        float elevation=(float)Math.cos(angle);
        var sun=attitude.transformInverse(new Vector3f(-(float)Math.sin(angle),elevation,0));
        float clear=(1-clamp(rain))*clamp(skyAccess);
        float day=smooth((elevation+.035f)/.255f);
        // Low-angle light can enter from the side. The fuselage masks it in a roll.
        float window=smooth((sun.y+.115f)/.52f);
        float direct=clear*day*window;
        float warmth=smooth((.81f-elevation)/.57f)*clear*day;
        int tint=0xff0000 | Math.round(241-73*warmth)<<8 | Math.round(219-116*warmth);
        return new CockpitSunlight(sun.x,sun.y,sun.z,direct,warmth,tint);
    }

    /** Soft band crossing the brow and the sloped console as the sky moves. */
    public float exposure(float u, float v) {
        float d=u-.72f*x+v*(.17f+.24f*x)-.14f*z;
        float beam=smooth(1-Math.abs(d)*1.64f);
        float falloff=clamp(.80f+x*u*.33f+.1f*y);
        return direct*falloff*(.18f+.82f*beam);
    }

    /** A small amount of reflected light is baked into the background only. */
    public float reflection(float u, float v, float eyeX, float eyeY) {
        float band=exposure(-u-.67f*eyeX,v);
        return (.14f+.86f*smooth(.66f-.42f*v+.27f*eyeY))*band;
    }

    /** Project a short, diffuse footprint onto the deck, staying inside the armrest. */
    public float shadowX(Vector3fc grip, int side) {
        float dx=grip.x()-x*.046f*direct;
        return side*Math.max(.294f,Math.min(.383f,side*dx));
    }

    public float shadowZ(Vector3fc grip) {
        return Math.max(4.58f,Math.min(4.846f,grip.z()-.05f*z*direct));
    }

    public float contact(Vector3fc grip) {
        return (.24f+.20f*direct)*(1-.30f*smooth((grip.y()-.63f)/.14f));
    }

    private static float clamp(float x) {return Math.min(1,Math.max(0,x));}
    private static float smooth(float x) {float t=clamp(x);return t*t*(3-2*t);}
}
