layout(std140) uniform Frame {
    mat4 projection;
    mat4 view;
    mat4 unproject;
    vec4 viewport; // pixels.xy, reciprocal.zw
    vec4 clocks;   // pose seconds, cue seconds, shorter side, aspect
};
float distanceAt(vec2 at, float depth) {
    vec4 p = unproject * vec4(at * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return -p.z / max(p.w, 1e-7);
}
float square(float x) { return x*x; }
