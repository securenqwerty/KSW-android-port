#pragma once
#include <GLES3/gl3.h>
#include <algorithm>
#include <array>
#include <list>
#include <mutex>
#include <regex>
#include <sstream>
#include <stdexcept>
#include <string>
#include <vector>
using namespace std;
using Sources = array<string, 6>; // A..D, Image, Common
const char *vertex = R"(#version 300 es
out vec2 qt_TexCoord0;
out vec2 fragCoord;
uniform vec3 iResolution;
void main(){
 const vec2 corners[6]=vec2[](vec2(0,1),vec2(0,0),vec2(1,0),vec2(0,1),vec2(1,0),vec2(1,1));
 qt_TexCoord0=corners[gl_VertexID];
 fragCoord=qt_TexCoord0*iResolution.xy;
 gl_Position=vec4(qt_TexCoord0*2.-1.,0.,1.);
})";
const char *header = R"(#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
#define KSW_ANDROID 1
#define HW_PERFORMANCE 1
#define texture2D texture
in vec2 qt_TexCoord0,fragCoord;
out vec4 fragColor;
uniform vec4 iThermal,iBattery,iSystem;
uniform vec3 iResolution,iGyro,iAccel,iOrientation,iChannelResolution[4];
uniform vec2 iMousePrev,iScreenOffset,iDesktopResolution,iOffset;
uniform vec4 iMouse,iDate,iWindowRects[16],iWindowRectsPrev[16];
uniform vec2 iWindowVelocities[16];
uniform int iFrame,iSubstep,iSubsteps,iWindowCount,iScreenIndex,iScreenCount,iVirtualDesktop,iVirtualDesktopCount;
uniform float iTime,iTimeDelta,iFrameRate,iSampleRate,iDitherAmount,iChannelTime[4],iVirtualDesktopAnim,iLockScreen,iUnlocked;
uniform sampler2D iChannel0,iChannel1,iChannel2,iChannel3;
)";
void prepare(Sources &s) {
  static const regex shared(R"(^\s*const\s+\w+\s+\w+\s*=.*@shared\b)");
  string prefix;
  for (int i = 0; i < 6; i++) {
    istringstream in(s[i]);
    string l;
    s[i].clear();
    while (getline(in, l)) {
      if (l == "#define SURFACE_DIST.0001")
        l = "#define SURFACE_DIST .0001";
      // SwiftShader ES 3.0 rejects ternaries returning a struct and some
      // constant global initializers. Keep the shipped files untouched.
      if (l.find(
              "if (!ok) b = ASTEROIDS ? spawnRock(seed, star) : freeBody();") !=
          string::npos)
        l = "if (!ok) { if (ASTEROIDS) b=spawnRock(seed,star); else "
            "b=freeBody(); }";
      if (l == "const vec2  SUN_XY = length(SUN_DIR.xy) > 0.001 ? SUN_DIR.xy : "
               "vec2(-0.0006, 0.0008);")
        l = "#define SUN_XY "
            "(length(SUN_DIR.xy)>0.001?SUN_DIR.xy:vec2(-0.0006,0.0008))";
      if (l == "const vec3  SUN    = vec3(SUN_XY * max(1.0, 0.36 * SUN_Z / "
               "length(SUN_XY)), SUN_Z);")
        l = "#define SUN "
            "(vec3(SUN_XY*max(1.0,0.36*SUN_Z/length(SUN_XY)),SUN_Z))";
      auto pos = l.find_first_not_of(" \t");
      if (pos != string::npos && (l.compare(pos, 8, "#version") == 0 ||
                                  l.compare(pos, 10, "#extension") == 0 ||
                                  l.compare(pos, 10, "precision ") == 0))
        l.clear();
      if (i == 4 && l.find("@shared") != string::npos &&
          regex_search(l, shared)) {
        prefix += l + "\n";
        l.clear();
      }
      s[i] += l + "\n";
    }
  }
  s[5] = prefix + s[5];
}
string fragment(const Sources &s, int i) {
  return string(header) + s[5] + "\n#line 1\n" + s[i] + R"(
void main(){
 vec4 kswColor=vec4(0.);
 mainImage(kswColor,fragCoord);
 if(iDitherAmount>0.) {
   vec3 kswA=fract(gl_FragCoord.xyx*0.1031);
   vec3 kswB=fract((gl_FragCoord.xyx+19.19)*0.1031);
   kswA+=dot(kswA,kswA.yzx+33.33);
   kswB+=dot(kswB,kswB.yzx+33.33);
   kswColor.rgb+=(fract((kswA.x+kswA.y)*kswA.z)+fract((kswB.x+kswB.y)*kswB.z)-1.)*iDitherAmount;
 }
 fragColor=kswColor;
}
)";
}
GLuint compile(GLenum type, const string &src) {
  GLuint id = glCreateShader(type);
  const char *p = src.c_str();
  glShaderSource(id, 1, &p, nullptr);
  glCompileShader(id);
  GLint ok;
  glGetShaderiv(id, GL_COMPILE_STATUS, &ok);
  if (!ok) {
    char log[4096] = {};
    glGetShaderInfoLog(id, sizeof(log), nullptr, log);
    glDeleteShader(id);
    throw runtime_error(log);
  }
  return id;
}
// Cache only binaries created by this process on this driver. Preview and
// live wallpaper use separate EGL contexts, so GL object names cannot be
// reused.
struct CachedProgram {
  string source;
  GLenum format = 0;
  vector<unsigned char> data;
  size_t size() const { return source.size() + data.size(); }
};
struct ProgramCache {
  mutex guard;
  list<CachedProgram> entries;
  size_t bytes = 0;
  GLuint load(const string &src) {
    lock_guard<mutex> lock(guard);
    for (auto it = entries.begin(); it != entries.end(); ++it) {
      if (it->source != src)
        continue;
      GLuint id = glCreateProgram();
      glProgramBinary(id, it->format, it->data.data(), it->data.size());
      GLint linked = 0;
      glGetProgramiv(id, GL_LINK_STATUS, &linked);
      if (linked) {
        entries.splice(entries.begin(), entries, it);
        return id;
      }
      glDeleteProgram(id);
      bytes -= it->size();
      entries.erase(it);
      glGetError();
      break;
    }
    return 0;
  }
  void remember(GLuint id, const string &src) {
    GLint n = 0;
    glGetProgramiv(id, GL_PROGRAM_BINARY_LENGTH, &n);
    if (n <= 0 || n > 2 * 1024 * 1024)
      return;
    CachedProgram item{src, 0, vector<unsigned char>(n)};
    GLsizei length = 0;
    glGetProgramBinary(id, n, &length, &item.format, item.data.data());
    if (glGetError() != GL_NO_ERROR || length != n)
      return;
    lock_guard<mutex> lock(guard);
    bytes += item.size();
    entries.push_front(std::move(item));
    while (bytes > 8 * 1024 * 1024 || entries.size() > 32) {
      bytes -= entries.back().size();
      entries.pop_back();
    }
  }
};
GLuint linkProgram(const string &src) {
  static ProgramCache cache;
  GLint formats = 0;
  glGetIntegerv(GL_NUM_PROGRAM_BINARY_FORMATS, &formats);
  if (formats > 0)
    if (GLuint cached = cache.load(src))
      return cached;
  GLuint f = compile(GL_FRAGMENT_SHADER, src),
         v = compile(GL_VERTEX_SHADER, vertex), id = glCreateProgram();
  for (auto sh : {f, v}) {
    glAttachShader(id, sh);
    glDeleteShader(sh);
  }
  if (formats > 0)
    glProgramParameteri(id, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE);
  glLinkProgram(id);
  GLint ok;
  glGetProgramiv(id, GL_LINK_STATUS, &ok);
  if (!ok) {
    char log[4096] = {};
    glGetProgramInfoLog(id, sizeof(log), nullptr, log);
    glDeleteProgram(id);
    throw runtime_error(log);
  }
  if (formats > 0)
    cache.remember(id, src);
  return id;
}
