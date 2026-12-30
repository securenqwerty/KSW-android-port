// @model model.kswm
// @ksw-scene {"version":1,"features":["camera","animation","sequence","parallax","tracking","flight","quality","background"],"defaults":{"homeCamY":0.92,"homeCamZ":3.32,"homeCamFocal":40,"lockCamY":1.36,"lockCamZ":1.88,"lockCamFocal":52,"camTrans":0.75,"ease1":0.0,"ease2":1.0,"crossfade":0.28,"msaa":2,"parallax":1.0,"follow":true},"next":{}}
const float haloSize = 0.244; // @range(0.1, 0.5, 0.002) @label("Радиус кольца")
const vec3 accentColor = vec3(1.0,0.67,0.26); // @color @label("Цвет свечения")

const float lightYaw = 28.0; // @range(-180.0, 180.0, 1.0) @label("Угол света (горизонт)")
const float lightPitch = 24.0; // @range(-60.0, 85.0, 1.0) @label("Угол света (высота)")
const float toonThreshold = 0.44; // @range(0.10, 0.85, 0.01) @label("Порог тени")
const float shadowWarmth = -0.15; // @range(-1.0, 1.0, 0.05) @label("Тёплые / холодные тени")
const float rimIntensity = 0.85; // @range(0.0, 2.0, 0.05) @label("Контровой свет")
const float specularStrength = 0.70; // @range(0.0, 2.0, 0.05) @label("Блики")
const float ambientLift = 0.25; // @range(0.0, 1.0, 0.02) @label("Подсветка теней")
const float outlineWidth = 0.0022; // @range(0.0, 0.008, 0.0002) @label("Толщина обводки")
const float vignetteStrength = 0.38; // @range(0.0, 1.0, 0.02) @label("Виньетка")
const float bokehStrength = 0.65; // @range(0.0, 1.5, 0.05) @label("Частицы / боке")
const float modelRotY = 0.0; // @range(-180.0, 180.0, 1.0) @label("Поворот модели")
const bool useWeapons = true; // @label("Оружие в боевых анимациях")
const vec3 bgColor = vec3(0.11, 0.12, 0.20); // @color @label("Цвет фона")

void mainImage(out vec4 fragColor, in vec2 fragCoord) {
    vec2 vUv=fragCoord/iResolution.xy;
    vec2 centered=(vUv-0.5)*vec2(iResolution.x/iResolution.y,1.0);
    float dist=length(centered);
    vec2 q=centered;
#ifdef KSW_ANDROID
    q+=kswShift;
#endif

  float d = q.y - q.x * 0.48;
  float aa = max(fwidth(d),0.0003);
  vec3 accent = accentColor;
  vec3 col = bgColor * (0.46 + 0.50*vUv.y);
  float band = 1.0 - smoothstep(.204,.204+aa,abs(d-.055));
  col += band * (bgColor*.5+vec3(.028,.036,.05));
  float dots = length(fract(q*112.)-.5);
  col += (1.-smoothstep(.10,.10+aa*90.,dots)) * .12 * smoothstep(.07,.34,abs(d));
  float line = abs(abs(d-.055)-.22);
  col += (1.-smoothstep(.001,.001+aa,line))*accent*.40;
  vec2 radial=q-vec2(0.,.18);
  float r=length(radial);
  float ring=1.-smoothstep(.012,.012+aa,abs(r-haloSize));
  float cut=smoothstep(.03,.033,abs(d-.18));
  col+=ring*cut*mix(accent,vec3(1.),step(.18,d))*.62;
  col+=vec3(.16,.21,.28)*exp(-8.*dot(radial,radial));
  float drift=fract(q.y*3.0-iTime*.12+floor(q.x*20.)*.61);
  float sparks=1.-smoothstep(.001,.004,abs(fract((q.x+.12*q.y)*20.)-.5)*.05);
  col+=accent*sparks*(1.-smoothstep(.0,.07,drift))*bokehStrength*.55;
  col*=1.-vignetteStrength*smoothstep(.22,.61,dist);
  fragColor=vec4(col,1.);
}
