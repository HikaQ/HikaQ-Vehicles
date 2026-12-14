package com.example.j35a.visual;

/** Game display colours. Derive them from the world clock even when a replay jumps. */
public record CockpitLighting(int background, int header, int grid, int track,
                              int sky, int earth, int text, int secondary,
                              int cyan, int mint, int amber, int hud) {
    private static final CockpitLighting DAY = new CockpitLighting(
            0xff0b141c, 0xff11232d, 0xff315460, 0xff263e48,
            0xff255b74, 0xff514137, 0xfff1fdfd, 0xffb4d5df,
            0xfff1fdfd, 0xff9cffc7, 0xffffbd70, 0xffa1ffd0);
    private static final CockpitLighting NIGHT = new CockpitLighting(
            0xff020c11, 0xff09191e, 0xff1d424b, 0xff15303a,
            0xff123b50, 0xff302725, 0xffa1dfed, 0xff84b8c5,
            0xffa1dfed, 0xff6de8bf, 0xffedac64, 0xff74f2bd);

    public static CockpitLighting at(float night) {
        if (!(night > 0)) return DAY;
        if (night >= 1) return NIGHT;
        return new CockpitLighting(mix(DAY.background,NIGHT.background,night), mix(DAY.header,NIGHT.header,night),
                mix(DAY.grid,NIGHT.grid,night), mix(DAY.track,NIGHT.track,night),
                mix(DAY.sky,NIGHT.sky,night), mix(DAY.earth,NIGHT.earth,night),
                mix(DAY.text,NIGHT.text,night), mix(DAY.secondary,NIGHT.secondary,night),
                mix(DAY.cyan,NIGHT.cyan,night), mix(DAY.mint,NIGHT.mint,night),
                mix(DAY.amber,NIGHT.amber,night), mix(DAY.hud,NIGHT.hud,night));
    }

    public CockpitLighting scale(float gain) {
        if(gain==1) return this;
        return new CockpitLighting(scale(background,gain),scale(header,gain),scale(grid,gain),
                scale(track,gain),scale(sky,gain),scale(earth,gain),scale(text,gain),scale(secondary,gain),
                scale(cyan,gain),scale(mint,gain),scale(amber,gain),scale(hud,gain));
    }
    private static int scale(int rgb,float gain) {
        int out=rgb&0xff000000;
        for(int i=0;i<24;i+=8) out|=Math.clamp(Math.round(((rgb>>i)&255)*gain),0,255)<<i;
        return out;
    }

    static int mix(int a, int b, float t) {
        int value=0xff000000;
        for(int shift=0;shift<=16;shift+=8) {
            int from=(a>>shift)&255, to=(b>>shift)&255;
            value |= Math.round(from+(to-from)*t)<<shift;
        }
        return value;
    }

    /** No floating points of light in long shots. Distance is measured from the dash. */
    public static float backlight(float night, float distanceSquared) {
        if (!(night>0 && distanceSquared>=0 && distanceSquared<64)) return 0;
        float t=Math.max(0,(distanceSquared-9)/55);
        return night*(1-t*t*(3-2*t));
    }

    /** Restrict the extra reflections to close cameras looking at the face of the glass. */
    public static float nearGlass(float distanceSquared, float normalDistance) {
        if (!(normalDistance>.01f && distanceSquared>=0 && distanceSquared<16)) return 0;
        return smooth((16-distanceSquared)/12)*smooth((normalDistance-.01f)/.12f);
    }

    private static float smooth(float x) {
        x=Math.max(0,Math.min(x,1));
        return x*x*(3-2*x);
    }

    public int underGlass(int tint) {
        return mix(background,tint,(tint>>>24)/255f);
    }

    public int panelFill(float u,float v,float eyeX,float eyeY,float night,float visibility,
                         CockpitSunlight sun) {
        int base=underGlass(coating(u,v,eyeX,eyeY,sun.x(),night,sun.warmth(),visibility));
        return mix(base,sun.tint(),.092f*visibility*sun.reflection(u,v,eyeX,eyeY));
    }

    /** Anti-glare coating. The two soft arcs suggest the bright canopy edges.
     * u and v run from -1 to 1, with positive v at the bottom of the screen.
     * There is no frame history, exposure accumulator or screen-space noise. */
    public static int coating(float u,float v,float viewX,float viewY,float sunX,
                              float night,float sunset,float visibility) {
        float x=u+.88f*viewX+.16f*sunX;
        float top=smooth(.58f-.48f*v+.27f*viewY);
        float arc=1-Math.abs(Math.abs(x)-.74f-.21f*v-.08f*v*v)*2.9f;
        float daylight=1-night;
        float sky=top*(.19f+.81f*smooth(arc))*(.8f-.20f*sunX*u);
        float edge=smooth((Math.abs(u)-.55f)*2.25f);
        float reflection=.012f+.079f*sky+.022f*edge+.015f*top;
        float strength=visibility*reflection*(.29f+.71f*daylight);
        int rgb=mix(0xff92c8ef,0xffffc99c,sunset);
        return (Math.round(255*strength)<<24)|(rgb&0xffffff);
    }
}
