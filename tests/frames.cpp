#include "renderer.h"
#include <EGL/egl.h>
#include <filesystem>
#include <fstream>
#include <iostream>
namespace fs = std::filesystem;
int main(int argc, char **argv) {
  auto d = eglGetDisplay(EGL_DEFAULT_DISPLAY);
  if (!eglInitialize(d, nullptr, nullptr))
    return 2;
  EGLint a[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
  EGLConfig config;
  EGLint count;
  EGLint attrs[] = {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE,
                    EGL_OPENGL_ES3_BIT, EGL_NONE};
  EGLint size[] = {EGL_WIDTH, 64, EGL_HEIGHT, 96, EGL_NONE};
  if (!eglChooseConfig(d, attrs, &config, 1, &count) || !count)
    return 4;
  auto surface = eglCreatePbufferSurface(d, config, size);
  auto c = eglCreateContext(d, config, EGL_NO_CONTEXT, a);
  if (!eglMakeCurrent(d, surface, surface, c))
    return 3;
  cout << glGetString(GL_RENDERER) << " " << glGetString(GL_VERSION) << endl;
  int total = 0;
  const int shard = argc > 2 ? atoi(argv[2]) : -1;
  if (shard < -1 || shard >= 4)
    return 5;
  const regex suffixPattern("_(common|buffer[A-D]).frag$");
  for (auto &e : fs::recursive_directory_iterator(
           argc > 1 ? argv[1] : "app/src/main/assets/Shaders")) {
    auto path = e.path();
    if (path.extension() != ".frag" ||
        regex_search(path.string(), suffixPattern))
      continue;
    path.replace_extension();
    if (shard >= 0 && (total++) % 4 != shard)
      continue;
    Sources s;
    int k = 0;
    for (string suffix :
         {"_bufferA", "_bufferB", "_bufferC", "_bufferD", "", "_common"}) {
      ifstream in(path.string() + suffix + ".frag");
      ostringstream content;
      content << in.rdbuf();
      s[k++] = content.str();
    }
    Renderer r;
    // Deterministic synthetic channels exercise both feedback and ordinary
    // samplers. This does not replace the Android/KDE comparison in visual/.
    int route[20];
    for (int i = 0; i < 20; i++)
      route[i] = s[i % 4].empty() ? (i % 4 == 0 ? 20 : i % 4) : (10 + i % 4);
    r.init(s, 64, 96, route, 0, false);
    unsigned char audio[1024];
    for (int i = 0; i < 1024; i++)
      audio[i] = (i * 59) % 256;
    for (int i = 0; i < 4; i++)
      r.images[i].init(16, 16, GL_RGBA8, audio);
    float state[26] = {.03333333f, 30, .33, .45, .33, .45};
    state[19] = 1;
    state[21] = 44100;
    for (int f = 0; f < 3; f++) {
      r.testTime = 1.5f + f / 30.f;
      r.draw(state, audio, 64, 96);
      glBindFramebuffer(GL_FRAMEBUFFER, 0);
      unsigned char buf[64 * 96 * 4];
      glReadPixels(0, 0, 64, 96, GL_RGBA, GL_UNSIGNED_BYTE, buf);
      if (glGetError())
        return 7;
      unsigned long long hash = 0;
      for (auto b : buf)
        hash = hash * 131 + b;
      cout << path.filename() << " " << f << " " << hash << endl;
    }
    eglMakeCurrent(d, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    eglDestroyContext(d, c);
    c = eglCreateContext(d, config, EGL_NO_CONTEXT, a);
    if (!eglMakeCurrent(d, surface, surface, c))
      return 3;
  }
}
