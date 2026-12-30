// @channels self
// @substeps 1
// Solve a damped 2D diffusion equation in normalized heat units.
// Coordinates are in the rear service view, mirrored through the display.
float region(vec2 d, vec2 halfSize, float edge) {
    return 1.-smoothstep(0.,edge,length(max(abs(d)-halfSize,vec2(0))));
}
float prior(ivec2 q) {
    return texelFetch(iChannel0,clamp(q,ivec2(0),ivec2(iResolution.xy)-1),0).r;
}
void mainImage(out vec4 color, in vec2 px) {
    vec2 p = (1.-px/iResolution.xy)*vec2(1080.,2400.);
    vec4 t = vec4(-273.,-273.,-273.,-1.);
    vec4 b = vec4(-1.,-273.,-1.,0.);
    float amps = 0.;
#ifdef KSW_ANDROID
    t = iThermal;
    b = iBattery;
    amps = max(0.,iSystem.x);
#endif
    float cell = smoothstep(startCell,startCell+10.,b.y);
    float loadHeat = smoothstep(1.0,7.5,amps*max(b.z,0.));
    float proxy = estimate ? max(max(.31*cell,smoothstep(0.,3.,t.w)),
                       max(smoothstep(33.,45.,t.z),b.w==0.?.61*loadHeat:0.)) : 0.;
    float chip = max(t.x > -100. ? smoothstep(startChip,startChip+31.,t.x) : 0.,
                     t.y > -100. ? smoothstep(startChip,startChip+31.,t.y) : 0.);
    if(max(t.x,t.y)<-100.) chip = proxy;
    float power = estimate && b.w>0. ? loadHeat : 0.;
    if(demoHeat) { chip=1.; cell=.33; power=.74; }
    float cpu = region(p-vec2(632,530),vec2(105,105),64.);
    float battery = region(p-vec2(540,1373),vec2(382,534),98.);
    float pmic = region(p-vec2(469,580),vec2(37,43),45.);
    float coil = 1.-smoothstep(56.,115.,abs(length(p-vec2(540,1334))-284.));
    float usb = region(p-vec2(534,2176),vec2(93,115),67.);
    float source = max(chip*cpu,cell*battery);
    source = max(source,power*max(pmic,b.w==4.?coil*.82:usb*.64));
    ivec2 q = ivec2(px);
    float v = prior(q);
    float lap = prior(q+ivec2(1,0))+prior(q-ivec2(1,0))
              + prior(q+ivec2(0,1))+prior(q-ivec2(0,1))-4.*v;
    float board = 1.-smoothstep(670.,870.,p.y);
    float dt = clamp(iTimeDelta,0.,.2);
    // Explicit five-point stencil. Limit the step to stay stable at low FPS.
    v += lap * min(.235,dt*spread*mix(1.45,5.6,board));
    float coupling = max(max(cpu,pmic),max(battery*.23,max(usb,.38*coil)));
    float rate = source>v ? .36+coupling*1.45 : .072;
    v = mix(v,source,1.-exp(-dt*rate));
    color=vec4(iFrame==0 ? source : clamp(v,0.,1.),0.,0.,1.);
}
