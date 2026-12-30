// Polar Silk · настройки редактируются в панели твиков KDE или Android
const float flow = 0.24; // @range(0.0, 1.5, 0.02) @label("Скорость сияния")
const float folding = 0.16; // @range(0.0, 0.4, 0.01) @label("Изгиб")
const vec3 polar = vec3(0.22, 0.92, 0.75); // @color @label("Сияние")
const bool stars = true; // @label("Звёзды")

void mainImage(out vec4 color, in vec2 pixel) {
    vec2 p = (pixel - .5 * iResolution.xy) / iResolution.y;
    float t = iTime * flow;
#ifdef KSW_ANDROID
    p.x += clamp(iGyro.y, -1., 1.)*.035;
    p.y += .1*iLockScreen;
#else
    p.x += .015*sin(t);
#endif
    vec3 col = vec3(.015,.038,.09);
    for (int j=0; j<3; j++) {
        float id = float(j);
        float x = p.x + .07*sin(3.0*p.y-t+id);
        float d = p.y - folding*sin(5.*x+t+id*.4) - .03*sin(13.*x-t) + .065*id;
        float beam = exp(-abs(d)*(d>0.?7.:46.));
        float fold = .64+.2*sin(97.*x+t+id)+.14*cos(157.*x-t*1.4);
        col += mix(polar,vec3(.22,.31,.85),id*.42)*beam*fold*.64;
    }
    if(stars){
        vec2 s=p*115.;
        float n=fract(sin(dot(floor(s),vec2(14.117,39.47)))*1723.);
        col+=step(.988,n)*exp(-130.*dot(fract(s)-.5,fract(s)-.5))*.65;
    }
    color=vec4(col,1.);
}
