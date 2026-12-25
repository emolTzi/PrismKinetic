in vec2 uv;
in vec3 color;
uniform sampler2D blockAtlas;
out vec4 result;
void main() {
    vec4 block=texture(blockAtlas,uv);
    if(block.a<.45) discard;
    result=vec4(block.rgb*color,1.);
}
