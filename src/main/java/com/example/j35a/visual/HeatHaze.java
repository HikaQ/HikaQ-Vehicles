package com.example.j35a.visual;

import org.joml.Matrix4fc;
import org.joml.Vector4f;
import static com.example.j35a.visual.FlightEffectEnvelope.smooth;

/** The exhaust's optical distortion is independent of the flame and its red glow. */
public final class HeatHaze {
    private HeatHaze() {}

    public static float step(float previous, int throttle, boolean burner, boolean parked) {
        if (parked) return 0;
        float target = throttle <= 0 ? 0 : (float)(.15 + .50*smooth(throttle/100.) +
                (burner ? .35*smooth((throttle-70)/30.) : 0));
        return FlightEffectEnvelope.approach(previous,target,.21f,.13f);
    }

    public static float gain(float heat, double distance, boolean filming) {
        if (!(heat > .012f) || !Double.isFinite(heat+distance)) return 0;
        return (float)(Math.min(1,heat)*(filming ? 1 : .64)*smooth((distance-.45)/1.4)
                *(1-smooth((distance-35)/40)));
    }

    /** The shader's two advected noise layers repeat every 64 seconds. */
    public static float seconds(double tick) {
        return (float)((tick-1280*Math.floor(tick/1280))/20);
    }

    public static float length(float heat) { return 2.4f + 5.2f*heat; }

    public record Region(int x, int y, int width, int height) {}

    /** Bound both volumes in framebuffer pixels. All eight corners use the actual
     * camera projection, including custom replay FOV and off-centre projections. */
    public static Region project(Matrix4fc clip, int width, int height, float x, float y, float z,
                                 float halfTrack, float length, int border) {
        if (width < 1 || height < 1 || border < 0) return null;
        float left=1, bottom=1, right=-1, top=-1;
        var corners=new Vector4f[8];
        int inside=0;
        for (int i=0;i<8;i++) {
            var p=corners[i]=new Vector4f(x+((i&1)==0?-1:1)*(halfTrack+1.25f), y+((i&2)==0?-1.25f:1.65f),
                    z-((i&4)==0?0:length),1).mul(clip);
            if (!p.isFinite()) return null;
            if (p.z < -p.w || p.w<=0) continue;
            inside|=1<<i;
            float u=p.x/p.w,v=p.y/p.w;
            left=Math.min(left,u); right=Math.max(right,u);
            bottom=Math.min(bottom,v); top=Math.max(top,v);
        }
        if (inside==0) return null;
        // A chase camera can cut through the back of the volume. Include the
        // near-plane intersections instead of losing the entire effect on that frame.
        if (inside!=255) for (int i=0;i<8;i++) {
            if ((inside & 1<<i)==0) continue;
            Vector4f a=corners[i];
            for (int bit=1;bit<=4;bit<<=1) {
                if ((inside & 1<<(i^bit))!=0) continue;
                Vector4f b=corners[i^bit];
                float t=(a.z+a.w)/((a.z+a.w)-(b.z+b.w));
                float w=a.w+(b.w-a.w)*t;
                if (w<=0) continue;
                float u=(a.x+(b.x-a.x)*t)/w, v=(a.y+(b.y-a.y)*t)/w;
                left=Math.min(left,u); right=Math.max(right,u);
                bottom=Math.min(bottom,v); top=Math.max(top,v);
            }
        }
        left=Math.max(-1,left); bottom=Math.max(-1,bottom);
        right=Math.min(1,right); top=Math.min(1,top);
        if (right<=left || top<=bottom) return null;
        int a=Math.max(0,(int)Math.floor((left+1)*.5*width)-border);
        int b=Math.max(0,(int)Math.floor((bottom+1)*.5*height)-border);
        int c=Math.min(width,(int)Math.ceil((right+1)*.5*width)+border);
        int d=Math.min(height,(int)Math.ceil((top+1)*.5*height)+border);
        return c>a && d>b ? new Region(a,b,c-a,d-b) : null;
    }
}
