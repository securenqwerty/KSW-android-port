#include "model3d.h"
#include "renderer.h"
#include <EGL/egl.h>
#include <GLES2/gl2ext.h>
#include <android/bitmap.h>
#include <android/native_window_jni.h>
#include <memory>

// Sample GPU time asynchronously. A disjoint clock invalidates the result.
struct GpuTimer {
  GLuint query = 0;
  bool waiting = false;
  float ms = -1;
  PFNGLGETQUERYOBJECTUI64VEXTPROC result = nullptr;
  void init() {
    if (!strstr((const char *)glGetString(GL_EXTENSIONS),
                "GL_EXT_disjoint_timer_query"))
      return;
    result = reinterpret_cast<PFNGLGETQUERYOBJECTUI64VEXTPROC>(
        eglGetProcAddress("glGetQueryObjectui64vEXT"));
    if (result)
      glGenQueries(1, &query);
  }
  bool begin() {
    if (!query)
      return false;
    if (waiting) {
      GLuint ready = 0;
      glGetQueryObjectuiv(query, GL_QUERY_RESULT_AVAILABLE, &ready);
      if (!ready)
        return false;
      GLint disjoint = 0;
      glGetIntegerv(GL_GPU_DISJOINT_EXT, &disjoint);
      GLuint64 nanos = 0;
      result(query, GL_QUERY_RESULT, &nanos);
      ms = disjoint ? -1 : float(nanos) * 1e-6f;
    }
    glBeginQuery(GL_TIME_ELAPSED_EXT, query);
    waiting = true;
    return true;
  }
};
struct Session {
  EGLDisplay display = EGL_NO_DISPLAY;
  EGLSurface surface = EGL_NO_SURFACE;
  EGLContext context = EGL_NO_CONTEXT;
  ANativeWindow *window = nullptr;
  Renderer renderer;
  unique_ptr<ksw3d::ModelRenderer> model;
  GpuTimer timer;
  int w = 0, h = 0;
  EGLConfig cfg{};
  // Release the Android buffer queue without discarding compiled programs
  // or the two feedback textures of each pass. No rendering while parked.
  void detach() {
    if (surface) {
      eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
      eglDestroySurface(display, surface);
      surface = EGL_NO_SURFACE;
    }
    if (window) {
      ANativeWindow_release(window);
      window = nullptr;
    }
  }
  bool attach(JNIEnv *env, jobject output) {
    detach();
    window = ANativeWindow_fromSurface(env, output);
    if (!window)
      return false;
    surface = eglCreateWindowSurface(display, cfg, window, nullptr);
    if (!surface || !eglMakeCurrent(display, surface, surface, context))
      return false;
    EGLint width, height;
    if (!eglQuerySurface(display, surface, EGL_WIDTH, &width) ||
        !eglQuerySurface(display, surface, EGL_HEIGHT, &height))
      return false;
    if (!model && w && (width != w || height != h))
      return false;
    w = width;
    h = height;
    return w > 0 && h > 0;
  }
  void open(JNIEnv *env, jobject output) {
    display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (!eglInitialize(display, nullptr, nullptr))
      throw runtime_error("EGL display");
    EGLint attrs24[] = {EGL_RENDERABLE_TYPE,
                        EGL_OPENGL_ES3_BIT,
                        EGL_SURFACE_TYPE,
                        EGL_WINDOW_BIT,
                        EGL_RED_SIZE,
                        8,
                        EGL_GREEN_SIZE,
                        8,
                        EGL_BLUE_SIZE,
                        8,
                        EGL_ALPHA_SIZE,
                        8,
                        EGL_DEPTH_SIZE,
                        24,
                        EGL_NONE};
    EGLint attrs16[] = {EGL_RENDERABLE_TYPE,
                        EGL_OPENGL_ES3_BIT,
                        EGL_SURFACE_TYPE,
                        EGL_WINDOW_BIT,
                        EGL_RED_SIZE,
                        8,
                        EGL_GREEN_SIZE,
                        8,
                        EGL_BLUE_SIZE,
                        8,
                        EGL_ALPHA_SIZE,
                        8,
                        EGL_DEPTH_SIZE,
                        16,
                        EGL_NONE};

    EGLint n = 0;
    if ((!eglChooseConfig(display, attrs24, &cfg, 1, &n) || !n) &&
        (!eglChooseConfig(display, attrs16, &cfg, 1, &n) || !n))
      throw runtime_error("EGL config");
    EGLint ver[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
    context = eglCreateContext(display, cfg, EGL_NO_CONTEXT, ver);
    if (!context || !attach(env, output))
      throw runtime_error("EGL surface");
  }
  ~Session() {
    if (display) {
      eglMakeCurrent(display, 0, 0, 0);
      if (context)
        eglDestroyContext(display, context);
      if (surface)
        eglDestroySurface(display, surface);
      eglTerminate(display);
      eglReleaseThread();
    }
    if (window)
      ANativeWindow_release(window);
  }
};
extern "C" JNIEXPORT void JNICALL Java_dev_ksw_Native_detach(JNIEnv *, jobject,
                                                             jlong ptr) {
  reinterpret_cast<Session *>(ptr)->detach();
}
extern "C" JNIEXPORT jboolean JNICALL
Java_dev_ksw_Native_attach(JNIEnv *env, jobject, jlong ptr, jobject output) {
  return reinterpret_cast<Session *>(ptr)->attach(env, output);
}
extern "C" JNIEXPORT jlong JNICALL Java_dev_ksw_Native_start(
    JNIEnv *env, jobject, jobject output, jobjectArray code, jintArray routes,
    jobjectArray images, jfloat scale, jint limit, jboolean hdr,
    jboolean metrics) {
  try {
    auto s = make_unique<Session>();
    s->open(env, output);
    if (metrics)
      s->timer.init();
    Sources src;
    for (int i = 0; i < 6; i++) {
      auto line = (jstring)env->GetObjectArrayElement(code, i);
      auto p = env->GetStringUTFChars(line, nullptr);
      src[i] = p;
      env->ReleaseStringUTFChars(line, p);
    }
    jint route[20];
    env->GetIntArrayRegion(routes, 0, 20, route);
    auto scaled = [scale](int n) {
      return scale == 1.f ? n : max(64, int(lround(n * double(scale))));
    };
    s->renderer.init(src, scaled(s->w), scaled(s->h), route, limit, hdr, s->w,
                     s->h);
    for (int i = 0; i < 4; i++) {
      auto bitmap = env->GetObjectArrayElement(images, i);
      if (!bitmap)
        continue;
      AndroidBitmapInfo info{};
      void *pixels;
      if (AndroidBitmap_getInfo(env, bitmap, &info) ||
          info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
          AndroidBitmap_lockPixels(env, bitmap, &pixels))
        throw runtime_error("Texture decode");
      // The decoder supplies a private mutable, unpremultiplied RGBA bitmap.
      // Swap rows while locked instead of four JVM bitmap calls per row pair.
      auto *bytes = static_cast<unsigned char *>(pixels);
      for (unsigned row = 0; row < info.height / 2; ++row) {
        auto *top = bytes + size_t(row) * info.stride;
        auto *bottom = bytes + size_t(info.height - 1 - row) * info.stride;
        std::swap_ranges(top, top + size_t(info.width) * 4, bottom);
      }
      glPixelStorei(GL_UNPACK_ROW_LENGTH, info.stride / 4);
      s->renderer.images[i].init(info.width, info.height, GL_RGBA8, pixels,
                                 true, true);
      glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
      AndroidBitmap_unlockPixels(env, bitmap);
    }
    return reinterpret_cast<jlong>(s.release());
  } catch (exception &e) {
    env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"),
                  e.what());
    return 0;
  }
}
extern "C" JNIEXPORT jboolean JNICALL Java_dev_ksw_Native_frame(
    JNIEnv *env, jobject, jlong ptr, jfloatArray state, jbyteArray sound) {
  auto s = reinterpret_cast<Session *>(ptr);
  float a[38] = {};
  jbyte data[1024];
  env->GetFloatArrayRegion(state, 0, env->GetArrayLength(state) >= 38 ? 38 : 26, a);
  if (s->renderer.usesAudio)
    env->GetByteArrayRegion(sound, 0, 1024, data);
#ifdef KSW_VISUAL_TEST
  if (env->GetArrayLength(state) == 27) {
    float time;
    env->GetFloatArrayRegion(state, 26, 1, &time);
    s->renderer.testTime = time;
    s->renderer.draw(a, (unsigned char *)data, s->w, s->h);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    return glGetError() == GL_NO_ERROR;
  }
#endif
  bool timing = s->timer.begin();
  s->renderer.draw(a, (unsigned char *)data, s->w, s->h);
  if (timing)
    glEndQuery(GL_TIME_ELAPSED_EXT);
  env->SetFloatArrayRegion(state, 23, 1, &s->timer.ms);
  return eglSwapBuffers(s->display, s->surface);
}
extern "C" JNIEXPORT void JNICALL Java_dev_ksw_Native_stop(JNIEnv *, jobject,
                                                           jlong ptr) {
  delete reinterpret_cast<Session *>(ptr);
}

extern "C" JNIEXPORT jlong JNICALL Java_dev_ksw_Native_startModel(
    JNIEnv *env, jobject, jobject output, jobject model, jobjectArray images,
    jboolean metrics) {
  try {
    auto s = make_unique<Session>();
    s->open(env, output);
    if (metrics)
      s->timer.init();
    auto bytes =
        static_cast<const uint8_t *>(env->GetDirectBufferAddress(model));
    auto length = env->GetDirectBufferCapacity(model);
    if (!bytes || length <= 0)
      throw runtime_error("Missing model data");
    int nImg = env->GetArrayLength(images);
    vector<jobject> lockedObjs;
    vector<const void *> pixels(nImg, nullptr);
    vector<int> widths(nImg, 0), heights(nImg, 0), strides(nImg, 0);
    for (int i = 0; i < nImg; ++i) {
      jobject bmp = env->GetObjectArrayElement(images, i);
      if (!bmp)
        continue;
      AndroidBitmapInfo info{};
      void *ptr = nullptr;
      if (AndroidBitmap_getInfo(env, bmp, &info) ||
          info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
          AndroidBitmap_lockPixels(env, bmp, &ptr)) {
        for (jobject prev : lockedObjs)
          AndroidBitmap_unlockPixels(env, prev);
        throw runtime_error("Model texture decode");
      }
      pixels[i] = ptr;
      widths[i] = info.width;
      heights[i] = info.height;
      strides[i] = info.stride;
      lockedObjs.push_back(bmp);
    }
    s->model = make_unique<ksw3d::ModelRenderer>();
    try {
      s->model->init(bytes, static_cast<size_t>(length), pixels, widths,
                     heights, strides);
    } catch (...) {
      for (jobject prev : lockedObjs)
        AndroidBitmap_unlockPixels(env, prev);
      throw;
    }
    for (jobject prev : lockedObjs)
      AndroidBitmap_unlockPixels(env, prev);
    return reinterpret_cast<jlong>(s.release());
  } catch (exception &e) {
    env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"),
                  e.what());
    return 0;
  }
}

extern "C" JNIEXPORT void JNICALL Java_dev_ksw_Native_resizeModel(
    JNIEnv *, jobject, jlong ptr, jint width, jint height) {
  auto s = reinterpret_cast<Session *>(ptr);
  if (s && s->model && width > 0 && height > 0) {
    s->w = width;
    s->h = height;
  }
}

extern "C" JNIEXPORT void JNICALL Java_dev_ksw_Native_sceneProgram(
    JNIEnv *env, jobject, jlong ptr, jstring body, jintArray routes,
    jintArray settleClips) {
  auto s = reinterpret_cast<Session *>(ptr);
  try {
    auto chars = env->GetStringUTFChars(body, nullptr);
    if (!chars)
      return;
    std::string code(chars);
    env->ReleaseStringUTFChars(body, chars);
    std::vector<int> links(env->GetArrayLength(routes));
    if (!links.empty())
      env->GetIntArrayRegion(routes, 0, links.size(), links.data());
    s->model->configureScene(code, links);
    if (settleClips) {
      auto &clips = s->model->clips;
      for (auto &clip : clips)
        clip.settle = false;
      std::vector<jint> ids(env->GetArrayLength(settleClips));
      if (!ids.empty())
        env->GetIntArrayRegion(settleClips, 0, ids.size(), ids.data());
      for (int id : ids)
        clips.at(id).settle = true;
    }
  } catch (const std::exception &e) {
    env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"),
                  e.what());
  }
}

extern "C" JNIEXPORT void JNICALL Java_dev_ksw_Native_sequence(
    JNIEnv *env, jobject, jlong ptr, jboolean locked, jintArray ids, jint from) {
  auto s = reinterpret_cast<Session *>(ptr);
  try {
    std::vector<jint> steps(env->GetArrayLength(ids));
    if (!steps.empty())
      env->GetIntArrayRegion(ids, 0, steps.size(), steps.data());
    s->model->setSequence(locked, steps, from);
  } catch (const std::exception &e) {
    env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"), e.what());
  }
}

extern "C" JNIEXPORT jboolean JNICALL Java_dev_ksw_Native_frameModel(
    JNIEnv *env, jobject, jlong ptr, jfloatArray state, jfloatArray params,
    jint animation) {
  auto s = reinterpret_cast<Session *>(ptr);
  if (!s->model)
    return JNI_FALSE;
  float a[38] = {};
  float p[40 + 64 * 3];
  int count = env->GetArrayLength(params);
  if (count < 40 || count > 232 || (count - 40) % 3)
    return JNI_FALSE;
  s->model->sceneCount = (count - 40) / 3;
  env->GetFloatArrayRegion(state, 0, env->GetArrayLength(state) >= 38 ? 38 : 26, a);
  env->GetFloatArrayRegion(params, 0, count, p);
  bool timing = s->timer.begin();
  s->model->draw(a, p, animation, s->w, s->h);
  float pending = s->model->pending >= 0 ? 1.f : 0.f;
  env->SetFloatArrayRegion(params, 38, 1, &pending);
  if (timing)
    glEndQuery(GL_TIME_ELAPSED_EXT);
  env->SetFloatArrayRegion(state, 23, 1, &s->timer.ms);
  return eglSwapBuffers(s->display, s->surface);
}

extern "C" JNIEXPORT void JNICALL Java_dev_ksw_Native_modelOrbit(
    JNIEnv *, jobject, jlong ptr, jfloat yawDeg, jfloat pitchDeg) {
  auto s = reinterpret_cast<Session *>(ptr);
  if (s && s->model) {
    s->model->dragYaw = yawDeg;
    s->model->dragPitch = pitchDeg;
  }
}

extern "C" JNIEXPORT jboolean JNICALL Java_dev_ksw_Native_checkCharacter(
    JNIEnv *env, jobject, jobject data, jint images, jint clips) {
  try {
    ksw3d::ModelRenderer probe;
    probe.parse(static_cast<const uint8_t *>(env->GetDirectBufferAddress(data)),
                env->GetDirectBufferCapacity(data), images);
    return probe.generic && int(probe.clips.size()) == clips;
  } catch (const std::exception &) {
    return JNI_FALSE;
  }
}
