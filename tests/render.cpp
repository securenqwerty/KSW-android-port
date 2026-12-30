#include "renderer.h"
#include <EGL/egl.h>
#include <cassert>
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
  EGLint size[] = {EGL_WIDTH, 32, EGL_HEIGHT, 32, EGL_NONE};
  auto surface = eglCreatePbufferSurface(d, config, size);
  EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
  auto c = eglCreateContext(d, config, 0, version);
  assert(eglMakeCurrent(d, surface, surface, c));
  Renderer renderer;
  Sources code;
  code[0] = R"(void mainImage(out vec4 col,in vec2 p){
    col=vec4(texture(iChannel0,p/iResolution.xy).r+STEP,iLockScreen,iAccel.z,1.);
 })";
  for (int i = 1; i < 4; i++)
    code[i] =
        R"(void mainImage(out vec4 col,in vec2 p){ col=texture(iChannel0,p/iResolution.xy); })";
  code[4] = R"(const float STEP = 0.1; // @shared
 void mainImage(out vec4 col,in vec2 p){
   col=vec4(texture(iChannel0,p/iResolution.xy).rgb,1.);
 })";
  int routes[20] = {10, 0, 0, 0, 10, 0, 0, 0, 11, 0, 0, 0, 12, 0, 0, 0, 13};
  renderer.init(code, 16, 16, routes, 8, true);
  float input[26] = {1.f / 120, 120};
  input[15] = .5f;
  input[11] = .75f;
  unsigned char audio[1024] = {};
  for (int frame = 1; frame <= 3; frame++) {
    renderer.draw(input, audio, 32, 32);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    unsigned char pixel[4] = {};
    glReadPixels(16, 16, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
    assert(glGetError() == GL_NO_ERROR);
    assert(abs(int(pixel[0]) - frame * 51) < 3 &&
           abs(int(pixel[1]) - 128) < 2 && abs(int(pixel[2]) - 191) < 2);
  }
  if (argc == 2 && string(argv[1]) == "--benchmark") {
    cout << "Render thread us/frame, 5 runs of 800 frames: ";
    auto ns = []() {
      timespec t;
      clock_gettime(CLOCK_THREAD_CPUTIME_ID, &t);
      return t.tv_sec * 1000000000LL + t.tv_nsec;
    };
    glFinish();
    for (int run = 0; run < 5; run++) {
      long long start = ns();
      for (int i = 0; i < 800; i++)
        renderer.draw(input, audio, 32, 32);
      glFinish();
      cout << (ns() - start) / 800.0 / 1000 << " ";
    }
    cout << endl;
  }
  cout << "Feedback A-D, scaling, mobile uniforms and substeps OK" << endl;
}
