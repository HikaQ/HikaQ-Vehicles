#version 150
uniform sampler2D Sampler0; // local colour copy
uniform sampler2D Sampler1; // matching depth, never attached to the draw target
uniform mat4 ClipToLocal;
uniform vec4 Screen;       // full resolution and copy origin
uniform vec2 Region;
uniform vec3 Eye;
uniform vec4 Outlets;      // mid-point and half spacing in model coordinates
uniform vec4 Flow;         // clock, length, maximum offset in pixels, seed
out vec4 fragColor;

vec3 unproject(vec2 pixel, float depth) {
    vec4 p=ClipToLocal*vec4(pixel/Screen.xy*2.-1.,depth*2.-1.,1.);
    return p.xyz/p.w;
}

// Periodic, smoothly interpolated vector noise. Each octave scrolls an
// integer number of tiles in 64 seconds, so the clock can wrap without a cut.
vec2 random2(vec2 cell) {
    vec3 p=fract(mod(cell.xyx,128.)*vec3(.1031,.11369,.13787));
    p+=dot(p,p.yzx+27.63);
    return fract((p.xx+p.yz)*p.zy)*2.-1.;
}
vec2 eddy(vec2 p) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(random2(i),random2(i+vec2(1,0)),f.x),
               mix(random2(i+vec2(0,1)),random2(i+vec2(1)),f.x),f.y);
}

// Closest point in an elongated, slightly rising volume, evaluated in
// model space. This stays well conditioned looking directly along a stream.
vec4 stream(vec3 d, float side, float limit) {
    vec3 origin=Outlets.xyz+vec3(side*Outlets.w,0.,0.);
    vec3 centre=origin+vec3(0.,.12,-.48*Flow.y);
    vec3 scale=vec3(1.,1.,1.34/Flow.y);
    vec3 axis=d*scale;
    float t=-dot((Eye-centre)*scale,axis)/dot(axis,axis);
    if(t<.4 || t>=limit)return vec4(0.);
    vec3 q=Eye+d*t-origin;
    float u=-q.z/Flow.y;
    if(u<=0. || u>=1.)return vec4(0.);
    q.y-=.36*u*u;
    float width=.43+.70*u;
    float falloff=1.-smoothstep(.06,1.,dot(q.xy,q.xy)/(width*width));
    float fade=smoothstep(0.,.12,u)*(1.-smoothstep(.38,1.,u));
    float weight=falloff*fade*smoothstep(0.,.38,limit-t)*smoothstep(.4,2.8,t);
    weight*=1.-.48*smoothstep(.64,1.,abs(d.z));
    if(weight<.001)return vec4(0.);
    // The pattern follows each nozzle as the model turns. For a rear view
    // blend in lateral coordinates instead of stretching a one-dimensional strip.
    vec2 p=vec2(-q.z+.79*q.x,q.y-.27*q.x);
    p+=vec2(30.*Flow.w,side*24.+11.*Flow.w);
    vec2 a=eddy(p*vec2(3.4,7.3)-Flow.x*vec2(6.,2.));
    vec2 b=eddy(p*vec2(8.7,16.2)+a*.45-Flow.x*vec2(14.,4.));
    return vec4((a*.59+b*.41)*weight,weight,t);
}

// Preserve the model when seen from behind and reject objects in front of
// the refracting volume. Test the proposed source as well as the destination.
float distanceToScene(vec2 coord,float depth) {
    if(depth>=.999999)return 1e5;
    vec3 hit=unproject(Screen.zw+coord,depth);
    if(hit.z>Outlets.z-1.7 && hit.z<10. && abs(hit.x)<6.8 && hit.y> -2.15 && hit.y<4.2)
        return 0.;
    return length(hit-Eye);
}

void main() {
    vec2 here=gl_FragCoord.xy-Screen.zw;
    vec3 dir=normalize(unproject(gl_FragCoord.xy,.5)-Eye);
    float depth=texelFetch(Sampler1,ivec2(here),0).r;
    float limit=distanceToScene(here,depth);
    if(limit<=.12)discard;
    vec4 a=stream(dir,1.,limit),b=stream(dir,-1.,limit);
    vec2 delta=(a.xy+b.xy)*Flow.z/max(1.,a.z+b.z);
    if(dot(delta,delta)<.001)discard;
    vec2 at=here+delta;
    if(any(lessThan(at,vec2(.5))) || any(greaterThanEqual(at,Region-.5)))discard;
    // Bilinear colour reads touch four texels. Guard the nearest occluder.
    ivec2 lo=ivec2(floor(at-.5));
    float nearest=min(min(texelFetch(Sampler1,lo,0).r,texelFetch(Sampler1,lo+ivec2(1,0),0).r),
                      min(texelFetch(Sampler1,lo+ivec2(0,1),0).r,texelFetch(Sampler1,lo+ivec2(1,1),0).r));
    float source=distanceToScene(at,nearest);
    if(source<=max(a.w,b.w))discard;
    fragColor=texture(Sampler0,at/vec2(textureSize(Sampler0,0)));
}
