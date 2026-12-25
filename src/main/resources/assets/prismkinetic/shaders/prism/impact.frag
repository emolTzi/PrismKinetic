#include frame.glsl
in vec2 uv;
out vec4 result;
uniform sampler2D sceneColor, sceneDepth;
uniform vec4 strike; // center, phase, polarity
uniform float hitDepth; // positive view-space distance, zero without a verified snapshot
uniform vec3 pigment;
void main() {
    vec4 scene=texture(sceneColor,uv);
    vec2 p=(uv-strike.xy)*viewport.xy/clocks.z;
    float r=length(p);
    vec2 pull=(uv-strike.xy)*(.015-.009*strike.z)*smoothstep(.12,.62,r);
    vec3 ghost=texture(sceneColor,uv-pull).rgb;
    ghost.r=texture(sceneColor,uv-1.58*pull).r;
    ghost.b=texture(sceneColor,uv-.42*pull).b;
    scene.rgb=mix(scene.rgb,ghost,.46);
    float luma=dot(scene.rgb,vec3(.2126,.7152,.0722));
    float edge=smoothstep(.19,.52,fwidth(luma));
    float shape=smoothstep(.36,.48,luma);
    if(hitDepth>0.) {
        // Isolate the actor instead of thresholding every texel of the floor and sky.
        float z=distanceAt(uv,texture(sceneDepth,uv).r);
        float delta=(z-hitDepth)/clamp(hitDepth*.17,.54,1.7);
        float backdrop=smoothstep(.75,1.16,delta);
        float outline=smoothstep(.21,.75,fwidth(clamp(delta,-2.,2.)));
        shape=max(backdrop,smoothstep(.51,.76,luma));
        edge=max(outline,edge*(1.-backdrop)*.68);
    }
    // Staggered ink wedges grow outwards. Angular antialiasing keeps the spokes connected.
    vec2 q=abs(p);
    float theta=min(q.x,q.y)/max(max(q.x,q.y),.00001);
    theta+=float(p.x<0.)*2.+float(p.y<0.)*4.+float(q.x>q.y);
    float cell=theta*11.;
    float seed=fract(floor(cell)*.6180339);
    float width=(.014+.125*seed)*smoothstep(.07,.53,r);
    float aa=clamp(.46*fwidth(cell),.008,.08);
    float lines=(1.-smoothstep(width-aa,width+aa,abs(fract(cell)-.5)))*
            smoothstep(.08+.33*seed,.52+.19*seed,r+strike.z*.16);
    float ink=abs(shape-strike.w);
    ink=mix(ink,1.0-ink,lines);
    vec2 shard=abs(fract(p.xx*vec2(6.,18.))-.5)-.25;
    float fracture=abs(p.y-.45*p.x+dot(shard,vec2(.082,.026)));
    float split=(1.-smoothstep(.003,.012,fracture))*(1.-smoothstep(.11,.59,r));
    float spark=(1.-smoothstep(.01,.11,r));
    vec3 printColor=mix(vec3(ink),pigment,max(max(split,spark),edge));
    result=vec4(mix(scene.rgb,printColor,.98-.22*strike.z),scene.a);
}
