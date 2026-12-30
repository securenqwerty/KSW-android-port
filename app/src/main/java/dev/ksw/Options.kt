package dev.ksw

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import kotlin.math.roundToInt
import org.json.*

fun MainActivity.saveOptions() {
    prefs.edit().putString("options", cfg.toString()).apply()
    if (current?.path?.isScene() == true) player.updateOptions(cfg) else play()
}

fun MainActivity.settings() {
    val box = col()
    val draft = JSONObject(cfg.toString())
    fun section(name: String) {
        if (box.childCount > 0)
            box.add(
                android.view.View(this).apply { setBackgroundColor(outlineVariant) },
                MATCH_PARENT,
                1.dp,
                gap = 18,
            )
        box.add(label(name, 14, primary, true), gap = 12)
    }
    fun toggle(key: String, title: String, initial: Boolean = false) {
        box.add(
            com.google.android.material.materialswitch.MaterialSwitch(this).apply {
                setTextColor(white)
                switchPadding = 12.dp
                text = title
                textSize = 15f
                minHeight = 48.dp
                isChecked = draft.optBoolean(key, initial)
                setOnCheckedChangeListener { _, v -> draft.put(key, v) }
            }
        )
    }
    fun choice(
        key: String,
        title: String,
        initial: Int,
        choices: List<Int>,
        names: List<String> = choices.map { it.toString() },
    ) {
        val line =
            row().apply {
                pad(14, 10)
                background = bg(surfaceContainer, 14, outlineVariant, 1)
                minimumHeight = 52.dp
            }
        line.add(label(title, 15), 0, WRAP_CONTENT, 1f)
        val value = label("", 15, mint, true).apply { maxLines = 2 }
        line.add(value, WRAP_CONTENT, WRAP_CONTENT, gap = 6)
        line.add(
            ImageView(this).apply { setImageDrawable(Glyph(Symbol.NEXT, muted)) },
            18.dp,
            18.dp,
            gap = 4,
        )
        fun index() = choices.indexOf(draft.optInt(key, initial)).coerceAtLeast(0)
        value.text = names[index()]
        line.openOnClick {
            menuSheet(title, names.toTypedArray(), index()) { i ->
                draft.put(key, choices[i])
                value.text = names[i]
            }
        }
        box.add(line, gap = 8)
    }
    fun slider(
        key: String,
        title: String,
        initial: Int,
        lo: Int,
        hi: Int,
        display: (Int) -> String,
    ) {
        val line = row()
        line.add(label(title, 16), 0, WRAP_CONTENT, 1f)
        val value = label("", 15, mint, true)
        line.add(value, WRAP_CONTENT, WRAP_CONTENT)
        box.add(line, gap = 10)
        val start = draft.optInt(key, initial).coerceIn(lo, hi)
        value.text = display(start)
        box.add(
            com.google.android.material.slider.Slider(this).apply {
                contentDescription = title
                valueFrom = lo.toFloat()
                valueTo = hi.toFloat()
                stepSize = 1f
                isTickVisible = false
                this.value = start.toFloat()
                setLabelFormatter { display(it.roundToInt()) }
                addOnChangeListener { _, raw, user ->
                    val v = raw.roundToInt()
                    value.text = display(v)
                    if (user) draft.put(key, v)
                }
            },
            MATCH_PARENT,
            48.dp,
        )
    }
    fun factor(v: Int) = java.text.DecimalFormat("0.##").format(v / 100.0) + "×"
    section("Изображение")
    slider("fps", "Частота кадров", 30, 10, 120) { "$it FPS" }
    slider("scale", "Разрешение", 50, 10, 100) { factor(it) }
    slider("speed", "Скорость", 100, 0, 300) { factor(it) }
    toggle("keepState", "Продолжать после блокировки", true)
    box.add(
        label(
            "Когда экран погаснет, анимация остановится. После включения она продолжится с того же места.",
            13,
            muted,
        )
    )
    choice(
        "limit",
        "Высота буферов",
        0,
        listOf(0, 64, 128, 256, 360, 540, 720, 1080),
        listOf("Авто", "64", "128", "256", "360", "540", "720", "1080"),
    )
    toggle("showFps", "FPS в предпросмотре", true)
    toggle("metrics", "График, время GPU и расход батареи")
    box.add(
        label(
            "Замеры доступны на поддерживаемых устройствах. Расход указан для всего телефона при разряде.",
            13,
            muted,
        )
    )
    toggle("still", "Статичный кадр")
    toggle("dither", "Дизеринг")
    toggle("hdr", "Буфер изображения FP16")
    section("Взаимодействие")
    toggle("touch", "Касания как iMouse", true)
    slider("bias", "Чувствительность", 100, 25, 300) { factor(it) }
    toggle("tilt", "Управление наклоном")
    toggle("window", "Перетаскиваемое окно", true)
    box.add(
        label(
            "В эффектах «Окна» тяните из верхней левой четверти, чтобы переместить окно. Вне него касания управляют шейдером.",
            13,
            muted,
        )
    )
    slider("parallax", "Параллакс", 0, 0, 100) { factor(it) }
    toggle("audio", "Реакция на системный звук")
    box.add(
        label(
            "Для Visualizer нужно разрешение на запись звука. Доступ зависит от прошивки.",
            13,
            muted,
        )
    )
    slider("gain", "Усиление аудио", 100, 25, 400) { factor(it) }
    section("Автосмена обоев")
    choice(
        "minutes",
        "Интервал",
        0,
        listOf(0, 1, 5, 10, 15, 30, 60, 180, 360, 720, 1440),
        listOf(
            "Выкл.",
            "1 мин",
            "5 мин",
            "10 мин",
            "15 мин",
            "30 мин",
            "1 час",
            "3 часа",
            "6 часов",
            "12 часов",
            "Сутки",
        ),
    )
    choice(
        "source",
        "Источник",
        0,
        listOf(0, 1, 2),
        listOf("Плейлист (${playlist.size})", "Избранное (${favorites.size})", "Все"),
    )
    toggle("shuffle", "Случайный порядок")
    current?.let { e ->
        if (e.path.isScene()) {
            box.add(
                label(
                    "Анимации, камеры и фон доступны в меню «Сцена» под предпросмотром.",
                    14,
                    muted,
                ),
                gap = 12,
            )
        } else {
            val model = Shader(this, e.path, draft)
            section("Параметры • " + e.name)
            adaptations[e.path]?.let { note ->
                toggle(e.path + ":adapt", "Исправление для Android", true)
                box.add(label(note + " Отключите для сравнения с исходником.", 13, muted))
            }
            // Shader controls live in the per-pass tweaks drawer. This sheet owns runtime routing
            // only.
            for (p in 4 downTo 0) if (model.code[p].isNotBlank()) {
                section(passes[p])
                repeat(4) { j ->
                    val index = 4 * p + j
                    choice(
                        e.path + ":r" + index,
                        "iChannel$j",
                        model.routes[index],
                        routing.keys.toList(),
                        routing.values.toList(),
                    )
                }
            }
            box.add(
                button("Сбросить параметры шейдера") {
                    draft
                        .keys()
                        .asSequence()
                        .toList()
                        .filter { it.startsWith(e.path + ":") }
                        .forEach { draft.remove(it) }
                    toast("Нажмите «Сохранить», чтобы применить сброс")
                },
                gap = 12,
            )
        }
    }
    dialog("Настройки", box) {
        cfg = draft
        saveOptions()
        if (
            cfg.optBoolean("audio") &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                    PackageManager.PERMISSION_GRANTED
        )
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 90)
    }
}

fun MainActivity.editCode(entry: Entry) {
    val code = source(entry.path)
    val linked = prefs.contains("watch:" + entry.path)
    val box = col()
    val edit =
        field("void mainImage…").apply {
            setSingleLine(false)
            setHorizontallyScrolling(true)
            minLines = 12
            maxLines = 22
            typeface = Typeface.MONOSPACE
            textSize = 13f
            gravity = android.view.Gravity.TOP
            setText(code[4])
        }
    var index = 4
    val pick = button("Image  ▾") {}
    pick.openOnClick {
        menuSheet("Проход", passes.toTypedArray(), index) { i ->
            code[index] = edit.text.toString()
            index = i
            edit.setText(code[i])
            pick.text = passes[i] + "  ▾"
        }
    }
    box.add(pick)
    box.add(edit, gap = 10)
    box.add(
        label(
            "Изменения сохраняются локально. Исходники встроенных шейдеров можно восстановить через «Ещё».",
            13,
            muted,
        ),
        gap = 10,
    )
    if (linked)
        box.add(label("Сохранение остановит синхронизацию с внешним файлом.", 14, mint), gap = 8)
    dialog("GLSL", box) {
        code[index] = edit.text.toString()
        require(code[4].isNotBlank())
        if (linked) unlink(entry.path)
        saveSource(entry.path, entry.name, code)
        play()
    }
}
