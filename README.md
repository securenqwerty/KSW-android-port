<div align="center">

# Shader Wallpaper for Android

**Android-порт [KDE Shader Wallpaper](https://github.com/y4my4my4m/kde-shader-wallpaper) на Kotlin, C++17 и OpenGL ES 3.0**

Живые шейдерные обои, 280+ встроенных эффектов Shadertoy, система твиков **«Tweak this shader»**, 3D-сцены со скелетной анимацией и полностью обновлённый интерфейс **Material 3** (с поддержкой Material You на Android 12+).

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![OpenGL ES 3.0](https://img.shields.io/badge/OpenGL%20ES-3.0-5586A4?style=flat-square&logo=opengl&logoColor=white)
![Material 3](https://img.shields.io/badge/Design-Material%203-80D5C8?style=flat-square)
![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20armeabi--v7a%20%7C%20x86__64-blue?style=flat-square)
![License GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-green?style=flat-square)

</div>

---

## ✨ Примеры шейдеров

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/shaders/base_warp.png" alt="Base Warp" width="100%"/>
      <br/><b>Base Warp</b> — <sub><a href="https://www.shadertoy.com/view/tdG3Rd">trinketMage</a></sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/shaders/crumpledwave.png" alt="Crumpledwave" width="100%"/>
      <br/><b>Crumpledwave</b> — <sub><a href="https://www.shadertoy.com/view/3ttSzr">nasana</a></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/shaders/net_2d.png" alt="Net 2D" width="100%"/>
      <br/><b>Net 2D</b> — <sub>по мотивам <a href="https://www.youtube.com/watch?v=3CycKKJiwis&list=PLGmrMu-IwbguU_nY2egTFmlg691DN7uE5&index=19">The Art of Code</a></sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/shaders/paint_archipelago.png" alt="Paint Archipelago" width="100%"/>
      <br/><b>Paint Archipelago</b> — <sub><a href="https://www.shadertoy.com/view/3lf3z2">samlo</a></sub>
    </td>
  </tr>
</table>

<sub>Кадры отрендерены напрямую нативным движком `app/src/main/cpp/renderer.h` в разрешении 960×540.</sub>

---

## 📱 Скриншоты интерфейса (Material 3 · v0.17)

<div align="center">
  <img src="docs/m3_gallery.png" width="175" alt="Галерея Material 3"/>
  <img src="docs/m3_preview.png" width="175" alt="Предпросмотр Material 3"/>
  <img src="docs/m3_tweaks.png" width="175" alt="Настроить шейдер Material 3"/>
  <img src="docs/m3_settings.png" width="175" alt="Настройки Material 3"/>
  <img src="docs/m3_import.png" width="175" alt="Импорт Material 3"/>
</div>

<sub>Интерфейс и анимации построены по официальным спецификациям <a href="https://m3.material.io">Material Design 3</a> (динамические цвета Material You, <code>Emphasized</code> motion tokens, <code>SearchBar</code>, <code>FilterChip</code> 32 dp, <code>FilledCard</code> 12 dp, <code>Floating Toolbar</code> 64 dp, бесшовный <code>Standard</code> и <code>Modal Bottom Sheet</code> 28 dp). Подробнее в <a href="DESIGN.md">DESIGN.md</a>.</sub>

---

## 🚀 Возможности

- **280+ шейдеров Shadertoy из коробки** — 330 файлов `.frag` (280 основных программ, 36 буферных проходов `Buffer A–D`, 14 общих модулей `Common`).
- **Нативный рендерер C++17 / OpenGL ES 3.0** — отдельный EGL-контекст для предпросмотра и `WallpaperService`, ping-pong FBO (FP32 / FP16 / RGBA8), подшаги `@substeps`, маршрутизация каналов `iChannel0–3`, кэширование бинарных программ.
- **Панель «Настроить шейдер» (порт *Tweak this shader*)** — автоматический построчный парсинг `float`, `int`, `bool`, `vec3`, `color` и `#define` с поддержкой `@range`, `@label`, `@color`, `@vec3`, `@hidden`; живое обновление с debounce, индикаторы изменений, сброс по одному или всех параметров, сохранение в файл или как новый шейдер.
- **3D-сцены и персонажи** — GPU-скиннинг через `RGBA32F` bone-текстуру, морфинг-таргеты лица, аниме toon-шейдинг, сглаживание `MSAA` / `FXAA`, независимые анимации, случайные наборы, цепочки анимаций (до 64 шагов), раздельные камеры для **экрана блокировки** и **главного экрана** (`X / Y / Z`, `Yaw / Pitch / Roll`, фокусное расстояние `18–135 мм`) с плавным перелётом по кривой Безье и выбором цвета фона.
- **Интерактивность** — касания (`iMouse`), датчики (`iGyro`, `iAccel`, `iOrientation`), параллакс лаунчера, системный звук через `Visualizer` (`512×2` FFT + wave), состояние экрана блокировки (`iLockScreen`, `iUnlocked`), перетаскиваемое окно для шейдеров *Window Reactive*.
- **Дизайн Material 3** — тёмная палитра с динамическими цветами Material You (Android 12+), тональные поверхности, `SearchBar`, `FilterChip`, `FilledCard`, `FAB`, `Modal Bottom Sheet` с ручкой перетаскивания, `MaterialSwitch` и `Slider`.
- **Импорт и автосмена** — файлы `.frag` / `.glsl` / `JSON` / `ZIP`, загрузка с Shadertoy по ID и личному API-ключу, вставка кода, автообновление связанного `.frag`, импорт/экспорт пресетов KDE v1/v2, плейлисты и избранное с таймером автосмены.
- **Оптимизация и телеметрия** — выбор FPS (10–120), масштаба разрешения (0.1–1.0×), скорости, высоты буферов симуляции, пауза с сохранением состояния при блокировке экрана, отображение FPS, времени GPU и оценки расхода устройства.

---

## 📦 Установка

Скачайте готовый подписанный **Release APK** из раздела [**Releases**](../../releases):

| Файл | Назначение |
|------|------------|
| `ShaderWallpaper-0.17-arm64-v8a.apk` | Современные смартфоны (рекомендуется) |
| `ShaderWallpaper-0.17-armeabi-v7a.apk` | Старые 32-битные устройства |
| `ShaderWallpaper-0.17-x86_64.apk` | Эмуляторы и планшеты x86_64 |
| `ShaderWallpaper-0.17-universal.apk` | Универсальный APK (все 3 ABI) |

> Минимальная версия: **Android 8.0 (API 26)** · Требуется **OpenGL ES 3.0**.

---

## 🛠 Сборка из исходников

Требования: **JDK 17+**, **Android SDK 36**, **NDK 27.0.12077973**, **CMake 3.22.1**.

```sh
# Debug-сборка
./gradlew :app:assembleDebug

# Release-сборка (универсальный APK)
./gradlew :app:assembleRelease

# Release-сборка с разделением по ABI
./gradlew :app:assembleRelease -PsplitAbis

# Подписанная Release-сборка через переменные окружения
KSW_KEYSTORE=/path/to/release.jks \
KSW_KEYSTORE_PASSWORD=*** \
KSW_KEY_ALIAS=ksw \
KSW_KEY_PASSWORD=*** \
./gradlew :app:assembleRelease
```

---

## 🏗 Структура проекта

- `app/src/main/java/dev/ksw/` — Kotlin UI (Material 3), `WallpaperService`, `Player`, `Tweaks`, `SceneSettings`, `ClipPicker`, `Import`, `Library`, `Options`.
- `app/src/main/cpp/` — нативный C++17 движок (OpenGL ES 3.0, EGL, `renderer.h`, `source.h`, 3D-рендерер).
- `app/src/main/assets/` — встроенные шейдеры, текстуры, миниатюры и `shader_index.json`.
- `packs/Xiaomi12S/` — [системные данные и шейдер Thermal X-Ray для Xiaomi 12S](packs/Xiaomi12S/README.md).
- `examples/` и `docs/ShaderKit.md` — примеры переносимых шейдеров и руководство для авторов.
- `tools/` — утилиты для сборки сцен, цепочек анимаций и экспорта.
- `tests/` — нативные тесты компиляции/рендера и визуальные проверки.

---

## 🙏 Авторы и благодарности

- **Оригинальный проект:** [**KDE Shader Wallpaper**](https://github.com/y4my4my4m/kde-shader-wallpaper/tree/77802cd6848d94ca3466a1416a0c151dfe40fac7) — **[@y4my4my4m](https://github.com/y4my4my4m)** и все соавторы проекта.
- **Авторы показанных шейдеров:**
  - `Base Warp` — **trinketMage** ([Shadertoy `tdG3Rd`](https://www.shadertoy.com/view/tdG3Rd))
  - `Crumpledwave` — **nasana** ([Shadertoy `3ttSzr`](https://www.shadertoy.com/view/3ttSzr))
  - `Net 2D` — по уроку **The Art of Code** ([YouTube](https://www.youtube.com/watch?v=3CycKKJiwis&list=PLGmrMu-IwbguU_nY2egTFmlg691DN7uE5&index=19))
  - `Paint Archipelago` — **samlo** ([Shadertoy `3lf3z2`](https://www.shadertoy.com/view/3lf3z2))
- **Дополнительные материалы и лицензии:** имена авторов, ссылки и индивидуальные условия каждого из 280+ шейдеров сохранены в исходниках `app/src/main/assets/Shaders/` и `shader_index.json`. В истории проекта также использовались идеи [MaterialGlass](https://github.com/rahkeen/materialglass) (Rikin Marfatia, MIT — лицензия сохранена в `app/src/main/res/raw/materialglass_license.txt`).
- **Примечание:** сторонние игровые 3D-модели и их текстуры **не включены** в репозиторий и APK; права на них принадлежат их правообладателям.

---

## 📄 Лицензия

Проект распространяется под лицензией **GNU GPL v3.0** — подробности в файле [LICENSE](LICENSE).
Учитывайте индивидуальные лицензии отдельных шейдеров перед их публикацией или коммерческим использованием.
