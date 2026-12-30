#pragma once
#include "device_stats.h"
#include <GLES3/gl3.h>
#include "legacy_clips.h"
#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <stdexcept>
#include <string>
#include <vector>

namespace ksw3d {

static constexpr float PI = 3.14159265358979323846f;
static constexpr float DEG2RAD = PI / 180.0f;

struct Vec3 {
  float x = 0, y = 0, z = 0;
  Vec3() = default;
  Vec3(float a, float b, float c) : x(a), y(b), z(c) {}
  Vec3 operator+(const Vec3 &o) const { return {x + o.x, y + o.y, z + o.z}; }
  Vec3 operator-(const Vec3 &o) const { return {x - o.x, y - o.y, z - o.z}; }
  Vec3 operator*(float s) const { return {x * s, y * s, z * s}; }
  float dot(const Vec3 &o) const { return x * o.x + y * o.y + z * o.z; }
  Vec3 cross(const Vec3 &o) const {
    return {y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x};
  }
  float len() const { return std::sqrt(x * x + y * y + z * z); }
  Vec3 normalized() const {
    float l = len();
    return l > 1e-6f ? (*this) * (1.0f / l) : Vec3{0, 0, 0};
  }
};

struct Quat {
  float x = 0, y = 0, z = 0, w = 1;
  Quat() = default;
  Quat(float a, float b, float c, float d) : x(a), y(b), z(c), w(d) {}
  static Quat identity() { return {0, 0, 0, 1}; }
  Quat normalized() const {
    float l = std::sqrt(x * x + y * y + z * z + w * w);
    if (l < 1e-7f)
      return identity();
    float il = 1.0f / l;
    return {x * il, y * il, z * il, w * il};
  }
  static Quat slerp(Quat a, Quat b, float t) {
    float dot = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w;
    if (dot < 0.0f) {
      b = {-b.x, -b.y, -b.z, -b.w};
      dot = -dot;
    }
    if (dot > 0.9995f) {
      return Quat{a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t,
                  a.z + (b.z - a.z) * t, a.w + (b.w - a.w) * t}
          .normalized();
    }
    float theta0 = std::acos(std::clamp(dot, -1.0f, 1.0f));
    float theta = theta0 * t;
    float s0 = std::cos(theta) - dot * std::sin(theta) / std::sin(theta0);
    float s1 = std::sin(theta) / std::sin(theta0);
    return {a.x * s0 + b.x * s1, a.y * s0 + b.y * s1, a.z * s0 + b.z * s1,
            a.w * s0 + b.w * s1};
  }
};

struct Mat4 {
  float m[16] = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
  static Mat4 identity() { return Mat4{}; }
  static Mat4 mul(const Mat4 &a, const Mat4 &b) {
    Mat4 r{};
    for (int c = 0; c < 4; ++c)
      for (int row = 0; row < 4; ++row) {
        r.m[c * 4 + row] = a.m[0 * 4 + row] * b.m[c * 4 + 0] +
                           a.m[1 * 4 + row] * b.m[c * 4 + 1] +
                           a.m[2 * 4 + row] * b.m[c * 4 + 2] +
                           a.m[3 * 4 + row] * b.m[c * 4 + 3];
      }
    return r;
  }
  static Mat4 fromTRS(const Vec3 &t, const Quat &q, const Vec3 &s) {
    Mat4 r{};
    float xx = q.x * q.x, yy = q.y * q.y, zz = q.z * q.z;
    float xy = q.x * q.y, xz = q.x * q.z, yz = q.y * q.z;
    float wx = q.w * q.x, wy = q.w * q.y, wz = q.w * q.z;
    r.m[0] = (1 - 2 * (yy + zz)) * s.x;
    r.m[1] = (2 * (xy + wz)) * s.x;
    r.m[2] = (2 * (xz - wy)) * s.x;
    r.m[3] = 0;
    r.m[4] = (2 * (xy - wz)) * s.y;
    r.m[5] = (1 - 2 * (xx + zz)) * s.y;
    r.m[6] = (2 * (yz + wx)) * s.y;
    r.m[7] = 0;
    r.m[8] = (2 * (xz + wy)) * s.z;
    r.m[9] = (2 * (yz - wx)) * s.z;
    r.m[10] = (1 - 2 * (xx + yy)) * s.z;
    r.m[11] = 0;
    r.m[12] = t.x;
    r.m[13] = t.y;
    r.m[14] = t.z;
    r.m[15] = 1;
    return r;
  }
  static Mat4 perspective(float fovYRad, float aspect, float zn, float zf) {
    Mat4 r{};
    std::memset(r.m, 0, sizeof(r.m));
    float f = 1.0f / std::tan(fovYRad * 0.5f);
    r.m[0] = f / std::max(aspect, 0.05f);
    r.m[5] = f;
    r.m[10] = (zf + zn) / (zn - zf);
    r.m[11] = -1.0f;
    r.m[14] = (2.0f * zf * zn) / (zn - zf);
    return r;
  }
  static Mat4 lookDir(const Vec3 &eye, const Vec3 &forward, const Vec3 &up) {
    Vec3 f = forward.normalized();
    Vec3 s = f.cross(up).normalized();
    if (s.len() < 1e-4f)
      s = {1, 0, 0};
    Vec3 u = s.cross(f);
    Mat4 r = identity();
    r.m[0] = s.x;
    r.m[4] = s.y;
    r.m[8] = s.z;
    r.m[1] = u.x;
    r.m[5] = u.y;
    r.m[9] = u.z;
    r.m[2] = -f.x;
    r.m[6] = -f.y;
    r.m[10] = -f.z;
    r.m[12] = -s.dot(eye);
    r.m[13] = -u.dot(eye);
    r.m[14] = f.dot(eye);
    return r;
  }
};

struct ByteReader {
  const uint8_t *data;
  size_t size, pos = 0;
  template <typename T> T read() {
    if (pos + sizeof(T) > size)
      throw std::runtime_error("KSWM truncated");
    T v{};
    std::memcpy(&v, data + pos, sizeof(T));
    pos += sizeof(T);
    return v;
  }
  std::string readStr() {
    uint16_t n = read<uint16_t>();
    if (n > size - pos)
      throw std::runtime_error("KSWM string truncated");
    std::string s(reinterpret_cast<const char *>(data + pos), n);
    pos += n;
    return s;
  }
  void readBytes(void *dst, size_t n) {
    if (n > size - pos)
      throw std::runtime_error("KSWM bytes truncated");
    if (n)
      std::memcpy(dst, data + pos, n);
    pos += n;
  }
};

struct Vertex {
  float px, py, pz;
  float nx, ny, nz;
  float u, v;
  uint16_t j[4];
  uint8_t w[4];
  uint8_t c[4];
};
static_assert(sizeof(Vertex) == 48, "Vertex layout mismatch");

struct Joint {
  int32_t parent = -1;
  Vec3 restT;
  Quat restR;
  Vec3 restS{1, 1, 1};
  Mat4 ibm;
  std::string name;
};

struct Material {
  int32_t diffuseTex = -1;
  int32_t normalTex = -1;
  float baseColor[4] = {1, 1, 1, 1};
  float roughness = 0.65f;
  float metallic = 0.0f;
  uint8_t alphaMode = 0;
  uint8_t flags = 0; // 1=dbl, 2=face, 4=hair, 8=weapon, 16=eye, 32=eyebrow
};

struct MorphDelta {
  uint32_t vertIdx;
  float dx, dy, dz;
  float nx, ny, nz;
};

struct MorphTarget {
  uint32_t primIdx;
  std::string name;
  std::vector<MorphDelta> deltas;
};

struct Primitive {
  int32_t materialIdx = 0;
  uint32_t flags = 0; // 1=weapon, 2=face, 4=eyebrow
  std::vector<Vertex> restVerts;
  std::vector<Vertex> workVerts;
  std::vector<uint16_t> indices;
  GLuint vao = 0, vbo = 0, ibo = 0;
  GLsizei indexCount = 0;
  bool dirtyVerts = false;
};

struct AnimChannel {
  uint16_t jointIdx = 0;
  uint8_t path = 0; // translation, rotation, scale, morph weight
  std::vector<int16_t> rotations;
  std::vector<float> values;
};

struct AnimClip {
  std::string name;
  float duration = 4.0f;
  bool loop = false, weapons = false, tape = false, settle = false;
  int continuation = -1;
  bool inferredIdle = false;
  float joinSeconds = .24f;
  std::vector<AnimChannel> channels;
};

struct ModelCam {
  float x = 0, y = 1.1f, z = 2.2f;
  float yaw = 0, pitch = -3, roll = 0;
  float focalMm = 45.0f;
};

struct Pose {
  std::vector<Vec3> T;
  std::vector<Quat> R;
  std::vector<Vec3> S;
  std::vector<float> weights;
  void resize(size_t n) {
    T.resize(n);
    R.resize(n);
    S.resize(n);
  }
};

static inline float lerpF(float a, float b, float t) { return a + (b - a) * t; }
static inline float lerpAngleDeg(float a, float b, float t) {
  float d = std::fmod(b - a + 540.0f, 360.0f) - 180.0f;
  return a + d * t;
}
static inline float smooth01(float x) {
  x = std::clamp(x, 0.0f, 1.0f);
  return x * x * (3.0f - 2.0f * x);
}

static GLuint compileShader(GLenum type, const char *src) {
  GLuint s = glCreateShader(type);
  glShaderSource(s, 1, &src, nullptr);
  glCompileShader(s);
  GLint ok = 0;
  glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
  if (!ok) {
    char log[2048] = {};
    glGetShaderInfoLog(s, sizeof(log), nullptr, log);
    glDeleteShader(s);
    throw std::runtime_error(std::string("3D shader: ") + log);
  }
  return s;
}

static GLuint link3d(const char *vs, const char *fs) {
  GLuint v = compileShader(GL_VERTEX_SHADER, vs);
  GLuint f = compileShader(GL_FRAGMENT_SHADER, fs);
  GLuint p = glCreateProgram();
  glAttachShader(p, v);
  glAttachShader(p, f);
  glDeleteShader(v);
  glDeleteShader(f);
  glLinkProgram(p);
  GLint ok = 0;
  glGetProgramiv(p, GL_LINK_STATUS, &ok);
  if (!ok) {
    char log[2048] = {};
    glGetProgramInfoLog(p, sizeof(log), nullptr, log);
    glDeleteProgram(p);
    throw std::runtime_error(std::string("3D link: ") + log);
  }
  return p;
}

static const char *BG_VS = R"(#version 300 es
out vec2 vUv;
void main() {
  const vec2 p[3] = vec2[](vec2(-1.0, -1.0), vec2(3.0, -1.0), vec2(-1.0, 3.0));
  vUv = p[gl_VertexID] * 0.5 + 0.5;
  gl_Position = vec4(p[gl_VertexID], 0.9999, 1.0);
})";

static const char *BG_FS = R"(#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform vec3 uBgColor;
uniform float uVignette;
uniform float uTime;
uniform float uAspect;
uniform float uBokeh;
uniform vec2 uShift;

void main() {
  vec2 centered = (vUv - 0.5) * vec2(uAspect, 1.0);
  float dist = length(centered);
  // Screen-printed diagonal bands, broken halo and halftone texture.
  vec2 q = centered + uShift;
  float d = q.y - q.x * 0.48;
  float aa = max(fwidth(d),0.0003);
  vec3 accent = vec3(1.0,0.67,0.26);
  vec3 col = uBgColor * (0.46 + 0.50*vUv.y);
  float band = 1.0 - smoothstep(.204,.204+aa,abs(d-.055));
  col += band * (uBgColor*.5+vec3(.028,.036,.05));
  float dots = length(fract(q*112.)-.5);
  col += (1.-smoothstep(.10,.10+aa*90.,dots)) * .12 * smoothstep(.07,.34,abs(d));
  float line = abs(abs(d-.055)-.22);
  col += (1.-smoothstep(.001,.001+aa,line))*accent*.40;
  vec2 radial=q-vec2(0.,.18);
  float r=length(radial);
  float ring=1.-smoothstep(.012,.012+aa,abs(r-.244));
  float cut=smoothstep(.03,.033,abs(d-.18));
  col+=ring*cut*mix(accent,vec3(1.),step(.18,d))*.62;
  col+=vec3(.16,.21,.28)*exp(-8.*dot(radial,radial));
  float drift=fract(q.y*3.0-uTime*.12+floor(q.x*20.)*.61);
  float sparks=1.-smoothstep(.001,.004,abs(fract((q.x+.12*q.y)*20.)-.5)*.05);
  col+=accent*sparks*(1.-smoothstep(.0,.07,drift))*uBokeh*.55;
  col*=1.-uVignette*smoothstep(.22,.61,dist);
  fragColor=vec4(col,1.);
})";

static const char *SKIN_VS = R"(#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNorm;
layout(location = 2) in vec2 aUv;
layout(location = 3) in uvec4 aJoints;
layout(location = 4) in vec4 aWeights;
layout(location = 5) in vec4 aColor;

uniform mat4 uViewProj;
uniform sampler2D uBones;
uniform float uOutlineWidth;
uniform float uModelRotY;

out vec3 vWorldPos;
out vec3 vWorldNorm;
out vec2 vUv;
out vec4 vColor;

mat4 loadBone(uint idx) {
  int y = int(idx);
  return mat4(
    texelFetch(uBones, ivec2(0, y), 0),
    texelFetch(uBones, ivec2(1, y), 0),
    texelFetch(uBones, ivec2(2, y), 0),
    texelFetch(uBones, ivec2(3, y), 0)
  );
}

void main() {
  // A zero byte weight contributes no transform. Avoid four texel fetches per unused slot.
  mat4 skin = loadBone(aJoints.x) * aWeights.x;
  if (aWeights.y != 0.) skin += loadBone(aJoints.y) * aWeights.y;
  if (aWeights.z != 0.) skin += loadBone(aJoints.z) * aWeights.z;
  if (aWeights.w != 0.) skin += loadBone(aJoints.w) * aWeights.w;
  vec4 p = skin * vec4(aPos, 1.0);
  vec3 n = normalize(mat3(skin) * aNorm);
  float c = cos(uModelRotY), s = sin(uModelRotY);
  mat3 ry = mat3(c, 0.0, -s, 0.0, 1.0, 0.0, s, 0.0, c);
  p.xyz = ry * p.xyz;
  n = normalize(ry * n);
  if (uOutlineWidth > 0.0) {
    p.xyz += n * uOutlineWidth;
  }
  vWorldPos = p.xyz;
  vWorldNorm = n;
  vUv = aUv;
  vColor = aColor;
  gl_Position = uViewProj * p;
})";

static const char *SKIN_FS = R"(#version 300 es
precision highp float;
in vec3 vWorldPos;
in vec3 vWorldNorm;
in vec2 vUv;
in vec4 vColor;
out vec4 fragColor;

uniform sampler2D uTexD;
uniform sampler2D uTexN;
uniform int uHasD;
uniform int uHasN;
uniform vec4 uBaseColor;
uniform vec3 uCamPos;
uniform vec3 uLightDir;
uniform vec3 uBgColor;
uniform float uRoughness;
uniform float uRimIntensity;
uniform float uToonThreshold;
uniform float uShadowWarmth;
uniform float uSpecularStrength;
uniform float uAmbientLift;
uniform int uIsFace;
uniform int uIsEye;
uniform int uIsHair;
uniform int uAlphaMode;
uniform int uIsOutline;

vec3 perturbNormal(vec3 N, vec3 pos, vec2 uv) {
  // ZZZ _N maps store tangent-space XY in R/G (B ~ 0.5, not Z).
  vec2 nxy = (texture(uTexN, uv).xy * 2.0 - 1.0) * 0.48;
  float nz = sqrt(max(0.0, 1.0 - dot(nxy, nxy)));
  vec3 mapN = vec3(nxy, nz);
  vec3 Q1 = dFdx(pos);
  vec3 Q2 = dFdy(pos);
  vec2 st1 = dFdx(uv);
  vec2 st2 = dFdy(uv);
  float det = st1.x * st2.y - st1.y * st2.x;
  if (abs(det) < 1e-8) return N;
  float invDet = 1.0 / det;
  vec3 T = (Q1 * st2.y - Q2 * st1.x) * invDet;
  vec3 B = (-Q1 * st2.x + Q2 * st1.y) * invDet;
  // Gram-Schmidt orthogonalize T against N
  T = T - N * dot(N, T);
  float tLen = length(T);
  float bLen = length(B);
  if (tLen < 1e-5 || bLen < 1e-5) return N;
  T /= tLen;
  B /= bLen;
  return normalize(mat3(T, B, N) * mapN);
}

void main() {
  if (uIsOutline != 0) {
    vec3 ink = vec3(.10,.065,.10);
    fragColor = vec4(ink, 1.0);
    return;
  }

  vec4 albedo = uHasD != 0 ? texture(uTexD, vUv) * uBaseColor : uBaseColor;
  if (uAlphaMode == 1 && albedo.a < 0.35) discard;
  if (uAlphaMode == 2 && albedo.a < 0.08) discard;
  vec3 N = normalize(vWorldNorm);
  if (!gl_FrontFacing) N = -N;
  if (uHasN != 0 && uIsFace == 0 && uIsEye == 0) {
    N = perturbNormal(N, vWorldPos, vUv);
  }
  vec3 V = normalize(uCamPos - vWorldPos);
  vec3 L = normalize(uLightDir);

  vec3 base = mix(vec3(dot(albedo.rgb,vec3(.2126,.7152,.0722))),albedo.rgb,1.15);
  // Soft shadow tint: negative = cool lavender/blue, positive = warm peach/rose
  vec3 shadowCool = vec3(0.62, 0.65, 0.86);
  vec3 shadowWarm = vec3(0.94, 0.68, 0.70);
  vec3 shadowTint = mix(shadowCool, shadowWarm, clamp(uShadowWarmth * 0.5 + 0.5, 0.0, 1.0));
  vec3 envTint = mix(vec3(1.0), uBgColor * 1.35 + vec3(0.32), 0.07);

  if (uIsEye != 0) {
    vec3 col = base * (0.98 + 0.12 * uAmbientLift);
    float fres = pow(1.0 - max(dot(N, V), 0.0), 3.0);
    col += envTint * fres * 0.10 * uRimIntensity;
    fragColor = vec4(col, albedo.a);
    return;
  }

  float ndl = dot(N, L);
  float shade;
  if (uIsFace != 0) {
    // Ultra-soft anime face ramp so skin never gets harsh nose shadows
    float faceNdl = ndl * 0.5 + 0.5;
    shade = smoothstep(uToonThreshold * 0.55, uToonThreshold * 0.55 + 0.42, faceNdl);
    shade = mix(0.89, 1.06, shade);
  } else {
    float wrap = ndl * 0.5 + 0.5;
    shade = smoothstep(uToonThreshold - 0.035, uToonThreshold + 0.06, wrap);
    shade = mix(0.62, 1.05, shade);
  }

  vec3 litColor = mix(base * shadowTint * 0.92, base * 1.03, clamp((shade - 0.6) / 0.45, 0.0, 1.0));
  litColor *= envTint;
  // Ambient lift
  litColor = mix(litColor, base * 1.05, clamp(uAmbientLift * 0.35, 0.0, 0.6));

  // Specular highlight
  vec3 H = normalize(L + V);
  float ndh = max(dot(N, H), 0.0);
  float shin = uIsHair != 0 ? 28.0 : mix(64.0, 12.0, uRoughness);
  float spec = pow(ndh, shin);
  if (uIsHair != 0) {
    spec = smoothstep(0.32, 0.68, spec) * 0.12;
  } else if (uIsFace != 0) {
    spec = 0.0;
  } else {
    spec *= (1.0 - uRoughness * 0.65) * 0.32;
  }
  litColor += vec3(1.0, 0.97, 0.95) * spec * uSpecularStrength;

  // Rim light tinted softly with background hue
  float rim = pow(1.0 - max(dot(N, V), 0.0), 3.2);
  float rimMask = uIsFace != 0 ? 0.35 : 1.0;
  vec3 rimColor = mix(vec3(1.0, 0.76, 0.44), uBgColor * 2.2 + vec3(0.35), 0.35);
  litColor += rimColor * smoothstep(0.28, 0.85, rim) * uRimIntensity * 0.60 * rimMask;

  fragColor = vec4(litColor, albedo.a);
})";

struct ModelRenderer {
  std::vector<Joint> joints;
  std::vector<Material> materials;
  std::vector<Primitive> primitives;
  std::vector<MorphTarget> morphs;
  std::vector<AnimClip> clips;
  std::vector<GLuint> textures;

  GLuint bgProg = 0, skinProg = 0, boneTex = 0;
  std::vector<Mat4> globalMats;
  std::vector<float> boneTexData;
  Pose poseA, poseB, blendPose, restPose, previousPose;
  std::vector<uint8_t> jointChanged;
  bool skeletonReady = false;
  std::vector<float> morphWeights;

  // Smooth Lock <-> Home transition state
  bool initializedCam = false;
  ModelCam activeCam;
  float time = 0.0f;
  float animTime = 0.0f;
  int currentAnim = -1, requestedAnim = -1;
  bool returnToIdle = false;
  bool repeatAction = false, equipping = false, stowing = false;
  bool settling = false;
  int outgoing = -1;
  float outgoingTime = 0.f;
  float blendT = 1.f, blendDuration = .45f;
  float tiltX = 0, tiltY = 0, neutralX = 0, neutralY = 0;
  bool calibrated = false;
  ModelCam startCam;
  Vec3 tracking;
  int headJoint = -1;
  bool generic = false;
  bool lastLocked = false;
  float progress = 1.f;

  // Cached uniform locations
  GLint bg_shift = -1;
  GLint bg_color = -1, bg_vig = -1, bg_time = -1, bg_aspect = -1, bg_bokeh = -1;
  GLint sk_vp = -1, sk_bones = -1, sk_outline = -1, sk_rotY = -1;
  GLint sk_texD = -1, sk_texN = -1, sk_hasD = -1, sk_hasN = -1, sk_base = -1;
  GLint sk_cam = -1, sk_light = -1, sk_bg = -1, sk_rough = -1, sk_rim = -1;
  GLint sk_toon = -1, sk_warm = -1, sk_spec = -1, sk_amb = -1;
  GLint sk_face = -1, sk_eye = -1, sk_hair = -1, sk_alpha = -1, sk_isOut = -1;

  // Touch drag orbit preview offset (decays softly when released)
  float dragYaw = 0, dragPitch = 0;

  void resetPose(Pose &p) const {
    size_t n = joints.size();
    p.resize(n);
    for (size_t i = 0; i < n; ++i) {
      p.T[i] = joints[i].restT;
      p.R[i] = joints[i].restR;
      p.S[i] = joints[i].restS;
    }
    p.weights.assign(morphs.size(), 0.f);
  }

  void sampleClip(const AnimClip &clip, float t, Pose &out) const {
    out = restPose;
    float phase = std::clamp(t / clip.duration, 0.f, 1.f);
    for (const auto &ch : clip.channels) {
      int j = ch.jointIdx;
      int stride = ch.path == 3 ? 1 : 3;
      int n =
          ch.path == 1 ? ch.rotations.size() / 4 : ch.values.size() / stride;
      float pos = phase * (n - 1);
      int a = int(pos), b = std::min(a + 1, n - 1);
      float f = pos - a;
      if (ch.path == 1) {
        auto rot = [&](int k) {
          auto v = &ch.rotations[k * 4];
          return Quat(v[0], v[1], v[2], v[3]).normalized();
        };
        out.R[j] = Quat::slerp(rot(a), rot(b), f);
      } else {
        auto component = [&](int k) {
          return lerpF(ch.values[a * stride + k], ch.values[b * stride + k], f);
        };
        if (ch.path == 3)
          out.weights[j] = component(0);
        else
          (ch.path == 0 ? out.T : out.S)[j] = {component(0), component(1),
                                               component(2)};
      }
    }
    if (generic)
      return;
    // Keep root motion inside a portrait wallpaper, preserving local movement.
    auto &root = out.T[0];
    root.x = 0.12f * std::tanh(root.x / 0.12f);
    root.z = 0.18f * std::tanh(root.z / 0.18f);
    // Ease into the portrait limits instead of stopping mid-jump.
    if (root.y > 0.95f)
      root.y = .95f + .11f * std::tanh((root.y - .95f) / .11f);
    if (root.y < 0.55f)
      root.y = .55f - .20f * std::tanh((.55f - root.y) / .20f);
  }

  void parse(const uint8_t *modelBytes, size_t modelSize, size_t imageCount) {
    auto require = [](bool ok) {
      if (!ok)
        throw std::runtime_error("Invalid character package");
    };
    require(modelBytes && modelSize <= 128u * 1024 * 1024);
    ByteReader r{modelBytes, modelSize, 0};
    char magic[4];
    r.readBytes(magic, 4);
    if (std::memcmp(magic, "KSWM", 4) != 0)
      throw std::runtime_error("Invalid KSWM magic");
    uint32_t ver = r.read<uint32_t>();
    generic = ver == 4;
    if (ver != 2 && ver != 3 && !generic)
      throw std::runtime_error("Unsupported KSWM version");
    uint32_t numJoints = r.read<uint32_t>();
    uint32_t numMaterials = r.read<uint32_t>();
    uint32_t numPrims = r.read<uint32_t>();
    uint32_t numTex = r.read<uint32_t>();
    uint32_t numMorphs = r.read<uint32_t>();
    uint32_t numClips = r.read<uint32_t>();

    require(numJoints >= 1 && numJoints <= 2048 && numMaterials >= 1 &&
            numMaterials <= 256 && numPrims >= 1 && numPrims <= 512 &&
            numTex <= 32 && numTex == imageCount && numMorphs <= 2048 &&
            numClips >= 1 && numClips <= 512);
    uint64_t totalVerts = 0, totalChannels = 0;
    // Skip texture path strings (loaded from Kotlin bitmaps)
    for (uint32_t i = 0; i < numTex; ++i)
      (void)r.readStr();

    joints.resize(numJoints);
    for (uint32_t i = 0; i < numJoints; ++i) {
      Joint &j = joints[i];
      j.parent = r.read<int32_t>();
      r.readBytes(&j.restT, 12);
      r.readBytes(&j.restR, 16);
      r.readBytes(&j.restS, 12);
      r.readBytes(&j.ibm.m[0], 64);
      j.name = r.readStr();
      require(j.parent >= -1 && j.parent < int(i));
      if (j.name == "Bip001 Head" || j.name == "Head" ||
          j.name == "mixamorig:Head")
        headJoint = i;
    }
    globalMats.resize(numJoints);
    materials.resize(numMaterials);
    for (uint32_t i = 0; i < numMaterials; ++i) {
      Material &m = materials[i];
      m.diffuseTex = r.read<int32_t>();
      m.normalTex = r.read<int32_t>();
      r.readBytes(m.baseColor, 16);
      m.roughness = r.read<float>();
      m.metallic = r.read<float>();
      m.alphaMode = r.read<uint8_t>();
      m.flags = r.read<uint8_t>();
    }

    primitives.resize(numPrims);
    for (uint32_t i = 0; i < numPrims; ++i) {
      Primitive &p = primitives[i];
      p.materialIdx = r.read<int32_t>();
      p.flags = r.read<uint32_t>();
      uint32_t nv = r.read<uint32_t>();
      uint32_t ni = r.read<uint32_t>();
      totalVerts += nv;
      require(totalVerts <= 600000 && nv && nv <= 65535 && ni && ni % 3 == 0 &&
              ni <= 4000000 && p.materialIdx >= 0 &&
              p.materialIdx < int(numMaterials));
      p.restVerts.resize(nv);
      r.readBytes(p.restVerts.data(), nv * sizeof(Vertex));
      for (const auto &v : p.restVerts) {
        for (auto id : v.j)
          require(id < numJoints);
        require(std::isfinite(v.px) && std::isfinite(v.py) &&
                std::isfinite(v.pz));
      }
      p.indices.resize(ni);
      r.readBytes(p.indices.data(), ni * sizeof(uint16_t));
      for (auto index : p.indices)
        require(index < nv);
    }

    morphs.resize(numMorphs);
    for (uint32_t i = 0; i < numMorphs; ++i) {
      MorphTarget &mt = morphs[i];
      mt.primIdx = r.read<uint32_t>();
      mt.name = r.readStr();
      uint32_t nd = r.read<uint32_t>();
      require(mt.primIdx < numPrims &&
              nd <= primitives[mt.primIdx].restVerts.size());
      mt.deltas.resize(nd);
      r.readBytes(mt.deltas.data(), nd * sizeof(MorphDelta));
      if (mt.primIdx < primitives.size() &&
          primitives[mt.primIdx].workVerts.empty()) {
        primitives[mt.primIdx].workVerts = primitives[mt.primIdx].restVerts;
      }
    }
    morphWeights.assign(morphs.size(), 0.0f);
    resetPose(restPose);

    clips.resize(numClips);
    for (uint32_t i = 0; i < numClips; ++i) {
      AnimClip &c = clips[i];
      c.name = r.readStr();
      c.settle = c.name.find("Idle") != std::string::npos;
      c.duration = r.read<float>();
      uint32_t nc = r.read<uint32_t>();
      if (ver >= 3) {
        const auto flags = r.read<uint8_t>();
        c.loop = flags & 1;
        c.weapons = flags & 2;
        c.tape = flags & 4;
      } else
        c.loop = c.name.find("_Loop") != std::string::npos;
      totalChannels += nc;
      require(totalChannels <= 400000 && nc <= numJoints * 3 + numMorphs &&
              std::isfinite(c.duration) && c.duration >= .001f &&
              c.duration <= 600.f);
      c.channels.resize(nc);
      for (uint32_t j = 0; j < nc; ++j) {
        AnimChannel &ch = c.channels[j];
        ch.jointIdx = r.read<uint16_t>();
        ch.path = r.read<uint8_t>();
        uint32_t nk = r.read<uint32_t>();
        if (!nk || nk > 36001 || ch.path > 3 ||
            ch.jointIdx >= (ch.path == 3 ? numMorphs : numJoints))
          throw std::runtime_error("Invalid model track");
        if (ch.path == 1) {
          ch.rotations.resize(nk * 4);
          r.readBytes(ch.rotations.data(),
                      ch.rotations.size() * sizeof(int16_t));
        } else {
          ch.values.resize(nk * (ch.path == 3 ? 1 : 3));
          r.readBytes(ch.values.data(), ch.values.size() * sizeof(float));
          for (auto v : ch.values)
            require(std::isfinite(v));
        }
      }
    }
    require(r.pos == r.size);
    if (clips.empty())
      throw std::runtime_error("Missing animation clips");

    // Only legacy models lack a scene program. KSWM4 resolves its edges
    // when the accompanying scene.frag has been loaded.
    if (!generic)
      for (auto &c : clips)
        if (!c.loop)
          resolveLink(c, -2, ver >= 3);
  }

  void resolveLink(AnimClip &c, int next, bool matchPose) {
    c.joinSeconds = .24f;
    c.inferredIdle = false;
    if (next == -2) {
      if (c.loop)
        return;
      next = legacy::next(c.name, c.inferredIdle,
                          [this](const auto &n) { return named(n); });
    } else {
      c.loop = next >= 0 && &c == &clips[next];
    }
    c.continuation = next;
    if (next >= 0 && !c.loop && matchPose) {
      // Match authored endings without holding the last pose for a long fade.
      sampleClip(c, std::nextafter(c.duration, 0.f), poseA);
      sampleClip(clips[next], 0.f, poseB);
      const bool biped =
          std::any_of(joints.begin(), joints.end(), [](const auto &j) {
            return j.name.rfind("Bip001", 0) == 0;
          });
      float worst = 0;
      for (size_t i = 0; i < joints.size(); ++i) {
        if (biped && joints[i].name.rfind("Bip001", 0) != 0)
          continue;
        if (!biped && ((poseA.T[i] - poseB.T[i]).len() > .003f ||
                       (poseA.S[i] - poseB.S[i]).len() > .003f))
          worst = 1.f;
        auto a = poseA.R[i], b = poseB.R[i];
        worst = std::max(worst, 1.f - std::abs(a.x * b.x + a.y * b.y +
                                               a.z * b.z + a.w * b.w));
      }
      if (worst < .001f)
        c.joinSeconds = 0.f;
    }
  }

  DeviceStats stats;
  GLint sceneValues = -1, sceneSize = -1, sceneGyro = -1, sceneAccel = -1,
        sceneOrientation = -1, sceneLock = -1, sceneUnlock = -1;
  int sceneCount = 0;
  std::vector<int> clipGraph;
  bool declaredGraph = false, graphLoaded = false;
  void configureScene(const std::string &body, const std::vector<int> &routes) {
    if (!routes.empty() &&
        (routes.size() < 3 * clips.size() || routes.size() % 3))
      throw std::runtime_error("Invalid clip map");
    for (int index : routes)
      if (index < -2 || index >= int(clips.size()))
        throw std::runtime_error("Clip index");
    graphLoaded = true;
    clipGraph = routes;
    declaredGraph = !routes.empty() &&
                    std::find(routes.begin(), routes.begin() + 3 * clips.size(),
                              -2) == routes.begin() + 3 * clips.size();
    for (size_t i = 0; i < clips.size(); ++i) {
      int to = routes.empty() ? -2 : routes[i];
      if (to != -2 || generic)
        resolveLink(clips[i], to, true);
    }
    std::string fs = R"(#version 300 es
precision highp float;
precision highp int;
#define KSW_ANDROID 1
uniform vec4 iThermal,iBattery,iSystem;
uniform vec3 iResolution,iGyro,iAccel,iOrientation;
uniform float iTime,iLockScreen,iUnlocked;
uniform vec2 kswShift;
uniform vec3 kswValues[64];
out vec4 sceneOutput;
)" + body + "\nvoid main(){mainImage(sceneOutput,gl_FragCoord.xy);}";
    GLuint program = link3d(BG_VS, fs.c_str());
    glDeleteProgram(bgProg);
    bgProg = program;
    bg_color = bg_bokeh = bg_vig = bg_aspect = -1;
    bg_shift = glGetUniformLocation(program, "kswShift");
    bg_time = glGetUniformLocation(program, "iTime");
    sceneValues = glGetUniformLocation(program, "kswValues[0]");
    sceneSize = glGetUniformLocation(program, "iResolution");
    stats.cache(program);
    sceneGyro = glGetUniformLocation(program, "iGyro");
    sceneAccel = glGetUniformLocation(program, "iAccel");
    sceneOrientation = glGetUniformLocation(program, "iOrientation");
    sceneLock = glGetUniformLocation(program, "iLockScreen");
    sceneUnlock = glGetUniformLocation(program, "iUnlocked");
  }

  void init(const uint8_t *modelBytes, size_t modelSize,
            const std::vector<const void *> &texPixels,
            const std::vector<int> &texW, const std::vector<int> &texH,
            const std::vector<int> &texStride) {
    parse(modelBytes, modelSize, texPixels.size());
    size_t numJoints = joints.size();
    // Upload GL shaders
    bgProg = link3d(BG_VS, BG_FS);
    bg_shift = glGetUniformLocation(bgProg, "uShift");
    bg_color = glGetUniformLocation(bgProg, "uBgColor");
    bg_vig = glGetUniformLocation(bgProg, "uVignette");
    bg_time = glGetUniformLocation(bgProg, "uTime");
    bg_aspect = glGetUniformLocation(bgProg, "uAspect");
    bg_bokeh = glGetUniformLocation(bgProg, "uBokeh");

    skinProg = link3d(SKIN_VS, SKIN_FS);
    sk_vp = glGetUniformLocation(skinProg, "uViewProj");
    sk_bones = glGetUniformLocation(skinProg, "uBones");
    sk_outline = glGetUniformLocation(skinProg, "uOutlineWidth");
    sk_rotY = glGetUniformLocation(skinProg, "uModelRotY");
    sk_texD = glGetUniformLocation(skinProg, "uTexD");
    sk_texN = glGetUniformLocation(skinProg, "uTexN");
    sk_hasD = glGetUniformLocation(skinProg, "uHasD");
    sk_hasN = glGetUniformLocation(skinProg, "uHasN");
    sk_base = glGetUniformLocation(skinProg, "uBaseColor");
    sk_cam = glGetUniformLocation(skinProg, "uCamPos");
    sk_light = glGetUniformLocation(skinProg, "uLightDir");
    sk_bg = glGetUniformLocation(skinProg, "uBgColor");
    sk_rough = glGetUniformLocation(skinProg, "uRoughness");
    sk_rim = glGetUniformLocation(skinProg, "uRimIntensity");
    sk_toon = glGetUniformLocation(skinProg, "uToonThreshold");
    sk_warm = glGetUniformLocation(skinProg, "uShadowWarmth");
    sk_spec = glGetUniformLocation(skinProg, "uSpecularStrength");
    sk_amb = glGetUniformLocation(skinProg, "uAmbientLift");
    sk_face = glGetUniformLocation(skinProg, "uIsFace");
    sk_eye = glGetUniformLocation(skinProg, "uIsEye");
    sk_hair = glGetUniformLocation(skinProg, "uIsHair");
    sk_alpha = glGetUniformLocation(skinProg, "uAlphaMode");
    sk_isOut = glGetUniformLocation(skinProg, "uIsOutline");

    glUseProgram(skinProg);
    glUniform1i(sk_bones, 0);
    glUniform1i(sk_texD, 1);
    glUniform1i(sk_texN, 2);

    // Upload bone matrix texture (4 x numJoints RGBA32F)
    boneTexData.assign(numJoints * 16, 0.0f);
    glGenTextures(1, &boneTex);
    glBindTexture(GL_TEXTURE_2D, boneTex);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, 4, (GLsizei)numJoints, 0,
                 GL_RGBA, GL_FLOAT, boneTexData.data());

    // Upload textures (glTF top-left origin = NO row flip!)
    textures.resize(texPixels.size(), 0);
    for (size_t i = 0; i < texPixels.size(); ++i) {
      if (!texPixels[i])
        continue;
      glGenTextures(1, &textures[i]);
      glBindTexture(GL_TEXTURE_2D, textures[i]);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER,
                      GL_LINEAR_MIPMAP_LINEAR);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
      glPixelStorei(GL_UNPACK_ROW_LENGTH, texStride[i] / 4);
      glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, texW[i], texH[i], 0, GL_RGBA,
                   GL_UNSIGNED_BYTE, texPixels[i]);
      glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
      glGenerateMipmap(GL_TEXTURE_2D);
    }

    // Create VAOs/VBOs/IBOs
    for (auto &p : primitives) {
      glGenVertexArrays(1, &p.vao);
      glBindVertexArray(p.vao);
      glGenBuffers(1, &p.vbo);
      glBindBuffer(GL_ARRAY_BUFFER, p.vbo);
      const bool dynamicMorph = !p.workVerts.empty();
      glBufferData(GL_ARRAY_BUFFER, p.restVerts.size() * sizeof(Vertex),
                   p.restVerts.data(),
                   dynamicMorph ? GL_DYNAMIC_DRAW : GL_STATIC_DRAW);
      glGenBuffers(1, &p.ibo);
      glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, p.ibo);
      glBufferData(GL_ELEMENT_ARRAY_BUFFER, p.indices.size() * sizeof(uint16_t),
                   p.indices.data(), GL_STATIC_DRAW);

      glEnableVertexAttribArray(0);
      glVertexAttribPointer(0, 3, GL_FLOAT, GL_FALSE, sizeof(Vertex),
                            (void *)offsetof(Vertex, px));
      glEnableVertexAttribArray(1);
      glVertexAttribPointer(1, 3, GL_FLOAT, GL_FALSE, sizeof(Vertex),
                            (void *)offsetof(Vertex, nx));
      glEnableVertexAttribArray(2);
      glVertexAttribPointer(2, 2, GL_FLOAT, GL_FALSE, sizeof(Vertex),
                            (void *)offsetof(Vertex, u));
      glEnableVertexAttribArray(3);
      glVertexAttribIPointer(3, 4, GL_UNSIGNED_SHORT, sizeof(Vertex),
                             (void *)offsetof(Vertex, j));
      glEnableVertexAttribArray(4);
      glVertexAttribPointer(4, 4, GL_UNSIGNED_BYTE, GL_TRUE, sizeof(Vertex),
                            (void *)offsetof(Vertex, w));
      glEnableVertexAttribArray(5);
      glVertexAttribPointer(5, 4, GL_UNSIGNED_BYTE, GL_TRUE, sizeof(Vertex),
                            (void *)offsetof(Vertex, c));
      glBindVertexArray(0);
      p.indexCount = GLsizei(p.indices.size());
      std::vector<uint16_t>().swap(p.indices);
      if (!dynamicMorph)
        std::vector<Vertex>().swap(p.restVerts);
    }

    skeletonReady = false;
    previousPose.resize(numJoints);
    jointChanged.resize(numJoints);
    poseA.resize(numJoints);
    poseB.resize(numJoints);
    blendPose.resize(numJoints);
  }

  void updateMorphs(const Pose &pose) {
    if (morphs.empty())
      return;
    bool changed = false;
    for (size_t i = 0; i < morphs.size(); ++i) {
      float target = pose.weights[i];
      if (std::fabs(target - morphWeights[i]) > 0.005f) {
        morphWeights[i] = target;
        primitives[morphs[i].primIdx].dirtyVerts = true;
        changed = true;
      }
    }
    if (!changed)
      return;

    // Reset workVerts for morphed primitives
    for (auto &p : primitives) {
      if (p.dirtyVerts)
        p.workVerts = p.restVerts;
    }
    for (size_t i = 0; i < morphs.size(); ++i) {
      float w = morphWeights[i];
      if (std::fabs(w) <= 0.001f)
        continue;
      const auto &mt = morphs[i];
      if (!primitives[mt.primIdx].dirtyVerts)
        continue;
      auto &wv = primitives[mt.primIdx].workVerts;
      for (const auto &d : mt.deltas) {
        if (d.vertIdx < wv.size()) {
          wv[d.vertIdx].px += d.dx * w;
          wv[d.vertIdx].py += d.dy * w;
          wv[d.vertIdx].pz += d.dz * w;
          wv[d.vertIdx].nx += d.nx * w;
          wv[d.vertIdx].ny += d.ny * w;
          wv[d.vertIdx].nz += d.nz * w;
        }
      }
    }
    for (auto &p : primitives) {
      if (p.dirtyVerts) {
        glBindBuffer(GL_ARRAY_BUFFER, p.vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0, p.workVerts.size() * sizeof(Vertex),
                        p.workVerts.data());
        p.dirtyVerts = false;
      }
    }
  }

  void updateSkeleton(const Pose &pose) {
    size_t n = joints.size();
    // File validation guarantees that every parent precedes its children.
    // Compare exactly, so even subpixel camera and finger movements survive.
    size_t first = n, last = 0;
    for (size_t i = 0; i < n; ++i) {
      int p = joints[i].parent;
      jointChanged[i] =
          !skeletonReady || (p >= 0 && jointChanged[p]) ||
          std::memcmp(&pose.T[i], &previousPose.T[i], sizeof(Vec3)) ||
          std::memcmp(&pose.R[i], &previousPose.R[i], sizeof(Quat)) ||
          std::memcmp(&pose.S[i], &previousPose.S[i], sizeof(Vec3));
      if (!jointChanged[i])
        continue;
      first = std::min(first, i);
      last = i;
      previousPose.T[i] = pose.T[i];
      previousPose.R[i] = pose.R[i];
      previousPose.S[i] = pose.S[i];
      Mat4 local = Mat4::fromTRS(pose.T[i], pose.R[i], pose.S[i]);
      globalMats[i] =
          (p >= 0 && p < (int)i) ? Mat4::mul(globalMats[p], local) : local;
      Mat4 skin = Mat4::mul(globalMats[i], joints[i].ibm);
      std::memcpy(&boneTexData[i * 16], skin.m, 64);
    }
    skeletonReady = true;
    if (first == n)
      return;
    glBindTexture(GL_TEXTURE_2D, boneTex);
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, GLint(first), 4,
                    GLsizei(last - first + 1), GL_RGBA, GL_FLOAT,
                    boneTexData.data() + first * 16);
  }

  void drawPrimitive(const Primitive &p, bool outlinePass) {
    const Material &m = materials[p.materialIdx];
    if (outlinePass) {
      if (m.flags & (2 | 16 | 32))
        return; // facial openings must not grow a second black contour

    } else {

      glUniform4fv(sk_base, 1, m.baseColor);
      glUniform1f(sk_rough, m.roughness);
      glUniform1i(sk_face, (m.flags & 2) ? 1 : 0);
      glUniform1i(sk_eye, (m.flags & 16) ? 1 : 0);
      glUniform1i(sk_hair, (m.flags & 4) ? 1 : 0);
      glUniform1i(sk_alpha, m.alphaMode);

      bool hasD = m.diffuseTex >= 0 && m.diffuseTex < (int)textures.size() &&
                  textures[m.diffuseTex] != 0;
      bool hasN = m.normalTex >= 0 && m.normalTex < (int)textures.size() &&
                  textures[m.normalTex] != 0;
      glActiveTexture(GL_TEXTURE1);
      glBindTexture(GL_TEXTURE_2D, hasD ? textures[m.diffuseTex] : 0);
      glUniform1i(sk_hasD, hasD ? 1 : 0);

      glActiveTexture(GL_TEXTURE2);
      glBindTexture(GL_TEXTURE_2D, hasN ? textures[m.normalTex] : 0);
      glUniform1i(sk_hasN, hasN ? 1 : 0);
    }
    glBindVertexArray(p.vao);
    glDrawElements(GL_TRIANGLES, p.indexCount, GL_UNSIGNED_SHORT, nullptr);
  }

  // Cached per EGL context. Release old attachments on quality changes.
  // Even values select MSAA, bit zero adds a directional FXAA pass.
  GLuint fxProgram = 0, fxTexture = 0, resolveBuffer = 0;
  void prepareFX(int w, int h) {
    if (!fxProgram)
      fxProgram = link3d(BG_VS, R"(#version 300 es
precision highp float;
in vec2 vUv;
uniform highp sampler2D scene;
out vec4 color;
vec3 tap(vec2 uv) { return textureLod(scene, uv, 0.0).rgb; }
float luma(vec3 c) { return dot(c,vec3(.299,.587,.114)); }
void main() {
  vec2 px=1.0/vec2(textureSize(scene,0));
  color=textureLod(scene,vUv,0.0);
  float m=luma(color.rgb);
  float a=luma(tap(vUv-px)), b=luma(tap(vUv+vec2(px.x,-px.y)));
  float c=luma(tap(vUv+vec2(-px.x,px.y))), d=luma(tap(vUv+px));
  float lo=min(m,min(min(a,b),min(c,d)));
  float hi=max(m,max(max(a,b),max(c,d)));
  if (hi-lo < max(.03125,hi*.125)) return;
  vec2 dir=vec2(c+d-a-b,a+c-b-d);
  float bias=max((a+b+c+d)*.03125,.0078125);
  dir=clamp(dir/(min(abs(dir.x),abs(dir.y))+bias),-8.,8.)*px;
  vec3 inner=.5*(tap(vUv-dir/6.)+tap(vUv+dir/6.));
  vec3 outer=.5*inner+.25*(tap(vUv-dir*.5)+tap(vUv+dir*.5));
  float y=luma(outer);
  color.rgb=(y<lo || y>hi) ? inner : outer;
})");
    glGenTextures(1, &fxTexture);
    glBindTexture(GL_TEXTURE_2D, fxTexture);
    glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, w, h);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glBindTexture(GL_TEXTURE_2D, 0);
  }
  GLuint aaBuffer = 0, aaColor = 0, aaDepth = 0;
  int aaRequest = -1, aaW = 0, aaH = 0;
  void releaseAA() {
    glDeleteTextures(1, &fxTexture);
    glDeleteFramebuffers(1, &resolveBuffer);
    fxTexture = resolveBuffer = 0;
    glDeleteFramebuffers(1, &aaBuffer);
    glDeleteRenderbuffers(1, &aaDepth);
    glDeleteRenderbuffers(1, &aaColor);
    aaBuffer = aaDepth = aaColor = 0;
  }
  void prepareAA(int requested, int w, int h) {
    if (requested == aaRequest && w == aaW && h == aaH)
      return;
    aaRequest = requested;
    aaW = w;
    aaH = h;
    releaseAA();
    // At the home camera distance D16 quantizes several millimetres to
    // one depth value. Skin, lips and clothing must stay on D24 with MSAA.
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    GLint windowDepth = 0;
    glGetIntegerv(GL_DEPTH_BITS, &windowDepth);
    std::vector<GLint> choices;
    bool fx = (requested & 1) != 0;
    requested &= ~1;
    if (requested >= 2) {
      // GLES can round 2 samples up to 4. Pick matching counts for both
      // attachments and avoid requesting unsupported storage formats.
      auto supported = [](GLenum format) {
        GLint n = 0;
        glGetInternalformativ(GL_RENDERBUFFER, format, GL_NUM_SAMPLE_COUNTS, 1,
                              &n);
        std::vector<GLint> counts(n);
        if (n > 0)
          glGetInternalformativ(GL_RENDERBUFFER, format, GL_SAMPLES, n,
                                counts.data());
        return counts;
      };
      auto colors = supported(GL_RGBA8);
      auto depths = supported(GL_DEPTH_COMPONENT24);
      for (int n : colors)
        if (n >= 2 && n <= std::max(4, requested) &&
            std::find(depths.begin(), depths.end(), n) != depths.end())
          choices.push_back(n);
      std::sort(choices.begin(), choices.end(), [requested](int a, int b) {
        return (a <= requested) != (b <= requested) ? a <= requested : a > b;
      });
    }
    // If the EGL window only has D16, resolve a single-sample D24 FBO
    // even with AA disabled. Otherwise fall back to the window directly.
    if (windowDepth < 24 || fx)
      choices.push_back(0);
    for (int samples : choices) {
      glGenFramebuffers(1, &aaBuffer);
      glBindFramebuffer(GL_FRAMEBUFFER, aaBuffer);
      auto attach = [&](GLuint &rb, GLenum format, GLenum attachment) {
        glGenRenderbuffers(1, &rb);
        glBindRenderbuffer(GL_RENDERBUFFER, rb);
        glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, format, w,
                                         h);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, attachment, GL_RENDERBUFFER,
                                  rb);
      };
      if (fx) {
        prepareFX(w, h);
        if (samples) {
          glGenFramebuffers(1, &resolveBuffer);
          glBindFramebuffer(GL_FRAMEBUFFER, resolveBuffer);
        }
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                               GL_TEXTURE_2D, fxTexture, 0);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) !=
            GL_FRAMEBUFFER_COMPLETE) {
          releaseAA();
          continue;
        }
        glBindFramebuffer(GL_FRAMEBUFFER, aaBuffer);
      }
      if (!fx || samples)
        attach(aaColor, GL_RGBA8, GL_COLOR_ATTACHMENT0);
      attach(aaDepth, GL_DEPTH_COMPONENT24, GL_DEPTH_ATTACHMENT);
      glBindRenderbuffer(GL_RENDERBUFFER, 0);
      if (glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
        break;
      releaseAA();
    }
  }
  struct Sequence {
    std::vector<int> clips;
    int repeatFrom = -1;
  };
  Sequence sequences[2];
  int activeSequence = -1;
  size_t stepIndex = 0;

  void setSequence(bool locked, const std::vector<int> &ids, int from) {
    if (ids.size() > 64 || from < -1 || from >= int(ids.size()))
      throw std::runtime_error("Invalid sequence");
    for (int id : ids)
      if (id < 0 || id >= int(clips.size()))
        throw std::runtime_error("Invalid sequence clip");
    auto &seq = sequences[locked];
    if (seq.clips != ids && activeSequence == int(locked))
      activeSequence = -1;
    seq = {ids, from};
  }

  int pending = -1;
  bool finishAction = false;
  int named(const std::string &name) const {
    for (int i = 0; i < int(clips.size()); ++i)
      if (clips[i].name == name)
        return i;
    return -1;
  }
  int entryFor(int target) const {
    if (!clipGraph.empty() && clipGraph[clips.size() + target] != -2)
      return clipGraph[clips.size() + target];
    return legacy::entry(clips[target].name,
                         [this](const auto &n) { return named(n); });
  }
  int exitFor(int source) const {
    if (!clipGraph.empty() && clipGraph[2 * clips.size() + source] != -2)
      return clipGraph[2 * clips.size() + source];
    return legacy::exit(clips[source].name, animTime, clips[source].duration,
                        [this](const auto &n) { return named(n); });
  }
  // params layout (40 floats):
  // [0..2] bgR, bgG, bgB
  // [3..9] lockCam: x, y, z, yaw, pitch, roll, focalMm
  // [10..16] homeCam: x, y, z, yaw, pitch, roll, focalMm
  // [17] transitionSec
  // [18] lightYawDeg, [19] lightPitchDeg
  // [20] rimIntensity, [21] toonThreshold, [22] shadowWarmth
  // [23] specularStrength, [24] ambientLift, [25] outlineWidth
  // [26] vignetteStrength, [27] showWeapon (0/1), [28] bokehStrength
  // [29] modelRotYDeg
  // [30] parallax strength, [31] follow head
  // [32] MSAA, [33..34] Bezier ordinates, [35..36] arc offsets,
  // [37] pose fade time, [38] automatic request, [39] use transition clips
  void draw(const float *state, const float *params, int animation, int outW,
            int outH) {
    // Older KSWM4 imports can omit a scene program entirely.
    if (generic && !graphLoaded) {
      for (auto &c : clips)
        resolveLink(c, -2, true);
      graphLoaded = true;
    }
    bool still = state[25] > 0.5f;
    float dt = still ? 0.f : std::clamp(state[0], 0.0f, 0.5f);
    float realDt = still ? 5.f : state[1] > 0 ? 1.f / state[1] : dt;
    time += dt;
    bool isLocked = state[15] > 0.5f;
    animation = std::clamp(animation, 0, int(clips.size()) - 1);
    // -1: allow inferred idle, 0: repeat the selected chain, 1: raw clip.
    bool repeat = state[24] > 0.5f;
    bool idle = state[24] < -.5f;
    auto transition = [&](int next, float offset, float seconds, bool settle = false) {
      // A direct idle switch starts at the displayed pose, including a
      // partially blended pose on reversal. Authored action links keep moving.
      settling = settle && currentAnim >= 0 && currentAnim != next && seconds > 0.f;
      if (currentAnim >= 0) {
        // Advance the outgoing pose during a crossfade. On interruption keep
        // the displayed blend instead of jumping to either source clip.
        outgoing = !settling && blendT >= 1.f && animTime < clips[currentAnim].duration
                       ? currentAnim
                       : -1;
        outgoingTime = animTime;
        stowing = clips[currentAnim].weapons && !clips[next].weapons;
        equipping = !clips[currentAnim].weapons && clips[next].weapons;
        poseA = blendPose;
        blendT = seconds <= 0.f ? 1.f : 0.f;
        blendDuration = std::min(seconds, clips[next].duration * .38f);
      } else
        blendT = 1.f;
      currentAnim = next;
      animTime = offset;
    };
    const bool bridges = params[39] > .5f && !repeat && !still;
    const float fade = std::clamp(params[37], .05f, .8f);
    auto enter = [&](int target, float offset) {
      finishAction = false;
      int intro = bridges ? entryFor(target) : -1;
      if (intro == currentAnim && intro >= 0)
        intro = -1;
      pending = intro >= 0 ? target : -1;
      transition(intro >= 0 ? intro : target, offset, fade,
                 intro < 0 && offset == 0.f && clips[target].settle);
    };
    const bool changed = currentAnim < 0 || requestedAnim != animation ||
                         repeat != repeatAction || idle != returnToIdle ||
                         (pending >= 0 && !bridges);
    const auto &sequence = sequences[isLocked];
    if (!sequence.clips.empty()) {
      // Ordered steps are literal, including repeated IDs and authored loops.
      // One pass per step, no inferred entries, exits or idle substitutions.
      if (activeSequence != int(isLocked) || currentAnim < 0) {
        activeSequence = int(isLocked);
        stepIndex = 0;
        requestedAnim = pending = -1;
        finishAction = false;
        int first = sequence.clips.front();
        transition(first, 0, fade, clips[first].settle);
      } else {
        animTime += dt;
        while (animTime >= clips[currentAnim].duration) {
          float over = animTime - clips[currentAnim].duration;
          if (stepIndex + 1 < sequence.clips.size())
            ++stepIndex;
          else if (sequence.repeatFrom >= 0)
            stepIndex = size_t(sequence.repeatFrom);
          else {
            animTime = clips[currentAnim].duration;
            break;
          }
          int next = sequence.clips[stepIndex];
          if (currentAnim == next && clips[next].loop)
            animTime = over;
          else
            transition(next, over, next == clips[currentAnim].continuation
                                       ? std::min(fade, clips[currentAnim].joinSeconds)
                                       : fade);
        }
      }
    } else if (changed) {
      bool leavingSequence = activeSequence >= 0;
      activeSequence = -1;
      requestedAnim = animation;
      repeatAction = repeat;
      returnToIdle = idle;
      pending = -1;
      finishAction = false;
      const bool timed = !leavingSequence && bridges && params[38] > .5f && currentAnim >= 0 &&
                         isLocked == lastLocked && dt > 0.f;
      if (timed && !clips[currentAnim].loop) {
        // Keep playing the current action and any authored end clip.
        pending = animation;
        finishAction = true;
      } else if (timed && currentAnim != animation) {
        int route =
            declaredGraph
                ? -1
                : legacy::via(clips[currentAnim].name, clips[animation].name,
                              [this](const auto &n) { return named(n); });
        for (size_t i = 3 * clips.size(); i < clipGraph.size(); i += 3)
          if (clipGraph[i] == currentAnim && clipGraph[i + 1] == animation)
            route = clipGraph[i + 2];
        if (route < 0)
          route = exitFor(currentAnim);
        if (route >= 0 && route != animation) {
          pending = animation;
          transition(route, 0, fade);
        } else
          enter(animation, 0);
      } else if (leavingSequence || currentAnim < 0 || currentAnim != animation || repeat ||
                 !bridges)
        enter(animation, 0);
    } else {
      animTime += dt;
      const auto &clip = clips[currentAnim];
      if (animTime >= clip.duration) {
        float over = animTime - clip.duration;
        if (pending >= 0) {
          int next = clip.continuation;
          int ending = declaredGraph ? exitFor(currentAnim)
                                     : legacy::ending(clips, next);
          if (finishAction && ending >= 0 && ending != pending &&
              ending != currentAnim) {
            finishAction = false;
            transition(ending, over,
                       ending == next ? std::min(fade, clip.joinSeconds)
                                      : fade);
          } else if (next == pending || entryFor(pending) == currentAnim) {
            int dest = pending;
            pending = -1;
            finishAction = false;
            transition(dest, over,
                       next == dest ? std::min(fade, clip.joinSeconds) : .08f);
          } else
            enter(pending, over);
        } else if (clip.loop)
          animTime = std::fmod(animTime, clip.duration);
        else {
          // After a terminal clip (including an _End), restart the requested
          // action, not its last segment. Preserve explicit routes and loops.
          const bool restart = !repeat && !idle && clip.inferredIdle;
          int next = currentAnim;
          if (restart)
            next = requestedAnim;
          else if (!repeat && clip.continuation >= 0)
            next = clip.continuation;
          transition(next, std::fmod(over, clips[next].duration),
                     restart || next == currentAnim
                         ? fade
                         : std::min(fade, clip.joinSeconds));
        }
      }
    }
    blendT = std::min(1.f, blendT + realDt / std::max(.01f, blendDuration));
    float poseTime = animTime;
    if (settling && blendT < 1.f && animTime < blendDuration) {
      // Aim at a stable pose near the end of the fade. The time curve starts
      // at rest and joins normal playback with slope 1, without shifting the
      // clip clock, loop boundary, or playlist timing.
      float t = animTime / blendDuration;
      poseTime = blendDuration * (.8f + .2f * t * t * t * t * t);
    }
    sampleClip(clips[currentAnim], poseTime, blendT < 1.f ? poseB : blendPose);
    if (blendT < 1.f) {
      if (outgoing >= 0) {
        const auto &prev = clips[outgoing];
        outgoingTime += dt;
        if (prev.loop)
          outgoingTime = std::fmod(outgoingTime, prev.duration);
        sampleClip(prev, outgoingTime, poseA);
      }
      float w = smooth01(blendT);
      for (size_t i = 0; i < joints.size(); ++i) {
        if (stowing && joints[i].name.find("Wpn_") != std::string::npos) {
          blendPose.T[i] = poseA.T[i];
          blendPose.R[i] = poseA.R[i];
          const auto &name = joints[i].name;
          bool grip = name == "Skn_L_Wpn_01" || name == "Skn_R_Wpn_01";
          blendPose.S[i] = poseA.S[i] * (grip ? std::max(.001f, 1.f - w) : 1.f);
          continue;
        }
        if (equipping && joints[i].name.find("Wpn_") != std::string::npos) {
          // The unarmed rest pose parks the left blade a metre from its grip.
          // Always attach in the new hand-local space, even on the first frame.
          blendPose.T[i] = poseB.T[i];
          blendPose.R[i] = poseB.R[i];
          const auto &name = joints[i].name;
          bool grip = name == "Skn_L_Wpn_01" || name == "Skn_R_Wpn_01";
          blendPose.S[i] = poseB.S[i] * (grip ? std::max(.001f, w) : 1.f);
          continue;
        }
        blendPose.T[i] = poseA.T[i] * (1 - w) + poseB.T[i] * w;
        blendPose.R[i] = Quat::slerp(poseA.R[i], poseB.R[i], w);
        blendPose.S[i] = poseA.S[i] * (1 - w) + poseB.S[i] * w;
      }
      for (size_t i = 0; i < morphs.size(); ++i)
        blendPose.weights[i] = lerpF(poseA.weights[i], poseB.weights[i], w);
    }
    updateSkeleton(blendPose);
    updateMorphs(blendPose);

    // Smooth camera interpolation between Lock and Home
    ModelCam target{
        isLocked ? params[3] : params[10],
        isLocked ? params[4] : params[11],
        isLocked ? params[5] : params[12],
        isLocked ? params[6] : params[13],
        isLocked ? params[7] : params[14],
        isLocked ? params[8] : params[15],
        std::clamp(isLocked ? params[9] : params[16], 18.0f, 135.0f),
    };
    if (!initializedCam || lastLocked != isLocked) {
      startCam = initializedCam ? activeCam : target;
      progress = initializedCam ? 0.f : 1.f;
      initializedCam = true;
      lastLocked = isLocked;
    }
    progress = std::min(1.f, progress + realDt / std::max(0.15f, params[17]));
    float t = progress, u = 1.f - t;
    float k =
        3 * u * u * t * params[33] + 3 * u * t * t * params[34] + t * t * t;
    float arc = 4.f * k * (1.f - k);
    activeCam.x = lerpF(startCam.x, target.x, k) + params[35] * arc;
    activeCam.y = lerpF(startCam.y, target.y, k) + params[36] * arc;
    activeCam.z = lerpF(startCam.z, target.z, k);
    activeCam.yaw = lerpAngleDeg(startCam.yaw, target.yaw, k);
    activeCam.pitch = lerpF(startCam.pitch, target.pitch, k);
    activeCam.roll = lerpAngleDeg(startCam.roll, target.roll, k);
    activeCam.focalMm = lerpF(startCam.focalMm, target.focalMm, k);

    // Integrate angular velocity, correcting drift against gravity.
    Vec3 gravity(state[9], state[10], state[11]);
    if (!calibrated && gravity.len() > 8.f) {
      neutralX = gravity.x;
      neutralY = gravity.z;
      calibrated = true;
    }
    float correction = 1.f - std::exp(-5.f * realDt);
    tiltX = std::clamp(lerpF(tiltX + state[7] * realDt,
                             calibrated ? (neutralX - gravity.x) * .1f : 0.f,
                             correction),
                       -.45f, .45f);
    tiltY = std::clamp(lerpF(tiltY + state[6] * realDt,
                             calibrated ? (gravity.z - neutralY) * .1f : 0.f,
                             correction),
                       -.45f, .45f);
    float shift = params[30] * activeCam.z / activeCam.focalMm;
    Vec3 eye(activeCam.x + (tiltX + (state[17] - .5f)) * shift,
             activeCam.y + tiltY * shift, activeCam.z);
    if (headJoint >= 0 && params[31] > 0.5f) {
      const float *h = globalMats[headJoint].m;
      float angle = params[29] * DEG2RAD;
      float close =
          std::clamp((activeCam.focalMm / activeCam.z - 12.f) / 14.f, 0.f, 1.f);
      auto deadZone = [](float v, float radius) {
        return v - std::clamp(v, -radius, radius);
      };
      // Follow lateral motion in the same frame. A delayed dead zone used
      // to pan back after the body stopped, reversing its screen direction.
      float lateral = h[12] * std::cos(angle) + h[14] * std::sin(angle);
      Vec3 goal(
          lateral - std::clamp(.38f * lateral, -.06f, .06f),
          deadZone(h[13] - 1.35f, .05f) * close,
          deadZone(h[14] * std::cos(angle) - h[12] * std::sin(angle), .08f) *
              close);
      // Pull back during flips, and bound lag even on slower devices.
      float action = std::clamp((1.23f - h[13]) * 1.8f, 0.f, 1.f);
      goal.z += action * .65f * close;
      goal.y += action * .16f * close;
      float follow = time <= dt ? 1.f : 1.f - std::exp(-realDt * 17.f);
      tracking = tracking * (1 - follow) + goal * follow;
      tracking.x = goal.x;
      tracking.y = std::clamp(tracking.y, goal.y - .10f, goal.y + .10f);
      tracking.z = std::max(tracking.z, goal.z - .15f);
      eye = eye + tracking;
    }
    float yawRad = (activeCam.yaw + dragYaw) * DEG2RAD;
    float pitchRad =
        std::clamp(activeCam.pitch + dragPitch, -85.0f, 85.0f) * DEG2RAD;
    float rollRad = activeCam.roll * DEG2RAD;
    Vec3 fwd(std::sin(yawRad) * std::cos(pitchRad), std::sin(pitchRad),
             -std::cos(yawRad) * std::cos(pitchRad));
    Vec3 baseUp(0, 1, 0);
    Vec3 right0 = fwd.cross(baseUp).normalized();
    if (right0.len() < 1e-4f)
      right0 = {1, 0, 0};
    Vec3 up0 = right0.cross(fwd).normalized();
    Vec3 up = up0 * std::cos(rollRad) + right0 * std::sin(rollRad);

    // Full-frame 35mm vertical sensor height = 24mm
    float fovY =
        2.0f * std::atan(12.0f / std::clamp(activeCam.focalMm, 18.0f, 135.0f));
    float aspect = float(outW) / std::max(1, outH);
    Mat4 proj = Mat4::perspective(fovY, aspect, 0.08f, 40.0f);
    Mat4 view = Mat4::lookDir(eye, fwd, up);
    Mat4 vp = Mat4::mul(proj, view);

    prepareAA(int(params[32]), outW, outH);
    glBindFramebuffer(GL_FRAMEBUFFER, aaBuffer);
    glViewport(0, 0, outW, outH);
    glDepthMask(GL_TRUE);
    glClearDepthf(1.0f);
    glClearColor(params[0], params[1], params[2], 1.0f);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);

    // 1. Background gradient + bokeh
    glDisable(GL_DEPTH_TEST);
    glDepthMask(GL_FALSE);
    glDisable(GL_CULL_FACE);
    glDisable(GL_BLEND);
    glUseProgram(bgProg);
    if (sceneValues >= 0 && sceneCount > 0)
      glUniform3fv(sceneValues, sceneCount, params + 40);
    if (sceneSize >= 0)
      glUniform3f(sceneSize, float(outW), float(outH), 1.f);
    stats.upload(state);
    if (sceneGyro >= 0)
      glUniform3fv(sceneGyro, 1, state + 6);
    if (sceneAccel >= 0)
      glUniform3fv(sceneAccel, 1, state + 9);
    if (sceneOrientation >= 0)
      glUniform3fv(sceneOrientation, 1, state + 12);
    if (sceneLock >= 0)
      glUniform1f(sceneLock, state[15]);
    if (sceneUnlock >= 0)
      glUniform1f(sceneUnlock, state[16]);
    glUniform2f(bg_shift, shift * tiltX * .35f, shift * tiltY * .35f);
    glUniform3f(bg_color, params[0], params[1], params[2]);
    glUniform1f(bg_vig, params[26]);
    glUniform1f(bg_time, time);
    glUniform1f(bg_aspect, aspect);
    glUniform1f(bg_bokeh, params[28]);
    glDrawArrays(GL_TRIANGLES, 0, 3);

    // 2. 3D Character Pass
    glDepthMask(GL_TRUE);
    glEnable(GL_DEPTH_TEST);
    glDepthFunc(GL_LEQUAL);
    glUseProgram(skinProg);
    glUniformMatrix4fv(sk_vp, 1, GL_FALSE, vp.m);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, boneTex);

    glUniform1f(sk_rotY, params[29] * DEG2RAD);
    glUniform3f(sk_cam, eye.x, eye.y, eye.z);
    float ly = params[18] * DEG2RAD, lp = params[19] * DEG2RAD;
    glUniform3f(sk_light, std::sin(ly) * std::cos(lp), std::sin(lp),
                std::cos(ly) * std::cos(lp));
    glUniform3f(sk_bg, params[0], params[1], params[2]);
    glUniform1f(sk_rim, params[20]);
    glUniform1f(sk_toon, params[21]);
    glUniform1f(sk_warm, params[22]);
    glUniform1f(sk_spec, params[23]);
    glUniform1f(sk_amb, params[24]);

    auto hidden = [&](const Primitive &p) {
      const auto &clip = clips[currentAnim];
      if ((p.flags & 8) && !clip.tape)
        return true;
      return (p.flags & 1) && ((!clip.weapons && !(stowing && blendT < 1.f)) ||
                               params[27] <= .5f);
    };

    // Optional inverted-hull outline pass
    if (params[25] > 0.0002f) {
      glEnable(GL_CULL_FACE);
      glCullFace(GL_FRONT);
      glUniform1i(sk_isOut, 1);
      glUniform1f(sk_outline, params[25]);
      for (const auto &p : primitives) {
        if (hidden(p))
          continue;
        if (materials[p.materialIdx].alphaMode == 2)
          continue;
        drawPrimitive(p, true);
      }
      glDisable(GL_CULL_FACE);
    }

    glUniform1i(sk_isOut, 0);
    glUniform1f(sk_outline, 0.0f);
    // Opaque & alpha-mask pass
    for (const auto &p : primitives) {
      if (hidden(p))
        continue;
      if (materials[p.materialIdx].alphaMode == 2)
        continue;
      drawPrimitive(p, false);
    }
    // Transparent pass (eyes / eyebrows)
    glEnable(GL_BLEND);
    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
    glDepthMask(GL_FALSE);
    for (const auto &p : primitives) {
      if (hidden(p))
        continue;
      if (materials[p.materialIdx].alphaMode != 2)
        continue;
      drawPrimitive(p, false);
    }
    glDepthMask(GL_TRUE);
    glDisable(GL_BLEND);
    if (aaBuffer && (!fxTexture || resolveBuffer)) {
      glBindFramebuffer(GL_DRAW_FRAMEBUFFER, resolveBuffer);
      glBlitFramebuffer(0, 0, outW, outH, 0, 0, outW, outH, GL_COLOR_BUFFER_BIT,
                        GL_NEAREST);
      const GLenum discard[] = {GL_DEPTH_ATTACHMENT, GL_COLOR_ATTACHMENT0};
      glInvalidateFramebuffer(GL_READ_FRAMEBUFFER, 2, discard);
      glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }
    if (fxTexture) {
      if (!resolveBuffer) {
        const GLenum discard = GL_DEPTH_ATTACHMENT;
        glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, &discard);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
      }
      glDisable(GL_CULL_FACE);
      glDisable(GL_DEPTH_TEST);
      glUseProgram(fxProgram);
      glActiveTexture(GL_TEXTURE0);
      glBindTexture(GL_TEXTURE_2D, fxTexture);
      glBindVertexArray(0);
      glDrawArrays(GL_TRIANGLES, 0, 3);
      glBindTexture(GL_TEXTURE_2D, 0);
    }
    glBindVertexArray(0);
  }
};

} // namespace ksw3d
