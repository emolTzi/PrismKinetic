#include frame.glsl
layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec4 color;
layout(location=3) in vec3 param;
layout(location=4) in vec3 accent;
out vec3 eyePoint,eyeNormal,secondary;
out vec4 tint;
out vec2 uv;
flat out int mode;
void main() {
    vec4 p=view*vec4(position,1.);
    eyePoint=p.xyz;eyeNormal=mat3(view)*normal;
    gl_Position=projection*p;
    tint=color;uv=param.xy;mode=int(param.z+.5);secondary=accent;
}
