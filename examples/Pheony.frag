// @model model.kswm
/* @ksw-scene
{
  "version": 1,
  "features": [
    "camera",
    "animation",
    "parallax",
    "tracking",
    "flight",
    "quality",
    "background",
    "sequence"
  ],
  "defaults": {
    "homeCamY": 0.92,
    "homeCamZ": 3.32,
    "homeCamFocal": 40,
    "lockCamY": 1.36,
    "lockCamZ": 1.88,
    "lockCamFocal": 52,
    "camTrans": 0.75,
    "ease1": 0.0,
    "ease2": 1.0,
    "crossfade": 0.75,
    "msaa": 2,
    "parallax": 1.0,
    "follow": true,
    "lockClip": "Idle_AFK",
    "homeClip": "MC_Idle_Loop",
    "lockCamX": 0,
    "lockCamYaw": 0,
    "lockCamPitch": -2,
    "lockCamRoll": 0,
    "lockRepeat": false,
    "lockRandom": false,
    "lockInterval": 10,
    "homeCamX": 0,
    "homeCamYaw": 0,
    "homeCamPitch": -2,
    "homeCamRoll": 0,
    "homeRepeat": false,
    "homeRandom": false,
    "homeInterval": 10,
    "bridges": true,
    "arcX": 0,
    "arcY": 0,
    "homeSequence": false,
    "homeSteps": [
      "Walk_Start",
      "Walk_Loop",
      "Walk_Loop",
      "Walk_End",
      "MC_Idle_Loop"
    ],
    "homeLoopFrom": 4,
    "lockSequence": false,
    "lockSteps": [
      "Idle_AFK",
      "Idle_Loop"
    ],
    "lockLoopFrom": 1
  },
  "settleClips": [
    "Idle_Loop",
    "MC_Idle_Loop",
    "Idle_AFK"
  ],
  "via": [
    [
      "Walk_Loop",
      "Run_Loop",
      "WalkToRun"
    ]
  ],
  "next": {
    "Idle_Loop": "Idle_Loop",
    "MC_Idle_Loop": "MC_Idle_Loop",
    "Idle_AFK": "Idle_Loop",
    "Attack_AssaultAid": "Attack_AssaultAid_End",
    "Attack_AssaultAid_End": "Idle_Loop",
    "Attack_Brust": "Attack_Brust_End",
    "Attack_Brust_End": "Idle_Loop",
    "Attack_ChangeAttack": "Attack_ChangeAttack_End",
    "Attack_ChangeAttack_End": "Idle_Loop",
    "Attack_Counter": "Attack_Counter_Loop",
    "Attack_Counter_End": "Idle_Loop",
    "Attack_Counter_Loop": "Attack_Counter_Loop",
    "Attack_ExSpecial_01": "Attack_ExSpecial_01_End",
    "Attack_ExSpecial_01_End": "Idle_Loop",
    "Attack_ExSpecial_02": "Attack_ExSpecial_02_End",
    "Attack_ExSpecial_02_End": "Idle_Loop",
    "Attack_Normal_01": "Attack_Normal_01 _End",
    "Attack_Normal_01 _End": "Idle_Loop",
    "Attack_Normal_02": "Attack_Normal_02_End",
    "Attack_Normal_02_End": "Idle_Loop",
    "Attack_Normal_03": "Attack_Normal_03_End",
    "Attack_Normal_03_End": "Idle_Loop",
    "Attack_Normal_04": "Attack_Normal_04_End",
    "Attack_Normal_04_End": "Idle_Loop",
    "Attack_ParryAid_H": "Attack_ParryAid_H_End",
    "Attack_ParryAid_H_End": "Idle_Loop",
    "Attack_ParryAid_L": "Attack_ParryAid_L_End",
    "Attack_ParryAid_L_End": "Idle_Loop",
    "Attack_ParryAid_Start": "Idle_Loop",
    "Attack_Rush": "Attack_Rush_End",
    "Attack_Rush_End": "Idle_Loop",
    "Attack_Special_01": "Attack_Special_01_Loop",
    "Attack_Special_01_Loop": "Attack_Special_01_Loop",
    "Attack_Special_02": "Attack_Special_End",
    "Attack_Special_End": "Idle_Loop",
    "Attack_Special_Enhance": "Attack_Special_Enhance_End",
    "Attack_Special_Enhance_End": "Idle_Loop",
    "Death": "Idle_Loop",
    "Evade_Back": "Idle_Loop",
    "Evade_Back_02": "Idle_Loop",
    "Evade_Front": "Idle_Loop",
    "Evade_To_Run": "Run_Loop",
    "Gacha_Start": "Idle_Loop",
    "Gal_Special_End": "MC_Idle_Loop",
    "Hit_H_Back": "Idle_Loop",
    "Hit_H_Front": "Idle_Loop",
    "Hit_L_Back": "Idle_Loop",
    "Hit_L_Front": "Idle_Loop",
    "Hit_Shake": "Idle_Loop",
    "HitFly_Back": "Idle_Loop",
    "HitFly_Front": "Idle_Loop",
    "MC_Run_End_L": "MC_Idle_Loop",
    "MC_Run_End_R": "MC_Idle_Loop",
    "MC_Run_TurnBack": "MC_Idle_Loop",
    "MC_Sprint_Loop": "MC_Sprint_Loop",
    "MC_TurnAround_R": "MC_Idle_Loop",
    "MC_Walk_Start": "MC_Idle_Loop",
    "QuestStart": "Idle_Loop",
    "Rebirth": "Rebirth_End",
    "Rebirth_End": "Idle_Loop",
    "Revive_01": "Idle_Loop",
    "Revive_02": "Idle_Loop",
    "Revive_03": "Idle_Loop",
    "Revive_04": "Idle_Loop",
    "Run_End": "Idle_Loop",
    "Run_Loop": "Run_Loop",
    "SwitchIn_Attack": "SwitchIn_Attack_End",
    "SwitchIn_Attack_End": "Idle_Loop",
    "SwitchIn_Attack_Ex": "Idle_Loop",
    "SwitchIn_Attack_Ex_Start": "SwitchIn_Attack_Ex",
    "SwitchIn_Normal": "Idle_Loop",
    "SwitchOut_Normal": "Idle_Loop",
    "TurnBack": "Idle_Loop",
    "Walk_End": "Idle_Loop",
    "Walk_Loop": "Walk_Loop",
    "Walk_Start": "Walk_Loop",
    "Walk_Start_End": "Idle_Loop",
    "WalkToRun": "Run_Loop"
  },
  "entry": {
    "Idle_Loop": "-",
    "MC_Idle_Loop": "-",
    "Idle_AFK": "-",
    "Attack_AssaultAid": "-",
    "Attack_AssaultAid_End": "-",
    "Attack_Brust": "-",
    "Attack_Brust_End": "-",
    "Attack_ChangeAttack": "-",
    "Attack_ChangeAttack_End": "-",
    "Attack_Counter": "-",
    "Attack_Counter_End": "-",
    "Attack_Counter_Loop": "Attack_Counter",
    "Attack_ExSpecial_01": "-",
    "Attack_ExSpecial_01_End": "-",
    "Attack_ExSpecial_02": "-",
    "Attack_ExSpecial_02_End": "-",
    "Attack_Normal_01": "-",
    "Attack_Normal_01 _End": "-",
    "Attack_Normal_02": "-",
    "Attack_Normal_02_End": "-",
    "Attack_Normal_03": "-",
    "Attack_Normal_03_End": "-",
    "Attack_Normal_04": "-",
    "Attack_Normal_04_End": "-",
    "Attack_ParryAid_H": "-",
    "Attack_ParryAid_H_End": "-",
    "Attack_ParryAid_L": "-",
    "Attack_ParryAid_L_End": "-",
    "Attack_ParryAid_Start": "-",
    "Attack_Rush": "-",
    "Attack_Rush_End": "-",
    "Attack_Special_01": "-",
    "Attack_Special_01_Loop": "Attack_Special_01",
    "Attack_Special_02": "-",
    "Attack_Special_End": "-",
    "Attack_Special_Enhance": "-",
    "Attack_Special_Enhance_End": "-",
    "Death": "-",
    "Evade_Back": "-",
    "Evade_Back_02": "-",
    "Evade_Front": "-",
    "Evade_To_Run": "-",
    "Gacha_Start": "-",
    "Gal_Special_End": "-",
    "Hit_H_Back": "-",
    "Hit_H_Front": "-",
    "Hit_L_Back": "-",
    "Hit_L_Front": "-",
    "Hit_Shake": "-",
    "HitFly_Back": "-",
    "HitFly_Front": "-",
    "MC_Run_End_L": "-",
    "MC_Run_End_R": "-",
    "MC_Run_TurnBack": "-",
    "MC_Sprint_Loop": "-",
    "MC_TurnAround_R": "-",
    "MC_Walk_Start": "-",
    "QuestStart": "-",
    "Rebirth": "-",
    "Rebirth_End": "-",
    "Revive_01": "-",
    "Revive_02": "-",
    "Revive_03": "-",
    "Revive_04": "-",
    "Run_End": "-",
    "Run_Loop": "-",
    "SwitchIn_Attack": "-",
    "SwitchIn_Attack_End": "-",
    "SwitchIn_Attack_Ex": "-",
    "SwitchIn_Attack_Ex_Start": "-",
    "SwitchIn_Normal": "-",
    "SwitchOut_Normal": "-",
    "TurnBack": "-",
    "Walk_End": "-",
    "Walk_Loop": "Walk_Start",
    "Walk_Start": "-",
    "Walk_Start_End": "-",
    "WalkToRun": "-"
  },
  "exit": {
    "Idle_Loop": "-",
    "MC_Idle_Loop": "-",
    "Idle_AFK": "-",
    "Attack_AssaultAid": "Attack_AssaultAid_End",
    "Attack_AssaultAid_End": "-",
    "Attack_Brust": "Attack_Brust_End",
    "Attack_Brust_End": "-",
    "Attack_ChangeAttack": "Attack_ChangeAttack_End",
    "Attack_ChangeAttack_End": "-",
    "Attack_Counter": "-",
    "Attack_Counter_End": "-",
    "Attack_Counter_Loop": "Attack_Counter_End",
    "Attack_ExSpecial_01": "Attack_ExSpecial_01_End",
    "Attack_ExSpecial_01_End": "-",
    "Attack_ExSpecial_02": "Attack_ExSpecial_02_End",
    "Attack_ExSpecial_02_End": "-",
    "Attack_Normal_01": "Attack_Normal_01 _End",
    "Attack_Normal_01 _End": "-",
    "Attack_Normal_02": "Attack_Normal_02_End",
    "Attack_Normal_02_End": "-",
    "Attack_Normal_03": "Attack_Normal_03_End",
    "Attack_Normal_03_End": "-",
    "Attack_Normal_04": "Attack_Normal_04_End",
    "Attack_Normal_04_End": "-",
    "Attack_ParryAid_H": "Attack_ParryAid_H_End",
    "Attack_ParryAid_H_End": "-",
    "Attack_ParryAid_L": "Attack_ParryAid_L_End",
    "Attack_ParryAid_L_End": "-",
    "Attack_ParryAid_Start": "-",
    "Attack_Rush": "Attack_Rush_End",
    "Attack_Rush_End": "-",
    "Attack_Special_01": "-",
    "Attack_Special_01_Loop": "Attack_Special_End",
    "Attack_Special_02": "Attack_Special_End",
    "Attack_Special_End": "-",
    "Attack_Special_Enhance": "Attack_Special_Enhance_End",
    "Attack_Special_Enhance_End": "-",
    "Death": "-",
    "Evade_Back": "-",
    "Evade_Back_02": "-",
    "Evade_Front": "-",
    "Evade_To_Run": "-",
    "Gacha_Start": "-",
    "Gal_Special_End": "-",
    "Hit_H_Back": "-",
    "Hit_H_Front": "-",
    "Hit_L_Back": "-",
    "Hit_L_Front": "-",
    "Hit_Shake": "-",
    "HitFly_Back": "-",
    "HitFly_Front": "-",
    "MC_Run_End_L": "-",
    "MC_Run_End_R": "-",
    "MC_Run_TurnBack": "-",
    "MC_Sprint_Loop": "MC_Run_End_L",
    "MC_TurnAround_R": "-",
    "MC_Walk_Start": "-",
    "QuestStart": "-",
    "Rebirth": "Rebirth_End",
    "Rebirth_End": "-",
    "Revive_01": "-",
    "Revive_02": "-",
    "Revive_03": "-",
    "Revive_04": "-",
    "Run_End": "-",
    "Run_Loop": "Run_End",
    "SwitchIn_Attack": "SwitchIn_Attack_End",
    "SwitchIn_Attack_End": "-",
    "SwitchIn_Attack_Ex": "-",
    "SwitchIn_Attack_Ex_Start": "-",
    "SwitchIn_Normal": "-",
    "SwitchOut_Normal": "-",
    "TurnBack": "-",
    "Walk_End": "-",
    "Walk_Loop": "Walk_End",
    "Walk_Start": "-",
    "Walk_Start_End": "-",
    "WalkToRun": "-"
  }
}
*/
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
