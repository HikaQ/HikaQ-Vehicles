#version 150
uniform vec4 RainParams; // seconds, exposure to rain, speed, aircraft seed
uniform vec2 ViewParams; // pilot view, sky brightness
in vec2 uv;
out vec4 fragColor;

vec3 noise3(vec2 cell) {
    vec3 p = fract(vec3(cell.xyx + RainParams.w * 19.0) * vec3(.1031,.11369,.13787));
    p += dot(p,p.yzx+27.63);
    return fract((p.xxy+p.yxx)*p.zyx);
}

// Return premultiplied luminance and coverage, with a dark rim, a reflected
// horizon and a small sky highlight. No scene colour or depth texture needed.
vec2 lens(vec2 q, float blur, float strength) {
    float r=length(q);
    float cover=1.0-smoothstep(.90-blur,1.0+blur,r);
    float arc=1.0-smoothstep(.06,.46+blur,length(q-vec2(-.24,.47)));
    float sheen=smoothstep(.12,.85,-q.y)*(1.0-smoothstep(.72,.99,r));
    float rim=smoothstep(.48,.95,r);
    float light=clamp(.105+.88*arc+.77*sheen-.08*rim,0.,1.);
    float a=cover*strength*(.19+.36*rim+.66*arc+.34*sheen)/(1.+blur*.62);
    return vec2(light*a,a);
}

vec2 beads(vec2 p, float time, float px, float scale) {
    vec2 grid=p*scale;
    vec3 n=noise3(floor(grid));
    vec2 delta=fract(grid)-.5-(n.xy-.5)*.66;
    float life=fract(time*(.25+.125*floor(n.z*3.))+n.y*11.);
    float fade=smoothstep(0.,.11,life)*(1.-smoothstep(.67,1.,life));
    float radius=mix(.046,.151,n.z*n.z)*(.72+.28*life);
    return lens(delta/radius,px*scale/radius*.58,fade);
}

vec2 runoff(vec2 p, float time, float px, float air) {
    // Each cell contains an entire slide. Keep the phase independent of speed
    // so changing throttle cannot skip forward in the animation.
    vec2 grid=p*3.6;
    vec3 n=noise3(floor(grid)+7.6);
    vec2 local=fract(grid)-.5-(n.xy-.5)*.20;
    float cycle=fract(time*(.25+.125*floor(n.x*4.))+n.z*7.);
    float fade=smoothstep(0.,.09,cycle)*(1.-smoothstep(.72,1.,cycle));
    float k=smoothstep(.18,.84,cycle);
    float side=sign(floor(grid.x)+.5);
    vec2 dir=normalize(vec2(side*(1.-.70*air),.13+.37*(n.z-.5)+1.36*air));
    float span=.49+.17*air;
    float along=dot(local,dir);
    float x=dot(local,vec2(-dir.y,dir.x))+.009*sin(24.*along+n.y*20.);
    float y=along-span*(k-.5);
    float radius=(.024+.028*n.y)*(1.-.26*ViewParams.x);
    float aa=px*3.6;
    vec2 head=lens(vec2(x,y/(1.17+.56*air))/radius,aa/radius*.58,fade);
    float path=smoothstep(-span*.5,-span*.5+.13,along)*(1.-smoothstep(-.05,0.,y));
    float tail=(1.-smoothstep(.012,.32+.23*air,-y))*path;
    float width=radius*(.16+.22*tail);
    float line=(1.-smoothstep(width*.4,width+aa,abs(x)))*tail*fade*.45/(1.+aa*12.);
    float shine=smoothstep(-width,width,x);
    return head+vec2(.24+.74*shine,1.)*line*(1.-head.y);
}

void main() {
    vec2 p=(uv-vec2(.5,0.))*vec2(1.85,2.78);
    float px=max(.00015,length(fwidth(p))*.7);
    float air=smoothstep(.05,1.65,RainParams.z);
    vec2 drops=runoff(p,RainParams.x,px,air);
    drops+=beads(p,RainParams.x,px,15.)*(1.-drops.y)*(.89-.42*air);
    drops+=beads(p+1.13,RainParams.x,px,31.)*(1.-drops.y)*(.56-.33*air);
    float centre=1.-smoothstep(.03,.32,abs(uv.x-.5));
    float view=1.-ViewParams.x*(.19+.53*centre);
    float border=smoothstep(0.,.035,min(uv.x,1.-uv.x))*smoothstep(.015,.22,uv.y);
    float alpha=drops.y*RainParams.y*view*border*(1.-smoothstep(.009,.026,px));
    if(alpha<.004)discard;
    vec3 colour=vec3(.85,.94,1.)*(drops.x/drops.y)*ViewParams.y;
    fragColor=vec4(colour,alpha);
}
