package com.example.j35a.visual;

import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** A soft sky reflection for the two exterior panes, evaluated per shared corner.
 * Uses the current camera and world clock only, including on replay seeks. */
public final class CanopyFinish {
    // +Z points towards the nose. The front tip stays on the deck while the
    // entire assembly, including its inner bow and aft fairing, rotates up.
    public static final float HINGE_Y=.65f, HINGE_Z=6.64f, SWING=(float)Math.toRadians(30);

    private CanopyFinish() {}

    public static boolean movesWithLid(String group) {
        return group.equals("windscreen") || group.equals("canopy");
    }

    /** Ease both stops without changing the recorded linear travel or latch timing. */
    public static float angle(float opening) {
        return SWING*smooth(opening);
    }

    public static void shade(GlazingMesh mesh, int[] argb, Vector3fc camera, Quaternionfc attitude,
                             float opening, float sunAngle, float rain) {
        // Both panes use the inverse of the same hinge transform as the rim.
        float inverse=-angle(opening);
        var eye=new Vector3f(camera).sub(0,HINGE_Y,HINGE_Z).rotateX(inverse).add(0,HINGE_Y,HINGE_Z);
        var up=attitude.transformInverse(new Vector3f(0,1,0)).rotateX(inverse);
        float sunY=(float)Math.cos(sunAngle);
        var sun=attitude.transformInverse(new Vector3f(-(float)Math.sin(sunAngle),sunY,0)).rotateX(inverse);
        float daylight=smooth((sunY+.16f)*2.2f)*(1-.48f*rain);
        float night=LampFinish.night(sunAngle);
        float direct=daylight*(1-rain);
        // Sunset and sunrise use the same band, with direction supplied by
        // the reflected sun vector. Fade to the overcast finish in rain.
        float twilight=smooth((.66f-sunY)*2)*smooth((sunY+.28f)*3.45f)*(1-rain);
        // Use the same coating on both panes. Let the film go neutral under
        // overcast skies, keeping a much weaker blue reflection after sunset.
        float coating=daylight*(1-.82f*rain);
        float[] v=mesh.vertices;
        for(int n=0;n<v.length;n+=8) {
            float x=eye.x-v[n], y=eye.y-v[n+1], z=eye.z-v[n+2];
            float length=1f/(float)Math.sqrt(x*x+y*y+z*z+1.e-9f);
            x*=length; y*=length; z*=length;
            float nx=v[n+5], ny=v[n+6], nz=v[n+7];
            float view=nx*x+ny*y+nz*z;
            float grazing=1-Math.min(1,Math.abs(view));
            float rim=grazing*grazing*grazing;
            float rx=2*view*nx-x, ry=2*view*ny-y, rz=2*view*nz-z;
            float elevation=rx*up.x+ry*up.y+rz*up.z;
            float sky=smooth(.54f+elevation*.76f);
            // Broad lobes remain smooth on the existing triangle grid. The
            // inside of the far pane is quieter than the exposed surface.
            float outside=smooth(.5f+view*3);
            float haze=smooth(1-Math.abs(elevation-.15f)*2.6f);
            float solar=rx*sun.x+ry*sun.y+rz*sun.z;
            float glint=smooth((solar-.84f)*6.25f)*direct;
            float sheen=(.18f+.82f*outside)*daylight;
            float reflection=sheen*(.36f*sky+.45f*haze+.19f*rim);
            float highlight=outside*glint;
            float alpha=.14f+.018f*outside+.49f*rim+.046f*haze*sheen+.068f*highlight;
            // Keep the player's face visible through both panes. Only the
            // outward surface picks up the cool horizon and broad moon glint.
            float nightSky=night*outside*(1-.5f*rain)*(1-.78f*twilight);
            float moon=smooth((-solar-.80f)*5)*nightSky*(1-rain);
            float band=nightSky*(.24f*sky+.58f*haze+.18f*rim);
            alpha+=night*(.072f*haze*outside-.10f*rim)+.13f*moon;
            // Keep the low sun on the curved rim and horizon. The glass is
            // clearer when looking straight through it towards the occupant.
            float warm=twilight*outside;
            float facing=smooth((solar+.45f)*.8f);
            float edge=warm*(.18f+.82f*facing)*(.43f*haze+.57f*grazing);
            alpha+=.105f*edge-.047f*warm*(1-grazing);
            // A reflected horizon follows the world up vector as the aircraft banks.
            // Keep both lobes broad enough for the existing corner spacing, with
            // less contrast at normal incidence where the player's face is seen.
            float film=outside*(.30f+.70f*grazing)*(1-.72f*rain);
            float horizon=film*smooth(1-Math.abs(elevation-.045f)*4.9f)
                    *(.93f*daylight+.24f*night);
            float skyEdge=film*smooth(1-Math.abs(elevation-.39f)*3.8f)*daylight;
            // A small, bright centre sits inside the much softer solar halo.
            // Use the dot product directly, without an angle or a hard cutoff.
            float core=outside*direct*smooth((solar-.963f)*27f);
            float golden=horizon*twilight*(.4f+.6f*facing);
            alpha+=.142f*horizon+.048f*skyEdge+.143f*core;

            // Broad angle bands avoid a rainbow or a jump between adjacent
            // corners. Looking straight through the glass leaves the tint out.
            float veil=coating*outside*(.62f+.38f*sky);
            float gold=veil*smooth((grazing-.065f)*2.45f)*smooth((.81f-grazing)*3.1f);
            float violet=veil*smooth((grazing-.44f)*2.65f)*smooth((1.09f-grazing)*3);
            // Separate the moving silhouette from the fixed edge around the seal.
            float bevel=mesh.frameAt(n/8)*outside*(.35f+.65f*sky);
            float trim=bevel*(.73f*daylight+.34f*night+.25f*glint);
            float lip=rim*(.8f*daylight+.46f*night)*(1-.42f*rain);
            alpha+=.087f*gold+.074f*violet+.136f*trim;
            float red=25+132*reflection+77*highlight+75*band+80*moon+188*edge
                    +88*horizon+28*skyEdge+85*golden+128*core;
            float green=46+153*reflection+72*highlight+110*band+92*moon+95*edge
                    +117*horizon+47*skyEdge+19*golden+120*core;
            float blue=66+168*reflection+61*highlight+143*band+97*moon+25*edge-26*warm*reflection
                    +136*horizon+75*skyEdge-69*golden+114*core;
            int r=channel(red+105*gold+52*violet+83*trim+32*lip);
            int g=channel(green+43*gold+5*violet+107*trim+57*lip);
            int b=channel(blue-17*gold+66*violet+135*trim+74*lip);
            argb[n/8]=(channel(Math.clamp(alpha,.115f,.858f)*255)<<24)|(r<<16)|(g<<8)|b;
        }
    }

    private static int channel(float value) {return Math.min(255,(int)(value+.5f));}
    private static float smooth(float t) {
        t=Math.max(0,Math.min(1,t));
        return t*t*(3-2*t);
    }
}
