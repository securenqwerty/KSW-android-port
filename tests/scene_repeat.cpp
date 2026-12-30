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
  EGLint size[] = {EGL_WIDTH, 360, EGL_HEIGHT, 530, EGL_NONE};
  auto surface = eglCreatePbufferSurface(d, config, size);
  EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
  auto c = eglCreateContext(d, config, 0, version);
  assert(eglMakeCurrent(d, surface, surface, c));
  auto read = [argv](std::string file) {
    std::ifstream stream(std::string(argv[1]) + "/" + file, std::ios::binary);
    assert(stream);
    return std::vector<uint8_t>(std::istreambuf_iterator<char>(stream), {});
  };
  auto data = read("model.kswm");
  ksw3d::ModelRenderer r;
  std::vector<const void *> images;
  std::vector<int> w, h, stride;
  for (int idx = 0; idx < 7; idx++) {
    auto f = read("tex" + std::to_string(idx) + ".webp");
    int x, y;
    images.push_back(WebPDecodeRGBA(f.data(), f.size(), &x, &y));
    assert(images.back());
    w.push_back(x);
    h.push_back(y);
    stride.push_back(4 * x);
  }
  r.init(data.data(), data.size(), images, w, h, stride);
  for (auto i : images)
    WebPFree(const_cast<void *>(i));
  assert(r.clips.size() >= 78);
  float a[26] = {.03333f, 30},
        p[40] = {.11, .12, .2,   0,   1.36, 1.88,  0,   -2,  0,   52,
                 0,   .92, 3.32, 0,   -2,   0,     40,  .75, 28,  24,
                 .85, .44, -.15, .70, .25,  .0022, .38, 1,   .65, 0,
                 1,   1,   0,    0,   1,    0,     0,   .28, 0,   0};
  a[17] = .5;
  p[32] = 2;

  auto src = read("scene.frag");
  std::vector<int> graph;
  int token;
  while (std::cin >> token)
    graph.push_back(token);
  const int n = r.clips.size();
  assert(int(graph.size()) >= 3 * n);
  r.configureScene(std::string(src.begin(), src.end()), graph);
  p[39] = 1;
  p[32] = 0;
  p[37] = .75f;
  int loops = 0, actions = 0;
  for (int id = 0; id < 78; id++) {
    r.currentAnim = -1;
    auto draw = [&] {
      r.draw(a, p, id, 96, 136);
      assert(glGetError() == GL_NO_ERROR);
    };
    auto end = [&] {
      r.animTime = r.clips[r.currentAnim].duration - .01f;
      draw();
    };
    a[24] = 0;
    draw();
    int first = graph[n + id];
    if (first >= 0) {
      assert(r.currentAnim == first);
      end();
    }
    assert(r.currentAnim == id);
    int next = graph[id];
    assert(next >= 0);
    end();
    assert(r.currentAnim == next);
    if (next == id) {
      assert(r.clips[id].loop);
      loops++;
    } else {
      actions++;
      for (int k = 0; k < 3; k++) {
        end();
        assert(r.currentAnim != id);
      }
    }
    // Toggle on without reloading the model. It must return to the selection.
    a[24] = 1;
    draw();
    assert(r.currentAnim == id);
    end();
    assert(r.currentAnim == id);
    a[24] = 0;
    draw();
    if (r.currentAnim != id)
      end();
    assert(r.currentAnim == id);
    end();
    assert(r.currentAnim == next);
  }
  std::cout << loops << " seamless loops, " << actions
            << " actions: off/on/off OK\n";
  if (n > 78) {
    assert(n == 85);
    r.currentAnim = -1;
    a[24] = 0;
    r.draw(a, p, 78, 96, 136);
    for (int expected : {79, 80, 81, 82, 82}) {
      r.animTime = r.clips[r.currentAnim].duration - .01f;
      r.draw(a, p, 78, 96, 136);
      assert(r.currentAnim == expected);
    }
    std::cout << "Baked walk order OK\n";
  }
#ifdef TEST_SEQUENCES
  int walk = r.named("Walk_Loop"), start = r.named("Walk_Start");
  int stop = r.named("Walk_End"), idle = r.named("MC_Idle_Loop");
  r.setSequence(false, {start, walk, walk, stop, idle}, 4);
  r.setSequence(true, {2, 0}, -1);
  auto play = [&] { r.draw(a, p, 1, 96, 136); };
  auto finish = [&] { r.animTime = r.clips[r.currentAnim].duration - .01f; play(); };
  play();
  assert(r.currentAnim == start);
  for (int expected : {walk, walk, stop, idle, idle}) {
    finish();
    assert(r.currentAnim == expected);
  }
  a[15] = 1;
  play();
  assert(r.currentAnim == 2);
  finish();
  assert(r.currentAnim == 0);
  finish();
  play();
  assert(r.animTime == r.clips[0].duration);
  r.setSequence(true, {walk, start, walk}, 1);
  play();
  for (int expected : {start, walk, start, walk}) {
    finish();
    assert(r.currentAnim == expected);
  }
  r.setSequence(true, {}, -1);
  play();
  assert(r.currentAnim == 1);
  std::cout << "Ordered clips, repeated steps, switch, hold, tail loop and disable OK\n";
#endif
}
