#include frame.glsl
uniform sampler2D DiffuseSampler;
uniform sampler2D SceneDepth;
uniform vec4 pulse;
in vec2 uv;
out vec4 result;

// Reconstruct the visible surface in eye space, then light a thin spherical band.
void main() {
    vec4 source = texture(DiffuseSampler, uv);
    float depth = texture(SceneDepth, uv).r;
    vec4 samplePoint = unproject * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 relative = samplePoint.xyz / max(1e-6, samplePoint.w) - (view * vec4(pulse.xyz, 1.0)).xyz;
    float front = length(relative) - pulse.w;
    float width = clamp(fwidth(front), 0.025, 0.16);
    float edge = 1.0 - smoothstep(width, width * 2.0, abs(front));
    float wake = exp(-abs(front + 0.12) * 6.0);
    vec3 tint = vec3(0.06, 0.32, 0.58) * wake + vec3(0.62, 0.95, 1.0) * edge;
    result = vec4(source.rgb + tint * (1.0 - step(1.0, depth)), source.a);
}
