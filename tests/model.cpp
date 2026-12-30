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
  EGLint size[] = {EGL_WIDTH, 360, EGL_HEIGHT, 720, EGL_NONE};
  auto surface = eglCreatePbufferSurface(d, config, size);
  EGLint version[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
  auto c = eglCreateContext(d, config, 0, version);
  assert(eglMakeCurrent(d, surface, surface, c));
  auto read = [](std::string file) {
    std::ifstream stream("packs/Pheony/Models/" + file, std::ios::binary);
    assert(stream);
    return std::vector<uint8_t>(std::istreambuf_iterator<char>(stream), {});
  };
  auto data = read("pheony.kswm");
  ksw3d::ModelRenderer r;
  std::vector<const void *> images;
  std::vector<int> w, h, stride;
  for (auto name : {"Body_N", "Body_D", "Hair_N", "Hair_D", "Weapon_N",
                    "Weapon_D", "Face_D"}) {
    auto f = read(std::string("Pheony_") + name + ".webp");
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
  assert(r.clips.size() == 78);
  float a[26] = {.03333f, 30},
        p[40] = {.11, .12, .2,   0,   1.36, 1.88,  0,   -2,  0,   52,
                 0,   .92, 3.32, 0,   -2,   0,     40,  .75, 28,  24,
                 .85, .44, -.15, .70, .25,  .0022, .38, 1,   .65, 0,
                 1,   1,   0,    0,   1,    0,     0,   .28, 0,   0};
  a[17] = .5;
  int cycles = 0;
  for (int i = 0; i < int(r.clips.size()); ++i) {
    const auto &clip = r.clips[i];
    if (!clip.loop) {
      assert(clip.continuation >= 0);
      int next = clip.continuation;
      for (int j = 0; j < 5 && !r.clips[next].loop; ++j)
        next = r.clips[next].continuation;
      assert(r.clips[next].loop);
      continue;
    }
    ++cycles;
    r.sampleClip(clip, 0, r.poseA);
    r.sampleClip(clip, clip.duration, r.poseB);
    for (size_t j = 0; j < r.joints.size(); j++) {
      const auto &u = r.poseA.R[j], &v = r.poseB.R[j];
      assert(std::abs(u.x * v.x + u.y * v.y + u.z * v.z + u.w * v.w) > .99999f);
      assert((r.poseA.T[j] - r.poseB.T[j]).len() < .0001f);
      assert((r.poseA.S[j] - r.poseB.S[j]).len() < .0001f);
    }
    for (size_t j = 0; j < r.morphs.size(); ++j)
      assert(std::abs(r.poseA.weights[j] - r.poseB.weights[j]) < .0001f);
    r.currentAnim = -1;
    r.draw(a, p, i, 360, 720);
    r.animTime = clip.duration - .01f;
    r.draw(a, p, i, 360, 720);
    assert(r.currentAnim == i && r.blendT == 1 &&
           std::abs(r.animTime - (a[0] - .01f)) < .0001f);
  }
  assert(cycles == 7 && r.clips[49].weapons && !r.clips[50].weapons);
  r.currentAnim = -1;
  r.draw(a, p, 50, 360, 720);
  int grips = 0;
  for (int frame = 0; frame < 15; ++frame) {
    r.draw(a, p, 49, 360, 720);
    for (size_t b = 0; b < r.joints.size(); ++b) {
      auto &name = r.joints[b].name;
      if (name == "Skn_L_Wpn_01" || name == "Skn_R_Wpn_01") {
        assert((r.blendPose.T[b] - r.poseB.T[b]).len() < 1e-5f);
        assert(r.blendPose.T[b].len() < .2f);
        ++grips;
      }
    }
  }
  assert(grips == 30);
  for (int source = 0; source < int(r.clips.size()); ++source) {
    r.currentAnim = -1;
    a[24] = 0;
    r.draw(a, p, source, 360, 720);
    for (int step = 0; step < 6; ++step) {
      const auto &clip = r.clips[r.currentAnim];
      int expected = clip.loop ? r.currentAnim
                              : clip.inferredIdle ? source : clip.continuation;
      r.animTime = clip.duration - .01f;
      r.draw(a, p, source, 360, 720);
      assert(r.currentAnim == expected);
      assert(std::abs(r.animTime - (a[0] - .01f)) < .0001f);
    }
  }
  std::cout << "78 selected actions, six boundaries each OK\n";
  for (auto pair :
       {std::pair<int, int>{28, 29}, {75, 74}, {77, 65}, {13, 14}, {48, 49}}) {
    auto [source, next] = pair;
    a[24] = -1; // opt in to legacy idle fallbacks
    r.currentAnim = -1;
    r.draw(a, p, source, 360, 720);
    r.animTime = r.clips[source].duration - .01f;
    r.draw(a, p, source, 360, 720);
    assert(r.currentAnim == next);
    if (source == 75 || source == 28)
      assert(r.blendT == 1.f);
    a[24] = 1;
    r.draw(a, p, source, 360, 720);
    r.animTime = r.clips[source].duration - .01f;
    r.draw(a, p, source, 360, 720);
    assert(r.currentAnim == source);
    a[24] = 0;
  }
  std::cout << cycles << " seams, action transitions and repeat override OK\n";
  int facial = 0;
  for (int i = 0; i < int(r.clips.size()); ++i) {
    auto &clip = r.clips[i];
    assert(clip.duration > 0);
    bool expression = false;
    for (int frame = 0; frame < 60; frame++) {
      r.sampleClip(clip, clip.duration * frame / 60.f, r.poseB);
      for (auto q : r.poseB.R)
        assert(std::isfinite(q.w));
      for (auto v : r.poseB.T)
        assert(std::isfinite(v.len()));
      for (auto value : r.poseB.weights) {
        assert(std::isfinite(value));
        expression |= std::abs(value) > .001f;
      }
    }
    facial += expression;
    for (int mode : {0, 1}) {
      a[15] = mode;
      r.time = 0;
      r.initializedCam = false;
      r.currentAnim = -1;
      for (int frame = 0; frame < 3; frame++) {
        if (frame)
          r.animTime = clip.duration * frame / 3.f - a[0];
        r.draw(a, p, i, 360, 720);
        assert(!glGetError());
        std::vector<uint8_t> pixels(360 * 720 * 4);
        glReadPixels(0, 0, 360, 720, GL_RGBA, GL_UNSIGNED_BYTE, pixels.data());
        assert(!glGetError());
        assert(std::count_if(pixels.begin(), pixels.end(),
                             [](uint8_t b) { return b > 160; }) > 360 * 720);
        if (argc > 1) {
          std::ofstream file(std::string(argv[1]) + "/" + std::to_string(i) +
                                 "_" + std::to_string(mode) + "_" +
                                 std::to_string(frame) + ".rgba",
                             std::ios::binary);
          file.write((char *)pixels.data(), pixels.size());
          assert(file);
        }
      }
    }
  }
  assert(facial > 0);
  a[15] = 0;
  for (int frame = 0; frame < 24; frame++) {
    r.draw(a, p, 50, 360, 720);
    if (frame == 10)
      assert(r.activeCam.z > p[5] && r.activeCam.z < p[12]);
  }
  assert(std::abs(r.activeCam.z - p[12]) < 1e-5f);
  std::cout << r.clips.size() << " clips, " << facial
            << " with nonzero facial weights, both cameras and transition OK\n";
  p[39] = 1;
  r.currentAnim = -1;
  auto request = [&](const char *name, bool timed = false) {
    p[38] = timed;
    int id = r.named(name);
    assert(id >= 0);
    r.draw(a, p, id, 360, 720);
  };
  auto end = [&] {
    r.animTime = r.clips[r.currentAnim].duration - .01f;
    p[38] = 0;
    r.draw(a, p, r.requestedAnim, 360, 720);
  };
  // Idle switches must not keep advancing the old clip behind the new one.
  request("MC_Idle_Loop");
  request("Idle_AFK");
  assert(r.settling && r.outgoing == -1 && r.blendT < 1.f);
  auto first = r.poseA.R;
  request("Idle_AFK");
  assert(!std::memcmp(first.data(), r.poseA.R.data(), first.size()*sizeof(ksw3d::Quat)));
  auto interrupted = r.blendPose.R;
  request("MC_Idle_Loop");
  assert(r.settling && r.outgoing == -1);
  assert(!std::memcmp(interrupted.data(), r.poseA.R.data(),
                      interrupted.size()*sizeof(ksw3d::Quat)));
  for (int i=0; i<12; ++i) request("MC_Idle_Loop");
  assert(r.blendT == 1.f && std::abs(r.animTime - 12*a[0]) < .0001f);
  request("Walk_Loop");
  assert(!r.settling);
  assert(r.currentAnim == r.named("Walk_Start"));
  end();
  assert(r.currentAnim == r.named("Walk_Loop"));
  request("Run_Loop", true);
  assert(r.currentAnim == r.named("WalkToRun"));
  end();
  assert(r.currentAnim == r.named("Run_Loop"));
  request("Attack_Normal_01", true);
  assert(r.currentAnim == r.named("Run_End"));
  end();
  assert(r.currentAnim == r.named("Attack_Normal_01"));
  request("Idle_AFK", true);
  assert(r.currentAnim == r.named("Attack_Normal_01"));
  end();
  assert(r.currentAnim == r.named("Attack_Normal_01 _End"));
  end();
  assert(r.currentAnim == r.named("Idle_AFK") && r.pending < 0);
  request("Run_Loop", true);
  request("MC_Idle_Loop");
  assert(r.currentAnim == r.named("MC_Idle_Loop") && r.pending < 0);
  a[15] = 1;
  a[1] = 10;
  p[17] = .2;
  p[35] = .25;
  p[36] = -.1;
  request("MC_Idle_Loop");
  assert(std::abs(r.activeCam.x - .25f) < 1e-5 &&
         std::abs(r.activeCam.y - 1.04f) < 1e-5);
  request("MC_Idle_Loop");
  assert(std::abs(r.activeCam.x) < 1e-5 &&
         std::abs(r.activeCam.y - p[4]) < 1e-5);
  a[15] = 0;
  p[33] = 0;
  p[34] = 0;
  request("MC_Idle_Loop");
  assert(std::abs(r.activeCam.z - (p[5] + (p[12] - p[5]) * .125f)) < 1e-5);
  request("MC_Idle_Loop");
  a[0] = 0;
  a[25] = 1;
  std::vector<unsigned char> ref(360 * 720 * 4), pixels(ref.size());
  for (int samples : {0, 2, 4, 8, 1, 3, 5, 0}) {
    p[32] = samples;
    request("Idle_Loop");
    assert((r.aaBuffer != 0) == (samples != 0));
    glBindFramebuffer(GL_FRAMEBUFFER, r.aaBuffer);
    GLint depthBits = 0, actualSamples = 0;
    glGetIntegerv(GL_DEPTH_BITS, &depthBits);
    glGetIntegerv(GL_SAMPLES, &actualSamples);
    assert(depthBits >= 24);
    assert(samples < 2 || actualSamples >= 2);
    assert(bool(r.fxTexture) == bool(samples & 1));
    assert(bool(r.resolveBuffer) == (samples == 3 || samples == 5));
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glReadPixels(0, 0, 360, 720, GL_RGBA, GL_UNSIGNED_BYTE, pixels.data());
    assert(glGetError() == GL_NO_ERROR);
    if (samples == 0)
      ref = pixels;
    else {
      int diff = 0;
      for (size_t i = 0; i < ref.size(); i += 4)
        if (abs(int(ref[i]) - int(pixels[i])) > 5)
          ++diff;
      assert(diff > 100);
      std::cout << "AA mode " << samples << " changed " << diff
                << " pixels\n";
    }
  }
  std::cout << "Transition chain, interruption, curved camera and MSAA OK\n";
}
