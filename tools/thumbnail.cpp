#include "model3d.h"
#include <EGL/egl.h>
#include <cassert>
#include <fstream>
#include <iostream>
#include <webp/decode.h>

int main(int argc, char **argv) {
  auto d = eglGetDisplay(EGL_DEFAULT_DISPLAY);
  assert(eglInitialize(d, nullptr, nullptr));
  EGLint attrs[] = {EGL_SURFACE_TYPE,
                    EGL_PBUFFER_BIT,
                    EGL_RENDERABLE_TYPE,
                    EGL_OPENGL_ES3_BIT,
                    EGL_RED_SIZE,
                    8,
                    EGL_GREEN_SIZE,
                    8,
                    EGL_BLUE_SIZE,
                    8,
                    EGL_DEPTH_SIZE,
                    24,
                    EGL_ALPHA_SIZE,
                    8,
                    EGL_NONE};
  EGLConfig config;
  EGLint count;
  assert(eglChooseConfig(d, attrs, &config, 1, &count) && count);
  EGLint size[] = {EGL_WIDTH, 480, EGL_HEIGHT, 360, EGL_NONE};
  auto surface = eglCreatePbufferSurface(d, config, size);
  EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
  auto c = eglCreateContext(d, config, 0, version);
  assert(eglMakeCurrent(d, surface, surface, c));
  auto read = [](std::string file) {
    std::ifstream stream("" + file, std::ios::binary);
    assert(stream);
    return std::vector<uint8_t>(std::istreambuf_iterator<char>(stream), {});
  };
  auto data = read("model.kswm");
  ksw3d::ModelRenderer r;
  std::vector<const void *> images;
  std::vector<int> w, h, stride;
  for (int i = 1; i < argc; ++i) {
    auto f = read(argv[i]);
    int x, y;
    auto ptr = WebPDecodeRGBA(f.data(), f.size(), &x, &y);
    assert(ptr);
    images.push_back(ptr);
    w.push_back(x);
    h.push_back(y);
    stride.push_back(x * 4);
  }
  r.init(data.data(), data.size(), images, w, h, stride);
  for (auto i : images)
    WebPFree(const_cast<void *>(i));
  float a[26] = {1.f / 60, 60},
        p[40] = {.11,  .12,  .2,  0,     1.36, 1.88, 0,   -2, 0,  52,  0,
                 1.17, 2.55, 0,   -2,    0,    43,   .75, 28, 24, .85, .44,
                 -.15, .7,   .25, .0022, .38,  1,    .65, 0,  0,  0};
  a[17] = .5;
  r.draw(a, p, 0, 480, 360);
  std::vector<char> buf(480 * 360 * 4);
  glReadPixels(0, 0, 480, 360, GL_RGBA, GL_UNSIGNED_BYTE, buf.data());
  assert(glGetError() == GL_NO_ERROR);
  std::cout.write(buf.data(), buf.size());
}
