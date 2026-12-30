#pragma once
#include "device_stats.h"
#include "source.h"
#include <cmath>
#include <cstring>
#include <ctime>

struct Texture {
  GLint filter = GL_LINEAR;
  GLuint id = 0, fbo = 0;
  int w = 1, h = 1;
  void init(int width, int height, GLenum format, const void *data = nullptr,
            bool linear = true, bool mip = false) {
    w = width;
    h = height;
    glGenTextures(1, &id);
    glBindTexture(GL_TEXTURE_2D, id);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER,
                    mip      ? GL_LINEAR_MIPMAP_LINEAR
                    : linear ? GL_LINEAR
                             : GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER,
                    linear ? GL_LINEAR : GL_NEAREST);
    glTexImage2D(GL_TEXTURE_2D, 0, format, w, h, 0,
                 format == GL_R8 ? GL_RED : GL_RGBA,
                 format == GL_RGBA32F   ? GL_FLOAT
                 : format == GL_RGBA16F ? GL_HALF_FLOAT
                                        : GL_UNSIGNED_BYTE,
                 data);
    if (mip)
      glGenerateMipmap(GL_TEXTURE_2D);
  }
  void target(int width, int height, bool fp) {
    glGenFramebuffers(1, &fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    auto ext = (const char *)glGetString(GL_EXTENSIONS);
    for (int type : {GL_RGBA32F, GL_RGBA16F, GL_RGBA8}) {
      if (!fp && type != GL_RGBA8)
        continue;
      if (type == GL_RGBA32F && (!strstr(ext, "GL_EXT_color_buffer_float") ||
                                 !strstr(ext, "GL_OES_texture_float_linear")))
        continue;
      if (type == GL_RGBA16F && !strstr(ext, "color_buffer_half_float") &&
          !strstr(ext, "color_buffer_float"))
        continue;
      init(width, height, type);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
      glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                             GL_TEXTURE_2D, id, 0);
      if (glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) {
        glClear(GL_COLOR_BUFFER_BIT);
        return;
      }
      glDeleteTextures(1, &id);
    }
    throw runtime_error("Framebuffer unavailable");
  }
};
struct Pass {
  GLuint program = 0;
  int route[4]{}, front = 0;
  Texture tex[2];
  bool once = false;
  GLint channel[4], resolution[4], channelTime[4];
  GLint iResolution;
  GLint iTime;
  GLint iTimeDelta;
  GLint iFrameRate;
  GLint iFrame;
  GLint iSubstep;
  GLint iSubsteps;
  GLint iMouse;
  GLint iMousePrev;
  DeviceStats stats;
  GLint iGyro;
  GLint iAccel;
  GLint iOrientation;
  GLint iLockScreen;
  GLint iUnlocked;
  GLint iOffset;
  GLint iScreenCount;
  GLint iDesktopResolution;
  GLint iVirtualDesktopCount;
  GLint iVirtualDesktop;
  GLint iVirtualDesktopAnim;
  GLint iDitherAmount;
  GLint iSampleRate;
  GLint iDate;
  GLint iWindowCount;
  GLint iWindowRects;
  GLint iWindowRectsPrev;
  GLint iWindowVelocities;
  void cacheUniforms() {
    glUseProgram(program);
    iResolution = glGetUniformLocation(program, "iResolution");
    iTime = glGetUniformLocation(program, "iTime");
    iTimeDelta = glGetUniformLocation(program, "iTimeDelta");
    iFrameRate = glGetUniformLocation(program, "iFrameRate");
    iFrame = glGetUniformLocation(program, "iFrame");
    iSubstep = glGetUniformLocation(program, "iSubstep");
    iSubsteps = glGetUniformLocation(program, "iSubsteps");
    iMouse = glGetUniformLocation(program, "iMouse");
    iMousePrev = glGetUniformLocation(program, "iMousePrev");
    stats.cache(program);
    iGyro = glGetUniformLocation(program, "iGyro");
    iAccel = glGetUniformLocation(program, "iAccel");
    iOrientation = glGetUniformLocation(program, "iOrientation");
    iLockScreen = glGetUniformLocation(program, "iLockScreen");
    iUnlocked = glGetUniformLocation(program, "iUnlocked");
    iOffset = glGetUniformLocation(program, "iOffset");
    iScreenCount = glGetUniformLocation(program, "iScreenCount");
    iDesktopResolution = glGetUniformLocation(program, "iDesktopResolution");
    iVirtualDesktopCount =
        glGetUniformLocation(program, "iVirtualDesktopCount");
    iVirtualDesktop = glGetUniformLocation(program, "iVirtualDesktop");
    iVirtualDesktopAnim = glGetUniformLocation(program, "iVirtualDesktopAnim");
    iDitherAmount = glGetUniformLocation(program, "iDitherAmount");
    iSampleRate = glGetUniformLocation(program, "iSampleRate");
    iDate = glGetUniformLocation(program, "iDate");
    iWindowCount = glGetUniformLocation(program, "iWindowCount");
    iWindowRects = glGetUniformLocation(program, "iWindowRects[0]");
    iWindowRectsPrev = glGetUniformLocation(program, "iWindowRectsPrev[0]");
    iWindowVelocities = glGetUniformLocation(program, "iWindowVelocities[0]");
    for (int j = 0; j < 4; ++j) {
      auto i = to_string(j);
      channel[j] = glGetUniformLocation(program, ("iChannel" + i).c_str());
      resolution[j] = glGetUniformLocation(
          program, ("iChannelResolution[" + i + "]").c_str());
      channelTime[j] =
          glGetUniformLocation(program, ("iChannelTime[" + i + "]").c_str());
      if (channel[j] >= 0)
        glUniform1i(channel[j], j);
    }
  }
};
struct Renderer {
#ifdef KSW_VISUAL_TEST
  float testTime = -1;
#endif
  bool usesAudio = false, usesDate = false;
  Pass passes[5];
  Texture images[4], audio, black;
  int width, height, frame = 0;
  float windowX = 0, windowY = 0;
  float time = 0, prevX = .5f, prevY = .5f;
  void init(Sources src, int w, int h, const int *routes, int limit, bool hdr,
            int screenW = 0, int screenH = 0) {
    width = w;
    height = h;
    prepare(src);
    // Incomplete samplers in desktop GL read (0,0,0,1), not transparent.
    unsigned pixel = 0xff000000;
    int simW = screenW > 0 ? screenW : w, simH = screenH > 0 ? screenH : h;
    if (limit > 0 && simH > limit) {
      simW = max(64, int(lround(double(simW) * limit / simH)));
      simH = max(64, limit);
    }
    black.init(1, 1, GL_RGBA8, &pixel);
    audio.init(512, 2, GL_R8);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_G, GL_RED);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_B, GL_RED);
    for (int i = 0; i < 5; i++) {
      if (src[i].empty()) {
        if (i == 4)
          throw runtime_error("Image is empty");
        continue;
      }
      Pass &p = passes[i];
      try {
        p.program = linkProgram(fragment(src, i));
      } catch (exception &e) {
        throw runtime_error(
            (i == 4 ? string("Image") : string("Buffer ") + char('A' + i)) +
            "\n" + e.what());
      }
      // Some GLES translators re-serialize 114514.1919 one float ULP
      // higher. Even that tiny change moves clouds across the entire sky.
      if (src[i].find("uniform highp float kswCloudFactor;") != string::npos) {
        glUseProgram(p.program);
        glUniform1f(glGetUniformLocation(p.program, "kswCloudFactor"),
                    114514.1919f);
      }
      copy_n(routes + 4 * i, 4, p.route);
      p.cacheUniforms();
      usesDate |= p.iDate >= 0;
      for (int j = 0; j < 4; ++j)
        usesAudio |= p.route[j] == 20 && p.channel[j] >= 0;
      p.once = regex_search(src[i], regex(R"(//\s*@substeps\s*:?\s*1\b)"));
      int bh = i == 4 ? h : simH, bw = i == 4 ? w : simW;
      p.tex[0].target(bw, bh, i < 4 || hdr);
      if (i < 4)
        p.tex[1].target(bw, bh, true);
    }
  }
  // State is owned by one EGL context. Destruction of that context frees all GL
  // names.
  void draw(const float *a, const unsigned char *sound, int outW, int outH) {
    if (!frame) {
      prevX = a[2];
      prevY = a[3];
    }
    float delta = a[0];
    time += delta;
#ifdef KSW_VISUAL_TEST
    if (testTime >= 0)
      time = testTime;
#endif
    if (usesAudio) {
      glBindTexture(GL_TEXTURE_2D, audio.id);
      glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 512, 2, GL_RED, GL_UNSIGNED_BYTE,
                      sound);
    }
    tm date{};
    if (usesDate) {
      auto now = std::time(nullptr);
      localtime_r(&now, &date);
    }
    int steps = clamp(int(round(delta * 240)), 1, 8);
    for (int step = 0; step < steps; step++)
      for (int i = 0; i < 5; i++) {
        Pass &p = passes[i];
        if (!p.program || ((i == 4 || p.once) && step + 1 < steps))
          continue;
        auto &t = p.tex[i == 4 ? 0 : 1 - p.front];
        glBindFramebuffer(GL_FRAMEBUFFER, t.fbo);
        glViewport(0, 0, t.w, t.h);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        glUseProgram(p.program);
        // A pass marked @substeps 1 advances once over the entire interval.
        const int count = (i == 4 || p.once) ? 1 : steps;
        if (p.iResolution >= 0)
          glUniform3f(p.iResolution, t.w, t.h, float(t.w) / t.h);
        if (p.iTime >= 0)
          glUniform1f(p.iTime, time);
        if (p.iTimeDelta >= 0)
          glUniform1f(p.iTimeDelta, delta / count);
        if (p.iFrameRate >= 0)
          glUniform1f(p.iFrameRate, a[1]);
        if (p.iFrame >= 0)
          glUniform1i(p.iFrame, frame);
        if (p.iSubstep >= 0)
          glUniform1i(p.iSubstep, count == 1 ? 0 : step);
        if (p.iSubsteps >= 0)
          glUniform1i(p.iSubsteps, count);
        if (p.iMouse >= 0)
          glUniform4f(p.iMouse, a[2] * t.w, a[3] * t.h, a[4] * t.w, a[5] * t.h);
        if (p.iMousePrev >= 0)
          glUniform2f(p.iMousePrev, prevX * t.w, prevY * t.h);
        p.stats.upload(a);
        if (p.iGyro >= 0)
          glUniform3fv(p.iGyro, 1, a + 6);
        if (p.iAccel >= 0)
          glUniform3fv(p.iAccel, 1, a + 9);
        if (p.iOrientation >= 0)
          glUniform3fv(p.iOrientation, 1, a + 12);
        if (p.iLockScreen >= 0)
          glUniform1f(p.iLockScreen, a[15]);
        if (p.iUnlocked >= 0)
          glUniform1f(p.iUnlocked, a[16]);
        if (p.iOffset >= 0)
          glUniform2fv(p.iOffset, 1, a + 17);
        if (p.iScreenCount >= 0)
          glUniform1i(p.iScreenCount, 1);
        if (p.iDesktopResolution >= 0)
          glUniform2f(p.iDesktopResolution, t.w, t.h);
        if (p.iVirtualDesktopCount >= 0)
          glUniform1i(p.iVirtualDesktopCount, int(a[19]));
        float page = a[17] * (a[19] - 1);
        if (p.iVirtualDesktop >= 0)
          glUniform1i(p.iVirtualDesktop, int(round(page)));
        if (p.iVirtualDesktopAnim >= 0)
          glUniform1f(p.iVirtualDesktopAnim, page);
        if (p.iDitherAmount >= 0)
          glUniform1f(p.iDitherAmount, i == 4 ? a[20] / 255.f : 0);
        if (p.iSampleRate >= 0)
          glUniform1f(p.iSampleRate, a[21]);
        if (p.iDate >= 0)
          glUniform4f(p.iDate, 1900 + date.tm_year, 1 + date.tm_mon,
                      date.tm_mday,
                      date.tm_hour * 3600 + date.tm_min * 60 + date.tm_sec);
#ifdef KSW_VISUAL_TEST
        if (testTime >= 0)
          if (p.iDate >= 0)
            glUniform4f(p.iDate, 2026, 10, 22, 43200.f + time);
#endif
        if (a[22] > 0) {
          if (p.iWindowCount >= 0)
            glUniform1i(p.iWindowCount, 1);
          if (p.iWindowRects >= 0)
            glUniform4f(p.iWindowRects, (a[24] - .18f) * t.w,
                        (a[25] - .09f) * t.h, .36f * t.w, .18f * t.h);
          if (frame > 0) {
            if (p.iWindowRectsPrev >= 0)
              glUniform4f(p.iWindowRectsPrev, (windowX - .18f) * t.w,
                          (windowY - .09f) * t.h, .36f * t.w, .18f * t.h);
            if (p.iWindowVelocities >= 0)
              glUniform2f(p.iWindowVelocities, (a[24] - windowX) * t.w * a[1],
                          (a[25] - windowY) * t.h * a[1]);
          }
        }
        for (int j = 0; j < 4; j++) {
          if (p.channelTime[j] >= 0)
            glUniform1f(p.channelTime[j], time);
          if (p.channel[j] < 0 && p.resolution[j] < 0)
            continue;
          int r = p.route[j];
          Texture *input = &black;
          if (r == 20)
            input = &audio;
          else if (r >= 0 && r < 4 && images[r].id)
            input = images + r;
          else if (r >= 10 && r <= 13 && passes[r - 10].program) {
            auto &b = passes[r - 10];
            // KDE reads the older side for a later pass that has not run yet.
            bool older = (r - 10) > i && (!b.once || step == 0);
            input = &b.tex[older ? 1 - b.front : b.front];
          }
          if (p.channel[j] >= 0) {
            glActiveTexture(GL_TEXTURE0 + j);
            glBindTexture(GL_TEXTURE_2D, input->id);
            int filter = i < 4 ? GL_NEAREST : GL_LINEAR;
            if (input->fbo && input->filter != filter) {
              glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
              glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
              input->filter = filter;
            }
          }
          if (p.resolution[j] >= 0)
            glUniform3f(p.resolution[j], input == &black ? 0 : input->w,
                        input == &black ? 0 : input->h,
                        input == &black ? 0 : float(input->w) / input->h);
        }
        glDrawArrays(GL_TRIANGLES, 0, 6);
        if (i < 4)
          p.front = 1 - p.front;
      }
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
    glBlitFramebuffer(0, 0, width, height, 0, 0, outW, outH,
                      GL_COLOR_BUFFER_BIT, GL_LINEAR);
    windowX = a[24];
    windowY = a[25];
    prevX = a[2];
    prevY = a[3];
    frame++;
  }
};
