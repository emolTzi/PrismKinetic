#include frame.glsl
in vec3 eyePoint,eyeNormal,secondary;
in vec4 tint;
in vec2 uv;
flat in int mode;
out vec4 result;
uniform sampler2D sceneDepth;
uniform int softDepth;
uniform int replay;
float turbulence(vec2 p) {
    vec2 warp=sin(p.yx*1.83+vec2(-2.1,1.7)*clocks.x);
    return .5+.31*sin(p.x+1.3*warp.x)*cos(p.y+warp.y)+.17*sin(2.37*p.x+2.12*p.y+warp.y);
}
void main() {
    float facing=abs(dot(normalize(-eyePoint),normalize(eyeNormal)));
    float rim=pow(1.0-clamp(facing,0.,1.),2.4);
    float a=tint.a;
    vec3 rgb=tint.rgb;
    if(mode==0) {
        // The depth texture belongs to another framebuffer. Never bind it during replay.
        vec2 d=uv*2.-1.;
        float body=max(0.,1.-dot(d,d));
        a*=body*body;
        if(softDepth==1 && replay==0) {
            vec2 q=gl_FragCoord.xy*viewport.zw;
            float dist=distanceAt(q,texture(sceneDepth,q).r);
            a*=clamp((dist+eyePoint.z)/.26,0.,1.);
        }
        rgb=mix(rgb,vec3(1.,.985,.94),body*body*.82);
    } else if(mode==1) {
        vec2 polar=vec2(uv.x*6.2831853,uv.y);
        float f=turbulence(vec2(5.*sin(polar.x)+2.*cos(polar.x),polar.y*2.-clocks.x*7.));
        float braid=cos(polar.x*5.+polar.y*2.8-14.*clocks.x+3.*f);
        float vein=smoothstep(.81,.99,braid);
        a*=(.10+.50*rim+.43*vein)*smoothstep(.1,.45,f);
        rgb=mix(rgb,secondary,.17+vein*.47);
    } else if(mode==2) {
        // Two independently projected celestial layers. Eye displacement reverses inside the dome.
        vec3 ray=normalize(eyePoint);
        vec3 n=normalize(eyeNormal);
        float inside=smoothstep(-.06,.06,dot(ray,n));
        vec3 sky=normalize(n+ray*mix(.26,1.7,inside));
        vec3 grid=sky*79.;
        vec3 cell=floor(grid);
        float seed=fract(sin(dot(cell,vec3(17.3,35.7,91.2)))*2735.71);
        float star=smoothstep(.92,1.,seed)*(1.-smoothstep(.04,.26,length(fract(grid)-.5)));
        float nebula=turbulence(vec2(sky.x+sky.y,sky.z-sky.y)*10.+clocks.x*.18);
        rgb=mix(rgb,vec3(.32,.14,.97),nebula*.65);
        float flow=turbulence(vec2(8.*sin(6.2831853*uv.x),uv.y*13.-clocks.x*1.4));
        float membrane=sin(45.*uv.y-2.5*clocks.x+3.*flow);
        a*=smoothstep(.13,.59,flow)*(.07+.73*rim+.21*smoothstep(.89,1.,membrane));
        a+=tint.a*(star*3.6+nebula*nebula*(.22+inside*.49));
        rgb=mix(mix(rgb,secondary,rim*.82),vec3(1.6,1.85,2.),min(1.,star*4.));
        if(softDepth==1 && replay==0) {
            vec2 q=gl_FragCoord.xy*viewport.zw;
            a*=smoothstep(0.,.42,distanceAt(q,texture(sceneDepth,q).r)+eyePoint.z);
        }
    } else if(mode==3) {
        // Superpose two phase fields. Their beat envelope ionizes the interface.
        vec2 p=uv*2.-1.;
        float l=length(p+vec2(.57,0.)),r=length(p-vec2(.57,0.));
        float warp=turbulence(p*12.+clocks.y);
        float beat=sin((l-r)*29.+warp*3.)*cos((l+r)*19.-clocks.y*18.);
        float crack=abs(p.x+.043*sin(17.*p.y+clocks.y*11.)+.055*(warp-.5));
        float arc=1.-smoothstep(.004,.036,crack);
        float ion=max(arc,smoothstep(.52,.96,abs(beat)));
        rgb=mix(mix(rgb,secondary,smoothstep(-.27,.27,p.x)),vec3(.72,1.,.98),ion);
        a*=(.08+.75*ion+.17*arc)*(1.-smoothstep(.31,1.,dot(p,p)));
    } else {
        float edge=smoothstep(.09,.95,uv.x);
        float grain=turbulence(vec2(uv.y*12.,uv.x*3.+clocks.y*.41));
        float core=smoothstep(.82,.99,uv.x);
        a*=mix((.16+.46*rim+.13*edge)*(.85+.15*grain),1.,core);
        a*=mix(smoothstep(.13,.56,grain+tint.a*.5),1.,core);
        rgb=mix(rgb,secondary,core);
    }
    if(a<.002) discard;
    result=vec4(rgb*(replay==1?1.21:1.),a);
}
