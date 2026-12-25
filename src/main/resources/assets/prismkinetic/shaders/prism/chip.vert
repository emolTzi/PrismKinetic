#include frame.glsl
layout(location=0) in vec4 centerSize;
layout(location=1) in vec4 tile;
layout(location=2) in vec4 tintSpin;
out vec2 uv;
out vec3 color;
const int indices[6]=int[6](0,1,2,0,2,3);
const vec2 corners[4]=vec2[4](vec2(-1.,-1.),vec2(1.,-1.),vec2(1.),vec2(-1.,1.));
void main() {
    int face=gl_VertexID/6;
    int axis=face/2;
    float side=(face%2==0)?1.:-1.;
    vec2 corner=corners[indices[gl_VertexID%6]];
    vec3 p=vec3(0.),n=vec3(0.);
    p[axis]=side;n[axis]=side;
    p[(axis+1)%3]=corner.x*side;p[(axis+2)%3]=corner.y;
    p*=vec3(1.,.71,.86);
    float t=tintSpin.w;
    mat2 spin=mat2(cos(t),sin(t),-sin(t),cos(t));
    p.xy=spin*p.xy;n.xy=spin*n.xy;
    p.yz=spin*p.yz;n.yz=spin*n.yz;
    uv=mix(tile.xy,tile.zw,.5+.46*corner);
    color=(.55+.44*max(dot(n,normalize(vec3(.3,1.,.4))),0.))*tintSpin.rgb;
    gl_Position=projection*view*vec4(centerSize.xyz+p*centerSize.w,1.);
}
