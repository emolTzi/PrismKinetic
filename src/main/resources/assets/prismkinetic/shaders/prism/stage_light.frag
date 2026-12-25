uniform sampler2D DiffuseSampler, SceneDepth;
uniform mat4 Unproject, CameraProjection;
uniform vec2 OutSize;
uniform float Count;
uniform vec4 Emitter0,Emitter1,Emitter2,Emitter3,Emitter4,Emitter5,Emitter6,Emitter7,Emitter8,Emitter9;
uniform vec4 Tint0,Tint1,Tint2,Tint3,Tint4,Tint5,Tint6,Tint7,Tint8,Tint9;
in vec2 uv;
out vec4 fragColor;

vec3 reconstruct(vec2 xy) {
    vec4 pos=Unproject*vec4(xy*2.-1.,2.*texture(SceneDepth,xy).r-1.,1.);
    return pos.xyz/pos.w;
}
// Short depth marches catch the bases of columns, feet and the crest of the deck.
// Fade near screen edges, where the native world light is the only reliable sample.
float shade(vec3 p,vec3 n,vec3 ray) {
    float block=0.;
    for(int k=1;k<=6;k++) {
        float f=float(k)/7.;
        vec3 point=p+n*.048+ray*(f*f*.79);
        vec4 clip=CameraProjection*vec4(point,1.);
        if(clip.w<=0.) break;
        vec2 coord=clip.xy/clip.w*.5+.5;
        vec2 edge=min(coord,1.-coord);
        if(min(edge.x,edge.y)<.001) break;
        float d=reconstruct(coord).z-point.z;
        float hit=smoothstep(.05,.14,d)*(1.-smoothstep(.27,1.45,d));
        block=max(block,hit*smoothstep(.004,.047,min(edge.x,edge.y)));
    }
    return 1.-.76*block;
}
void main() {
    vec3 base=texture(DiffuseSampler,uv).rgb;
    vec3 p=reconstruct(uv);
    vec3 geometric=cross(dFdx(p),dFdy(p));
    if(dot(geometric,geometric)<1e-17 || length(p)>57.) { fragColor=vec4(base,1.); return; }
    vec3 n=normalize(geometric),v=normalize(-p);
    if(dot(n,v)<0.) n=-n;
    vec4 positions[10]=vec4[10](Emitter0,Emitter1,Emitter2,Emitter3,Emitter4,Emitter5,Emitter6,Emitter7,Emitter8,Emitter9);
    vec4 colors[10]=vec4[10](Tint0,Tint1,Tint2,Tint3,Tint4,Tint5,Tint6,Tint7,Tint8,Tint9);
    vec3 diffuse=vec3(0.),glint=vec3(0.);
    for(int i=0;i<int(Count);i++) {
        vec3 r=positions[i].xyz-p;
        float d=length(r),radius=positions[i].w;
        if(d>=radius || d<.001) continue;
        vec3 l=r/d;
        float lambert=max(0.,dot(n,l));
        if(lambert<.001) continue;
        float atten=pow(1.-d/radius,1.64);
        float shadow=colors[i].w>.5 && atten>.033?shade(p,n,r):1.;
        vec3 radiance=colors[i].rgb*atten*shadow;
        diffuse+=radiance*(.14+.86*lambert);
        float f=pow(1.-max(0.,dot(n,v)),3.);
        float spec=pow(max(0.,dot(n,normalize(l+v))),38.);
        glint+=radiance*(spec*.46+.09*f)*lambert;
    }
    vec3 energy=diffuse*(.173+.72*base)+glint;
    vec3 c=base+(1.-base)*(1.-exp(-energy));
    fragColor=vec4(c,1.);
}
