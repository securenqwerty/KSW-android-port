#include "source.h"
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
  EGLint size[] = {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE};
  if (!eglChooseConfig(d, attrs, &config, 1, &count) || !count)
    return 4;
  auto surface = eglCreatePbufferSurface(d, config, size);
  auto c = eglCreateContext(d, config, EGL_NO_CONTEXT, a);
  if (!eglMakeCurrent(d, surface, surface, c))
    return 3;
  cout << glGetString(GL_RENDERER) << " " << glGetString(GL_VERSION) << endl;
  int total = 0, failed = 0;
  for (auto &e : fs::recursive_directory_iterator(
           argc > 1 ? argv[1] : "app/src/main/assets/Shaders")) {
    auto path = e.path();
    if (path.extension() != ".frag" ||
        regex_search(path.string(), regex("_(common|buffer[A-D]).frag$")))
      continue;
    path.replace_extension();
    Sources s;
    int k = 0;
    for (string suffix :
         {"_bufferA", "_bufferB", "_bufferC", "_bufferD", "", "_common"}) {
      ifstream in(path.string() + suffix + ".frag");
      ostringstream content;
      content << in.rdbuf();
      s[k++] = content.str();
    }
    prepare(s);
    for (int i = 0; i < 5; i++)
      if (!s[i].empty()) {
        total++;
        try {
          glDeleteProgram(linkProgram(fragment(s, i)));
        } catch (exception &err) {
          failed++;
          cout << path.filename() << " " << i << " " << err.what() << endl;
        }
      }
  }
  cout << failed << " failed / " << total << endl;
  return failed != 0;
}
