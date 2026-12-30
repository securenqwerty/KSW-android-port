# Проверка внешнего вида

Используется штатный скрипт scripts/dev/render_shader.py из репозитория KDE на коммите 77802cd6848d94ca3466a1416a0c151dfe40fac7. Он собирает desktop GLSL из src/core/shaderengine.cpp и сам загружает программы, текстуры и буферные проходы. Тестовая сборка Android получает только имена, сценарий входных данных и байты синтетического звука. Эталонные изображения на Android не передаются.

Для теста на Linux нужны Python с numpy, PyOpenGL и Pillow с WebP, EGL, Android SDK и запущенный x86_64 эмулятор с графикой host. Рекомендуется отдельный чистый AVD без локальных изменений шейдеров. Используйте свежие каталоги или уникальные имена прогонов. Скрипт продолжает прерванную проверку, пропуская готовые файлы. Для всех результатов и тестовых APK потребуется несколько гигабайт свободного места на компьютере и в эмуляторе.

Из корня проекта выполните

```bash
export KDE_SRC=/path/to/kde-shader-wallpaper
export RESULTS=$(mktemp -d)
export ANDROID_SERIAL=emulator-5554
bash tests/visual/reference.sh
./gradlew -PvisualTest :app:assembleDebug :app:assembleDebugAndroidTest
bash tests/visual/device.sh final
INSTALL=no ADAPT=off IDS=3,33,56,122,164,166,174,205 bash tests/visual/device.sh strict
bash tests/visual/pull.sh final
bash tests/visual/pull.sh strict
python tests/visual/report.py "$RESULTS" dist
./gradlew :app:assembleDebug :app:lintDebug
```

Тестовая опция visualTest добавляет в JNI возможность зафиксировать iTime и iDate и читать поверхность до eglSwapBuffers. Обычный APK собирается с KSW_VISUAL_TEST=OFF. VisualRunner использует класс Shader и декодирование Bitmap из приложения, Android Surface и тот же C++-рендерер, включая FBO и финальное масштабирование. Сравнивается RGB после glReadPixels. Альфа не входит в метрики непрозрачных обоев. Эти тесты не воспроизводят работу композитора, сенсоров и захвата реального звука.

Каждый шейдер проверяется на 160×90, 90×160, 480×270 с масштабом 100% и на 180×320 с масштабом 50%. Одиночные проходы проверяются при 0,125, 3,25 и 11,5 секунды. Для шейдеров с буферами или звуком моделируются 12 последовательных кадров с шагом 1/30 с, восемь подшагов симуляции, сохраняются кадры 0, 6 и 11. Синтетическая аудиотекстура штатного теста квантуется до одинаковых 8 бит для обоих рендеров. Курсор и одно окно перемещаются по заданным координатам. Дизеринг выключен. Сценарий на 192×108 дополнительно проверяет смену минут и 96 кадров с независимым окном в Sciencelab, Tamagotchi и Falling Sand. Для восьми адаптаций выполняется повторный прогон без них. В отчёте все значения ошибки получены из исходных пикселей. Интерактивный просмотр содержит пары кадров без потери качества на двух малых размерах и в дополнительном сценарии.

## Семь эффектов версии 0.3

Используйте отдельный чистый AVD, свежий каталог RESULTS и те же переменные окружения. На эмуляторе не должно быть оставшихся файлов .done других размеров. Первая команда создаёт исходные кадры и отдельный набор configured. Отчёт проверяет движение, контраст и расхождение с настроенным рендером. Сохраните прежний отчёт, если собираетесь сравнивать результаты разных драйверов.

```bash
export RESULTS=$(mktemp -d)
export IDS=3,33,122,164,166,174,205
SEVEN=yes bash tests/visual/reference.sh
./gradlew -PvisualTest :app:assembleDebug :app:assembleDebugAndroidTest
bash tests/visual/device.sh r3
INSTALL=no ADAPT=off bash tests/visual/device.sh r3off
bash tests/visual/pull.sh r3
bash tests/visual/pull.sh r3off
python tests/visual/report_seven.py "$RESULTS" dist
unset IDS
./gradlew :app:assembleDebug :app:lintDebug
```
