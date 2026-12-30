// @channels bufferA tex1
// @sim-max-height 160
const vec3 paper = vec3(0.0,0.0,0.0); // @color @label("Фон")
const vec3 wire = vec3(1.0,1.0,1.0); // @color @label("Светлые участки")
const vec3 hot = vec3(1.0,0.055,0.025); // @color @label("Нагрев")
const float brightness = 1.0; // @range(0.4,2.0,0.05) @label("Экспозиция")
const float bloom = 0.52; // @range(0.0,1.0,0.02) @label("Тепловое свечение")
const float startChip = 45.0; // @range(25.0,80.0,1.0) @label("Нагрев чипа от °C") @shared
const float startCell = 34.0; // @range(20.0,45.0,1.0) @label("Нагрев батареи от °C") @shared
const float spread = 1.0; // @range(0.0,2.0,0.05) @label("Теплопроводность") @shared
const bool estimate = true; // @label("Оценка при закрытых датчиках") @shared
const bool demoHeat = false; // @label("Показать тестовый нагрев") @shared

void mainImage(out vec4 color, in vec2 px) {
    vec2 uv = (px-.5*iResolution.xy)/min(iResolution.x/1080.,iResolution.y/2400.)/vec2(1080.,2400.)+.5;
    if(any(lessThan(uv,vec2(0))) || any(greaterThan(uv,vec2(1)))) {
        color=vec4(paper,1.); return;
    }
    vec2 h = .5/iChannelResolution[0].xy;
    float heat = texture(iChannel0,clamp(uv,h,1.-h)).r;
    float ink = min(1.,texture(iChannel1,uv).r*brightness);
    float tint = smoothstep(.015,.86,heat);
    float density = .38 + .62 * smoothstep(.01,.16,ink);
    vec3 base = mix(paper,hot,bloom*heat*(.38+.62*heat)*density);
    color = vec4(mix(base,mix(wire,hot,tint),ink),1.);
}
