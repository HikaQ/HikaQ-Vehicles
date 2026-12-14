package com.example.j35a.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/** Fixed-pitch numerals drawn with the panel geometry. Narrow bitmap digits
 * lose entire strokes at wide FOVs. Build the outlines only once. */
final class InstrumentDigits {
    private InstrumentDigits() {}

    // A 16 x 20 cell with a four unit gutter. Each path follows the stroke
    // centre. The outside and inside edges share a mitre at every corner.
    private static final float[][][] GLYPHS = {
            {path(5,1.5f, 11,1.5f, 14,4.5f, 14,15.5f, 11,18.5f, 5,18.5f, 2,15.5f, 2,4.5f, 5,1.5f)},
            {path(3,5, 8,1.5f, 9,1.5f, 9,18.5f), path(3,18.5f, 14,18.5f)},
            {path(2,6, 2,4, 4.5f,1.5f, 11.5f,1.5f, 14,4, 14,7, 2,16, 2,18.5f, 15,18.5f)},
            {path(2,1.5f, 14,1.5f, 14,3, 7.5f,9, 11.5f,9, 14,11.5f, 14,16, 11.5f,18.5f, 4.5f,18.5f, 2,16, 2,14.5f)},
            {path(11,20, 11,1.5f, 10,1.5f, 1.5f,12.5f, 1.5f,14, 16,14)},
            {path(14.5f,1.5f, 2.5f,1.5f, 2.5f,9, 11.5f,9, 14,11.5f, 14,16, 11.5f,18.5f, 4.5f,18.5f, 2,16, 2,14.5f)},
            {path(13.5f,4, 11,1.5f, 5,1.5f, 2,4.5f, 2,16, 4.5f,18.5f, 11.5f,18.5f, 14,16, 14,11.5f, 11.5f,9, 5,9, 2,11)},
            {path(1,1.5f, 14,1.5f, 14,3, 5.5f,19.5f)},
            {path(4.5f,1.5f, 11.5f,1.5f, 14,4, 14,7.5f, 11.5f,10, 4.5f,10, 2,7.5f, 2,4, 4.5f,1.5f),
                    path(4.5f,10, 2,12.5f, 2,16, 4.5f,18.5f, 11.5f,18.5f, 14,16, 14,12.5f, 11.5f,10)},
            {path(2.5f,16, 5,18.5f, 11,18.5f, 14,15.5f, 14,4, 11.5f,1.5f, 4.5f,1.5f, 2,4, 2,8.5f, 4.5f,11, 11,11, 14,9)},
            {path(2,10, 14,10)},
            {path(1,10, 15,10), path(8,3, 8,17)}
    };
    private static final float[][][] HUD_INK=expand(.22f);
    private static final float[][][] HUD_BORDER=expand(.85f);

    // Offset the two sides of each stroke together so the HUD outline
    // follows the same corners at all sizes without drawing shifted text.
    private static float[][][] expand(float extra) {
        float[][][] result=new float[GLYPHS.length][][];
        for(int g=0;g<GLYPHS.length;g++) {
            result[g]=new float[GLYPHS[g].length][];
            for(int j=0;j<GLYPHS[g].length;j++) {
                float[] base=GLYPHS[g][j], out=base.clone();
                for(int k=0;k<out.length;k+=4) {
                    float dx=(base[k]-base[k+2])*extra, dy=(base[k+1]-base[k+3])*extra;
                    out[k]+=dx; out[k+1]+=dy;
                    out[k+2]-=dx; out[k+3]-=dy;
                }
                result[g][j]=out;
            }
        }
        return result;
    }

    private static float[] path(float... xy) {
        int end=xy.length-2;
        boolean loop=xy[0]==xy[end] && xy[1]==xy[end+1];
        float[] edges=new float[xy.length*2];
        for(int i=0;i<=end;i+=2) {
            int prev=i>0 ? i-2 : loop ? end-2 : 0;
            int next=i<end ? i+2 : loop ? 2 : end;
            float ax=xy[i]-xy[prev], ay=xy[i+1]-xy[prev+1];
            float bx=xy[next]-xy[i], by=xy[next+1]-xy[i+1];
            float la=(float)Math.hypot(ax,ay), lb=(float)Math.hypot(bx,by);
            if(la>0) { ax/=la; ay/=la; }
            if(lb>0) { bx/=lb; by/=lb; }
            float k=1.35f/(1+ax*bx+ay*by);
            float dx=-(ay+by)*k, dy=(ax+bx)*k;
            edges[i*2]=xy[i]+dx; edges[i*2+1]=xy[i+1]+dy;
            edges[i*2+2]=xy[i]-dx; edges[i*2+3]=xy[i+1]-dy;
        }
        return edges;
    }

    static void draw(PoseStack p, MultiBufferSource buffers, String value, float x, float y,
                     float maxWidth, float height, int color) {
        float sy=height/20, sx=Math.min(sy,maxWidth/(20*value.length()-4));
        strokes(p,buffers,GLYPHS,value,x,y,.3f,sx,sy,color);
    }

    static void hud(PoseStack p, MultiBufferSource buffers, String value, float cx, float y, int color, int edge) {
        int cells=20*value.length()-4;
        float sx=Math.min(.76f,53f/cells), x=cx-cells*sx*.5f;
        strokes(p,buffers,HUD_BORDER,value,x,y,.1f,sx,.8f,edge);
        strokes(p,buffers,HUD_INK,value,x,y,.4f,sx,.8f,color);
    }

    private static void strokes(PoseStack p, MultiBufferSource buffers, float[][][] glyphs, String value,
                                float x, float y, float z, float sx, float sy, int color) {
        var out=buffers.getBuffer(RenderType.debugQuads());
        var m=p.last().pose();
        for(int n=0;n<value.length();n++,x+=20*sx) {
            char c=value.charAt(n);
            for(float[] edges:glyphs[c=='-' ? 10 : c=='+' ? 11 : c-'0']) {
                for(int i=4;i<edges.length;i+=4) {
                    out.addVertex(m,x+sx*edges[i-4],y+sy*edges[i-3],z).setColor(color);
                    out.addVertex(m,x+sx*edges[i-2],y+sy*edges[i-1],z).setColor(color);
                    out.addVertex(m,x+sx*edges[i+2],y+sy*edges[i+3],z).setColor(color);
                    out.addVertex(m,x+sx*edges[i],y+sy*edges[i+1],z).setColor(color);
                }
            }
        }
    }
}
