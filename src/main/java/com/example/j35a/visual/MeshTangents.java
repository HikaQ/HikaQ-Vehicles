package com.example.j35a.visual;

/** Load-time tangent frames for independent triangles, retaining each corner's normal. */
public final class MeshTangents {
    private MeshTangents() { }
    public static float[] build(float[] vertices) {
        if (vertices.length % 24 != 0) throw new IllegalArgumentException("Expected triangles of xyz/uv/normal");
        float[] result = new float[vertices.length / 2];
        for (int f = 0; f < vertices.length; f += 24) {
            double ex=vertices[f+8]-vertices[f], ey=vertices[f+9]-vertices[f+1], ez=vertices[f+10]-vertices[f+2];
            double fx=vertices[f+16]-vertices[f], fy=vertices[f+17]-vertices[f+1], fz=vertices[f+18]-vertices[f+2];
            double du=vertices[f+11]-vertices[f+3], dv=vertices[f+12]-vertices[f+4];
            double eu=vertices[f+19]-vertices[f+3], ev=vertices[f+20]-vertices[f+4];
            double determinant=du*ev-eu*dv;
            double tx=0,ty=0,tz=0,bx=0,by=0,bz=0;
            if (Math.abs(determinant)>1e-12) {
                tx=(ex*ev-fx*dv)/determinant;ty=(ey*ev-fy*dv)/determinant;tz=(ez*ev-fz*dv)/determinant;
                bx=(fx*du-ex*eu)/determinant;by=(fy*du-ey*eu)/determinant;bz=(fz*du-ez*eu)/determinant;
            }
            for (int c=0;c<3;c++) {
                int v=f+c*8,o=v/2;
                double nx=vertices[v+5],ny=vertices[v+6],nz=vertices[v+7];
                double dot=tx*nx+ty*ny+tz*nz,x=tx-dot*nx,y=ty-dot*ny,z=tz-dot*nz;
                double length=Math.sqrt(x*x+y*y+z*z);
                if (length<1e-10) {
                    // A flat-color/degenerate UV still needs a finite orthogonal basis.
                    if (Math.abs(nx)<.9) { x=0;y=nz;z=-ny; } else { x=-nz;y=0;z=nx; }
                    length=Math.sqrt(x*x+y*y+z*z);
                    if (length<1e-10) { x=1;y=z=0;length=1; }
                }
                x/=length;y/=length;z/=length;
                result[o]=(float)x;result[o+1]=(float)y;result[o+2]=(float)z;
                result[o+3]=(ny*z-nz*y)*bx+(nz*x-nx*z)*by+(nx*y-ny*x)*bz<0?-1:1;
            }
        }
        return result;
    }
}
