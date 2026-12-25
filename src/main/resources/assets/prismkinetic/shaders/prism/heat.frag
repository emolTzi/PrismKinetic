#include frame.glsl
in vec2 uv;
out vec4 result;
uniform sampler2D sceneColor, sceneDepth;
uniform vec4 lens; // center, normalized radius, signed strength
uniform float focusDepth;
uniform vec4 fault; // projected unit tangent, aperture, color separation
void main() {
    result = texelFetch(sceneColor,ivec2(gl_FragCoord.xy),0);
    vec2 local = (uv-lens.xy)*viewport.xy/(clocks.z*lens.z);
    float r=length(local);
    if (r>=1.0 || r<.0001) return;
    float d=texture(sceneDepth,uv).r;
    if (d>=.999995) return;
    float surface=distanceAt(uv,d);
    float visible=smoothstep(-.08,.18,surface-focusDepth);
    float ring=sin(16.0*r-clocks.y*17.0+sin(9.0*local.y+clocks.y*4.0));
    float power=lens.w*visible*smoothstep(.04,.31,r)*(1.0-smoothstep(.53,1.0,r));
    vec2 sampleUV=uv+local/r*(ring*.006+.009)*power*clocks.z*viewport.zw;
    if(fault.z>0.) {
        vec2 normal=vec2(-fault.y,fault.x);
        float along=dot(local,fault.xy), across=dot(local,normal);
        float opening=fault.z*(1.-along*along);
        float weight=(1.-smoothstep(.0,max(.001,opening),abs(across)))*visible;
        sampleUV=uv+normal*sign(across)*opening*weight*lens.z*clocks.z*viewport.zw;
    }
    vec2 edge=min(sampleUV,1.0-sampleUV)*viewport.xy;
    float fade=smoothstep(1.0,5.0,min(edge.x,edge.y));
    for(int i=1;i<=3;i++) {
        vec2 q=mix(uv,sampleUV,float(i)/3.0);
        float z=texture(sceneDepth,q).r;
        float delta=abs(distanceAt(q,z)-surface);
        fade*=float(z<.999995)*(1.0-smoothstep(.08,.42,delta));
    }
    vec3 color=texture(sceneColor,sampleUV).rgb;
    if(fault.w>0.) {
        vec2 shift=(sampleUV-uv)*fault.w;
        color.rb=vec2(texture(sceneColor,clamp(sampleUV+shift,0.,1.)).r,
                      texture(sceneColor,clamp(sampleUV-shift,0.,1.)).b);
    }
    result.rgb=mix(result.rgb,color,fade);
}
