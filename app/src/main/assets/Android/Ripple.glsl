// Android alternative for the missing pass, unrelated to fish's 3dsGzs.
// @channels none none none none
// @substeps 1
void mainImage(out vec4 color, in vec2 pixel) {
    vec2 p = (pixel - 0.5*iResolution.xy)/iResolution.y;
    vec2 touch = (iMouse.xy - 0.5*iResolution.xy)/iResolution.y;
    float t = iTime * 0.58;
    vec2 center = 0.19 * vec2(sin(t),cos(1.3*t));
    float r = length(p-center);
    float phase = 13.*r - 2.3*t + .7*sin(6.*p.y+t);
    if (iMouse.z>0.) phase += 1.6*sin(28.*length(p-touch)-5.*t);
    float crest = .5+.5*cos(phase);
    vec3 base = mix(vec3(.035,.049,.17), vec3(.09,.62,.72), crest*crest);
    vec3 glow = vec3(1.,.63,.39)*pow(.5+.5*cos(phase+.72),18.);
    color = vec4((base+glow)/(1.+1.7*r*r),1.);
}
