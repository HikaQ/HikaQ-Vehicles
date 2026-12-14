package com.example.j35a.visual;

/** Continuous radial opening, with a fixed root and analytic inverse-transpose normals. */
public final class NozzleDeformation {
    private NozzleDeformation(){ }
    public static void apply(float[] source,float[] sourceTangents,float[] target,float[] tangents,
                             float centerX,float rootZ,float tipZ,float opening) {
        float amount=-.18f+.24f*Math.max(0,Math.min(1,opening)),length=tipZ-rootZ;
        for(int i=0;i<source.length;i+=8) {
            float x=source[i]-centerX,y=source[i+1],z=source[i+2];
            float raw=(z-rootZ)/length,t=Math.max(0,Math.min(1,raw));
            float scale=1+amount*t*t*(3-2*t),slope=raw>0&&raw<1?amount*6*t*(1-t)/length:0;
            target[i]=centerX+x*scale;target[i+1]=y*scale;target[i+2]=z;
            target[i+3]=source[i+3];target[i+4]=source[i+4];
            float nx=source[i+5]/scale,ny=source[i+6]/scale,nz=source[i+7]-slope*(x*source[i+5]+y*source[i+6])/scale;
            float n=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);nx/=n;ny/=n;nz/=n;
            target[i+5]=nx;target[i+6]=ny;target[i+7]=nz;
            int j=i/2;float tx=scale*sourceTangents[j]+x*slope*sourceTangents[j+2];
            float ty=scale*sourceTangents[j+1]+y*slope*sourceTangents[j+2],tz=sourceTangents[j+2];
            float dot=tx*nx+ty*ny+tz*nz;tx-=dot*nx;ty-=dot*ny;tz-=dot*nz;
            float norm=(float)Math.sqrt(tx*tx+ty*ty+tz*tz);
            tangents[j]=tx/norm;tangents[j+1]=ty/norm;tangents[j+2]=tz/norm;tangents[j+3]=sourceTangents[j+3];
        }
    }
}
