in vec2 uv;
out vec4 result;
uniform sampler2D source;
uniform float offsetPx;
void main() {
    vec2 d = vec2(offsetPx) / vec2(textureSize(source, 0));
    vec3 s = 4.0 * texture(source, uv).rgb;
    s += texture(source,uv+d).rgb + texture(source,uv-d).rgb;
    s += texture(source,uv+vec2(-d.x,d.y)).rgb + texture(source,uv+vec2(d.x,-d.y)).rgb;
    result = vec4(s * .125, 1.0);
}
