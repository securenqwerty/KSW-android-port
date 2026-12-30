#include "renderer.h"
#include <EGL/egl.h>
#include <cassert>
#include <fstream>
#include <iostream>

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
                    EGL_ALPHA_SIZE,
                    8,
                    EGL_NONE};
  EGLConfig config;
  EGLint count;
  assert(eglChooseConfig(d, attrs, &config, 1, &count) && count);
  EGLint size[] = {EGL_WIDTH, 540, EGL_HEIGHT, 1200, EGL_NONE};
  auto surface = eglCreatePbufferSurface(d, config, size);
  EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
  auto c = eglCreateContext(d, config, 0, version);
  assert(eglMakeCurrent(d, surface, surface, c));
  Renderer renderer;
  assert(argc == 4);
  Sources code;
  auto read = [](const char *path) {
    ifstream stream(path, ios::binary);
    assert(stream);
    return string(istreambuf_iterator<char>(stream), {});
  };
  code[0] = read("packs/Xiaomi12S/heat.frag");
  code[4] = read("packs/Xiaomi12S/image.frag");
  int routes[20] = {10};
  routes[16] = 10;
  routes[17] = 1;
  renderer.init(code, 540, 1200, routes, 160, false);
  auto bytes = read(argv[1]);
  assert(bytes.size() == 1080 * 2400 * 4);
  renderer.images[1].init(1080, 2400, GL_RGBA8, bytes.data(), true, true);
  float input[38] = {.125f, 8};
  input[26] = 32;
  input[27] = -273;
  input[28] = -273;
  input[31] = 29;
  vector<unsigned char> pixels(540 * 1200 * 4);
  auto capture = [&](int frames, const char *file) {
    while (frames--)
      renderer.draw(input, nullptr, 540, 1200);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glReadPixels(0, 0, 540, 1200, GL_RGBA, GL_UNSIGNED_BYTE, pixels.data());
    assert(glGetError() == GL_NO_ERROR);
    if (file)
      ofstream(file, ios::binary).write((char *)pixels.data(), pixels.size());
  };
  auto red = [&](int x, int y) {
    int i = 4 * ((1199 - y / 2) * 540 + 539 - x / 2);
    return int(pixels[i]) - pixels[i + 1];
  };
  capture(1, argv[2]);
  assert(red(632, 530) <= 0);
  input[26] = 82;
  input[31] = 38;
  input[32] = 4;
  input[33] = 1;
  input[34] = 1.9;
  capture(1, nullptr);
  auto early = red(632, 530);
  capture(120, argv[3]);
  assert(red(632, 530) > early + 30);
  assert(red(632, 530) > red(70, 1750));
  input[26] = -273;
  input[31] = 27;
  input[33] = 0;
  input[34] = 0;
  capture(120, nullptr);
  assert(red(632, 530) < 25);
  input[29] = 3;
  capture(32, nullptr);
  assert(red(632, 530) > 40);
  cout << "Thermal input, heating, cooling and fallback OK\n";
}
