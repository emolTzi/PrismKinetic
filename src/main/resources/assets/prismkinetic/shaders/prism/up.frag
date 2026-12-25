in vec2 uv;
out vec4 result;
uniform sampler2D source;
uniform float offsetPx;
void main() {
    vec2 d = vec2(offsetPx) / vec2(textureSize(source,0));
    vec2 a = vec2(2.0*d.x,0.0), b = vec2(0.0,2.0*d.y);
    vec2 c = vec2(-d.x,d.y);
    vec3 s = texture(source,uv+a).rgb + texture(source,uv-a).rgb
           + texture(source,uv+b).rgb + texture(source,uv-b).rgb;
    s += 2.0 * (texture(source,uv+d).rgb + texture(source,uv-d).rgb
              + texture(source,uv+c).rgb + texture(source,uv-c).rgb);
    result = vec4(s / 12.0, 1.0);
}
