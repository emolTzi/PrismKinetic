out vec4 result;
uniform float reference;
void main() {
    gl_FragDepth=reference;
    result=vec4(reference,0.,0.,1.);
}
