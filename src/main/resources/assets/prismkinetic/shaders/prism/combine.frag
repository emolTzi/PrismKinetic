in vec2 uv;
out vec4 result;
uniform sampler2D sceneColor, nearGlow, farGlow;
uniform float farGain;
void main() {
    vec4 base = texelFetch(sceneColor,ivec2(gl_FragCoord.xy),0);
    vec3 energy = max(vec3(0.0), .43*texture(nearGlow,uv).rgb + farGain*texture(farGlow,uv).rgb);
    float peak = max(energy.r,max(energy.g,energy.b));
    vec3 mapped = energy / (1.0+peak);
    float shoulder = smoothstep(.29,.99,max(base.r,max(base.g,base.b)));
    result = vec4(base.rgb + mapped * (1.0-base.rgb) * (1.0-.32*shoulder),base.a);
}
