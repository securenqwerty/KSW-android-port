package dev.ksw

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import kotlin.math.roundToInt
import org.json.JSONObject

private val aaModes =
    linkedMapOf(
        0 to "Выкл.",
        2 to "MSAA 2×",
        4 to "MSAA 4×",
        8 to "MSAA 8×",
        1 to "FXAA",
        3 to "MSAA 2× + FXAA",
        5 to "MSAA 4× + FXAA",
    )

data class SceneSelection(val clips: List<Int>, val interval: Int) {
    companion object {
        fun from(
            cfg: JSONObject,
            names: List<String>,
            screen: String,
            scope: String = "pheony:",
        ): SceneSelection {
            val key = "${scope}$screen"
            val default =
                if (scope != "pheony:") names.first()
                else if (screen == "lock") "Idle_AFK" else "MC_Idle_Loop"
            val single =
                names.indexOf(cfg.optString(key + "Clip", default)).takeIf { it >= 0 }
                    ?: names.indexOf(default).coerceAtLeast(0)
            if (!cfg.optBoolean(key + "Random")) return SceneSelection(listOf(single), 0)
            val saved = cfg.optJSONArray(key + "Pool")
            val pool =
                if (saved == null) listOf(single)
                else
                    List(saved.length()) { names.indexOf(saved.optString(it)) }
                        .filter { it >= 0 }
                        .distinct()
            return SceneSelection(
                pool.ifEmpty { listOf(single) },
                cfg.optInt(key + "Interval", 10).coerceIn(1, 120),
            )
        }
    }
}

// Same values as the native playback policy in state[24].
private fun JSONObject.endMode(key: String): Int =
    when {
        optBoolean(key + "Repeat") -> 1
        optBoolean(key + "ReturnToIdle") -> -1
        else -> 0
    }

class ScenePlayback {
    private var lockMode = 0
    private var homeMode = 0

    fun endMode(locked: Boolean) = if (locked) lockMode else homeMode

    private lateinit var lock: SceneSelection
    private lateinit var home: SceneSelection
    private var last: SceneSelection? = null
    private var lastLocked = false
    private var id = -1
    private var elapsed = 0f
    var automatic = false
        private set

    var waiting = false

    fun configure(cfg: JSONObject, names: List<String>, scope: String = "pheony:") {
        lockMode = cfg.endMode(scope + "lock")
        homeMode = cfg.endMode(scope + "home")
        lock = SceneSelection.from(cfg, names, "lock", scope)
        home = SceneSelection.from(cfg, names, "home", scope)
    }

    fun frame(locked: Boolean, dt: Float): Int {
        val next = if (locked) lock else home
        automatic = false
        if (!waiting) elapsed += dt
        if (
            lastLocked != locked ||
                last != next ||
                (next.clips.size > 1 && elapsed >= next.interval)
        ) {
            automatic = lastLocked == locked && last == next
            id =
                if (next.clips.size == 1) next.clips.first()
                else next.clips.filter { it != id }.random()
            elapsed = 0f
            lastLocked = locked
            last = next
        }
        return id
    }
}

data class SceneCamera(
    val x: Float,
    val y: Float,
    val z: Float,
    val yaw: Float,
    val pitch: Float,
    val roll: Float,
    val focalMm: Float,
)

object SceneConfig {
    val DEFAULT_LOCK_CAM = SceneCamera(0.0f, 1.36f, 1.88f, 0.0f, -2.0f, 0.0f, 52.0f)
    val DEFAULT_HOME_CAM = SceneCamera(0.0f, 0.92f, 3.32f, 0.0f, -2.0f, 0.0f, 40.0f)
    const val DEFAULT_BG_COLOR = 0xff1c1f33.toInt()

    fun cam(cfg: JSONObject, prefix: String, def: SceneCamera) =
        SceneCamera(
            x = cfg.optDouble("${prefix}X", def.x.toDouble()).toFloat(),
            y = cfg.optDouble("${prefix}Y", def.y.toDouble()).toFloat(),
            z = cfg.optDouble("${prefix}Z", def.z.toDouble()).toFloat(),
            yaw = cfg.optDouble("${prefix}Yaw", def.yaw.toDouble()).toFloat(),
            pitch = cfg.optDouble("${prefix}Pitch", def.pitch.toDouble()).toFloat(),
            roll = cfg.optDouble("${prefix}Roll", def.roll.toDouble()).toFloat(),
            focalMm =
                cfg.optDouble("${prefix}Focal", def.focalMm.toDouble())
                    .toFloat()
                    .coerceIn(18f, 135f),
        )

    fun putCam(cfg: JSONObject, prefix: String, c: SceneCamera) {
        cfg.put("${prefix}X", c.x.toDouble())
        cfg.put("${prefix}Y", c.y.toDouble())
        cfg.put("${prefix}Z", c.z.toDouble())
        cfg.put("${prefix}Yaw", c.yaw.toDouble())
        cfg.put("${prefix}Pitch", c.pitch.toDouble())
        cfg.put("${prefix}Roll", c.roll.toDouble())
        cfg.put("${prefix}Focal", c.focalMm.toDouble())
    }

    fun buildParams(cfg: JSONObject, scope: String = "pheony:"): FloatArray {
        val bg = cfg.optInt("${scope}bgColor", DEFAULT_BG_COLOR)
        val lock = cam(cfg, "${scope}lockCam", DEFAULT_LOCK_CAM)
        val home = cam(cfg, "${scope}homeCam", DEFAULT_HOME_CAM)
        return floatArrayOf(
            // [0..2] bgR, bgG, bgB
            Color.red(bg) / 255f,
            Color.green(bg) / 255f,
            Color.blue(bg) / 255f,
            // [3..9] lockCam
            lock.x,
            lock.y,
            lock.z,
            lock.yaw,
            lock.pitch,
            lock.roll,
            lock.focalMm,
            // [10..16] homeCam
            home.x,
            home.y,
            home.z,
            home.yaw,
            home.pitch,
            home.roll,
            home.focalMm,
            // [17] transitionSec
            cfg.optDouble("${scope}camTrans", 0.75).toFloat().coerceIn(0.15f, 4.0f),
            // [18..29] shader tweaks
            cfg.optDouble("${scope}lightYaw", 28.0).toFloat(),
            cfg.optDouble("${scope}lightPitch", 24.0).toFloat(),
            cfg.optDouble("${scope}rimIntensity", 0.85).toFloat(),
            cfg.optDouble("${scope}toonThreshold", 0.44).toFloat(),
            cfg.optDouble("${scope}shadowWarmth", -0.15).toFloat(),
            cfg.optDouble("${scope}specularStrength", 0.70).toFloat(),
            cfg.optDouble("${scope}ambientLift", 0.25).toFloat(),
            cfg.optDouble("${scope}outlineWidth", 0.0022).toFloat(),
            cfg.optDouble("${scope}vignetteStrength", 0.38).toFloat(),
            if (cfg.optBoolean("${scope}useWeapons", true)) 1f else 0f,
            cfg.optDouble("${scope}bokehStrength", 0.65).toFloat(),
            cfg.optDouble("${scope}modelRotY", 0.0).toFloat(),
            cfg.optDouble("${scope}parallax", 1.0).toFloat().coerceIn(0f, 2f),
            if (cfg.optBoolean("${scope}follow", true)) 1f else 0f,
            cfg.optInt("${scope}msaa", 2).takeIf { it in aaModes }?.toFloat() ?: 2f,
            cfg.optDouble("${scope}ease1", 0.0).coerceIn(0.0, 1.0).toFloat(),
            cfg.optDouble("${scope}ease2", 1.0).coerceIn(0.0, 1.0).toFloat(),
            cfg.optDouble("${scope}arcX", 0.0).coerceIn(-1.0, 1.0).toFloat(),
            cfg.optDouble("${scope}arcY", 0.0).coerceIn(-1.0, 1.0).toFloat(),
            cfg.optDouble("${scope}crossfade", 0.28).coerceIn(0.05, 0.8).toFloat(),
            0f, // automatic request / native queue status
            if (cfg.optBoolean("${scope}bridges", true)) 1f else 0f,
        )
    }
}

fun MainActivity.sceneSettings(onSaved: () -> Unit) {
    val entry = current ?: return
    val scope = entry.path.scenePrefix()
    val names = modelClips(entry.path)
    val script = SceneScript(source(entry.path)[4], scope)
    val draft = script.defaults(JSONObject(cfg.toString()))
    val previous = player.previewLockOverride
    var screen = if (previous == true) "lock" else "home"
    val content = col()
    val tabs = row()
    val box = col()
    val indicator = Selection(this, tabs, true)
    content.add(indicator.frame)
    content.add(box)
    var graph: View? = null
    fun live() {
        graph?.invalidate()
        player.updateOptions(draft)
    }
    fun section(title: String) {
        box.add(label(title, 16, mint, true), gap = 14)
    }

    fun floatSlider(
        key: String,
        title: String,
        initial: Double,
        lo: Double,
        hi: Double,
        step: Double,
        fmt: (Double) -> String,
    ) {
        val line = row()
        line.add(label(title, 14), 0, WRAP_CONTENT, 1f)
        val valTv = label("", 13, mint, true).apply { typeface = Typeface.MONOSPACE }
        line.add(valTv, WRAP_CONTENT, WRAP_CONTENT)
        box.add(line, gap = 6)
        val cur = draft.optDouble(key, initial).coerceIn(lo, hi)
        val maxSteps = ((hi - lo) / step).roundToInt().coerceAtLeast(1)
        val seek =
            com.google.android.material.slider.Slider(this@sceneSettings).apply {
                contentDescription = title
                valueFrom = 0f
                valueTo = maxSteps.toFloat()
                stepSize = 1f
                isTickVisible = false
                value = ((cur - lo) / step).roundToInt().coerceIn(0, maxSteps).toFloat()
                setLabelFormatter { fmt(lo + it * step) }
                addOnChangeListener { _, v, user ->
                    if (user) {
                        val newValue = lo + v * step
                        valTv.text = fmt(newValue)
                        draft.put(key, newValue)
                        live()
                    }
                }
            }
        valTv.text = fmt(cur)
        box.add(seek, MATCH_PARENT, 48.dp)
    }

    fun animations() {
        val key = "${scope}$screen"
        val single =
            SceneSelection.from(
                    JSONObject(draft.toString()).put(key + "Random", false),
                    names,
                    screen,
                    scope,
                )
                .clips
                .first()
        val pool =
            SceneSelection.from(
                    JSONObject(draft.toString()).put(key + "Random", true),
                    names,
                    screen,
                    scope,
                )
                .clips
                .map { names[it] }
                .toMutableSet()
        var chosen = names[single]
        val choose =
            button("") {}
                .apply {
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
        fun chooseSingle(name: String) {
            chosen = name
            choose.text = name.replace('_', ' ')
            draft.put(key + "Clip", name)
            live()
        }
        val selector =
            clipStepper(choose) { direction ->
                chooseSingle(names[(names.indexOf(chosen) + direction + names.size) % names.size])
            }
        val interval = col()
        fun refresh() {
            val shuffle = draft.optBoolean(key + "Random")
            val arrowVisibility = if (!shuffle && names.size > 1) View.VISIBLE else View.GONE
            selector.getChildAt(0).visibility = arrowVisibility
            selector.getChildAt(2).visibility = arrowVisibility
            choose.text =
                if (shuffle && pool.size > 1) "Выбрано анимаций · ${pool.size}"
                else (if (shuffle) pool.first() else chosen).replace('_', ' ')
            interval.visibility = if (shuffle && pool.size > 1) View.VISIBLE else View.GONE
        }
        val random =
            com.google.android.material.materialswitch.MaterialSwitch(this).apply {
                text = "Случайный порядок"
                setTextColor(white)
                textSize = 15f
                minHeight = 48.dp
                isChecked = draft.optBoolean(key + "Random")
                setOnCheckedChangeListener { _, on ->
                    if (on && !draft.has(key + "Pool")) {
                        pool.clear()
                        pool.add(chosen)
                    }
                    draft.put(key + "Random", on)
                    refresh()
                    live()
                }
            }
        val ordinary = col()
        if (script.supportsSequence) {
            val sequenceBox = col()
            val saved = draft.optJSONArray(key + "Steps")
            val steps =
                (0 until (saved?.length() ?: 0))
                    .mapNotNull { i -> saved?.optString(i)?.takeIf { it in names } }
                    .take(64)
                    .toMutableList()
            if (steps.isEmpty()) steps.add(chosen)
            var from = draft.optInt(key + "LoopFrom", -1).takeIf { it in steps.indices } ?: -1
            val toggle =
                com.google.android.material.materialswitch.MaterialSwitch(this).apply {
                    text = "Цепочка анимаций"
                    setTextColor(white)
                    textSize = 15f
                    minHeight = 48.dp
                    isChecked = draft.optBoolean(key + "Sequence")
                }
            fun renderSteps() {
                ordinary.visibility = if (toggle.isChecked) View.GONE else View.VISIBLE
                sequenceBox.visibility = if (toggle.isChecked) View.VISIBLE else View.GONE
                sequenceBox.removeAllViews()
                if (!toggle.isChecked) return
                fun applySteps() {
                    draft.put(key + "Sequence", toggle.isChecked)
                    draft.put(key + "Steps", org.json.JSONArray(steps))
                    draft.put(key + "LoopFrom", from)
                    live()
                    renderSteps()
                }
                fun pickStep(index: Int) {
                    pickClip(
                        content,
                        names,
                        key,
                        draft,
                        steps.getOrNull(index) ?: steps.last(),
                        confirm = if (index == steps.size) "Добавить" else "Заменить",
                    ) { result ->
                        if (index == steps.size) steps.add(result.first())
                        else steps[index] = result.first()
                        applySteps()
                    }
                }
                sequenceBox.add(
                    label(
                        "Каждый шаг проигрывается один раз. Нажмите на название для замены.",
                        13,
                        muted,
                    )
                )
                steps.forEachIndexed { i, name ->
                    val line = row()
                    val prefix = if (from == i) "↻ " else ""
                    line.add(
                        button("$prefix${i+1}  ·  ${name.replace('_',' ')}") { pickStep(i) },
                        0,
                        WRAP_CONTENT,
                        1f,
                    )
                    line.add(
                        button("•••") {
                                val actions = mutableListOf<Pair<String, () -> Unit>>()
                                fun move(j: Int) {
                                    java.util.Collections.swap(steps, i, j)
                                    from =
                                        when (from) {
                                            i -> j
                                            j -> i
                                            else -> from
                                        }
                                }
                                if (i > 0) actions.add("Переместить выше" to { move(i - 1) })
                                if (i < steps.lastIndex)
                                    actions.add("Переместить ниже" to { move(i + 1) })
                                if (steps.size < 64)
                                    actions.add(
                                        "Дублировать" to
                                            {
                                                steps.add(i + 1, name)
                                                if (from > i) from++
                                            }
                                    )
                                actions.add("Повторять с этого шага" to { from = i })
                                if (steps.size > 1)
                                    actions.add(
                                        "Удалить шаг" to
                                            {
                                                steps.removeAt(i)
                                                if (from == i) from = -1 else if (from > i) from--
                                            }
                                    )
                                menuSheet("Шаг ${i+1}", actions.map { it.first }.toTypedArray()) { j
                                    ->
                                    actions[j].second()
                                    applySteps()
                                }
                            }
                            .apply { contentDescription = "Действия шага ${i+1}" },
                        gap = 6,
                        w = 58.dp,
                    )
                    sequenceBox.add(line, gap = 6)
                }
                if (steps.size < 64)
                    sequenceBox.add(button("+  Добавить шаг") { pickStep(steps.size) }, gap = 8)
                val ends =
                    listOf("Оставить последнюю позу") +
                        steps.indices.map { "Повторять с шага ${it+1}" }
                sequenceBox.add(
                    button(ends[from + 1], true) {
                        menuSheet("После последнего шага", ends.toTypedArray(), from + 1) { i ->
                            from = i - 1
                            applySteps()
                        }
                    },
                    gap = 8,
                )
            }
            toggle.setOnCheckedChangeListener { _, on ->
                draft.put(key + "Sequence", on)
                draft.put(key + "Steps", org.json.JSONArray(steps))
                renderSteps()
                live()
            }
            box.add(toggle)
            box.add(sequenceBox)
            renderSteps()
        }
        box.add(ordinary)
        ordinary.add(random)
        ordinary.add(selector)
        ordinary.add(interval)
        val legacyIdle = !script.hasCompleteGraph(names)
        val modes =
            if (legacyIdle)
                arrayOf("Вернуться в ожидание", "Повторять действие", "Повторять только клип")
            else arrayOf("По правилам сцены", "Повторять только клип")
        fun modeIndex() = if (legacyIdle) draft.endMode(key) + 1 else maxOf(0, draft.endMode(key))
        val mode = button(modes[modeIndex()]) {}
        mode.openOnClick {
            menuSheet("После завершения", modes, modeIndex()) { i ->
                draft.put(key + "Repeat", i == modes.lastIndex)
                draft.put(key + "ReturnToIdle", legacyIdle && i == 0)
                mode.text = modes[i]
                live()
            }
        }
        ordinary.add(mode)
        ordinary.add(
            label(
                "Повтор действия сохраняет вступление, цикл и концовку, если они есть. Повтор клипа проигрывает только выбранный фрагмент.",
                13,
                muted,
            )
        )
        val seconds = button("Смена через ${draft.optInt(key+"Interval",10)} с") {}
        interval.add(seconds, gap = 6)
        seconds.openOnClick {
            val times = listOf(5, 8, 10, 15, 20, 30, 60)
            menuSheet(
                "Интервал",
                times.map { "$it с" }.toTypedArray(),
                times.indexOf(draft.optInt(key + "Interval", 10)),
            ) { i ->
                draft.put(key + "Interval", times[i])
                seconds.text = "Смена через ${times[i]} с"
                live()
            }
        }
        choose.openOnClick {
            val multi = random.isChecked
            pickClip(
                content,
                names,
                key,
                draft,
                if (multi) pool.first() else chosen,
                pool = if (multi) pool else null,
            ) { result ->
                if (multi) {
                    pool.clear()
                    pool.addAll(result)
                    draft.put(key + "Pool", org.json.JSONArray(pool.toList()))
                    refresh()
                    live()
                } else chooseSingle(result.first())
            }
        }
        refresh()
    }

    fun cameraSection(title: String, prefix: String, def: SceneCamera, copyFrom: String? = null) {
        section(title)
        val presetRow = row()
        val presets =
            listOf(
                "Портрет" to SceneConfig.DEFAULT_LOCK_CAM,
                "По пояс" to SceneCamera(0f, 1.12f, 2.25f, 0f, -2f, 0f, 48f),
                "Полный рост" to SceneConfig.DEFAULT_HOME_CAM,
                "Сбоку" to SceneCamera(1.05f, 1.18f, 1.95f, -28f, -3f, 0f, 50f),
            )
        val slidersHolder = col()
        fun rebuildSliders() {
            slidersHolder.removeAllViews()
            fun addBar(
                key: String,
                lbl: String,
                init: Double,
                lo: Double,
                hi: Double,
                st: Double,
                fmt: (Double) -> String,
            ) {
                val line = row()
                line.add(label(lbl, 13), 0, WRAP_CONTENT, 1f)
                val valTv = label("", 12, mint, true).apply { typeface = Typeface.MONOSPACE }
                line.add(valTv, WRAP_CONTENT, WRAP_CONTENT)
                slidersHolder.add(line, gap = 5)
                val cur = draft.optDouble(key, init).coerceIn(lo, hi)
                val maxS = ((hi - lo) / st).roundToInt().coerceAtLeast(1)
                val seek =
                    com.google.android.material.slider.Slider(this@sceneSettings).apply {
                        contentDescription = lbl
                        valueFrom = 0f
                        valueTo = maxS.toFloat()
                        stepSize = 1f
                        isTickVisible = false
                        value = ((cur - lo) / st).roundToInt().coerceIn(0, maxS).toFloat()
                        setLabelFormatter { fmt(lo + it * st) }
                        addOnChangeListener { _, v, user ->
                            if (user) {
                                val newValue = lo + v * st
                                valTv.text = fmt(newValue)
                                draft.put(key, newValue)
                                live()
                            }
                        }
                    }
                valTv.text = fmt(cur)
                slidersHolder.add(seek, MATCH_PARENT, 48.dp)
            }
            addBar(
                "${prefix}Focal",
                "Фокусное расстояние",
                def.focalMm.toDouble(),
                18.0,
                135.0,
                1.0,
            ) {
                "${it.roundToInt()} мм"
            }
            addBar("${prefix}X", "Координата X (лево/право)", def.x.toDouble(), -3.0, 3.0, 0.02) {
                String.format(java.util.Locale.US, "%.2f м", it)
            }
            addBar("${prefix}Y", "Координата Y (высота)", def.y.toDouble(), 0.2, 2.5, 0.02) {
                String.format(java.util.Locale.US, "%.2f м", it)
            }
            addBar("${prefix}Z", "Координата Z (дистанция)", def.z.toDouble(), 0.5, 5.5, 0.02) {
                String.format(java.util.Locale.US, "%.2f м", it)
            }
            addBar("${prefix}Yaw", "Направление (Yaw)", def.yaw.toDouble(), -180.0, 180.0, 1.0) {
                "${it.roundToInt()}°"
            }
            addBar("${prefix}Pitch", "Наклон (Pitch)", def.pitch.toDouble(), -60.0, 60.0, 1.0) {
                "${it.roundToInt()}°"
            }
            addBar("${prefix}Roll", "Крен (Roll)", def.roll.toDouble(), -45.0, 45.0, 1.0) {
                "${it.roundToInt()}°"
            }
        }
        presets.forEachIndexed { i, (name, cam) ->
            presetRow.add(
                button(name) {
                        SceneConfig.putCam(draft, prefix, cam)
                        live()
                        rebuildSliders()
                    }
                    .apply {
                        textSize = 12f
                        minHeight = 36.dp
                        pad(10, 4)
                    },
                WRAP_CONTENT,
                WRAP_CONTENT,
                gap = if (i == 0) 0 else 6,
            )
        }
        if (copyFrom != null) {
            presetRow.add(
                button("Копия с блокировки") {
                        SceneConfig.putCam(
                            draft,
                            prefix,
                            SceneConfig.cam(draft, copyFrom, SceneConfig.DEFAULT_LOCK_CAM),
                        )
                        live()
                        rebuildSliders()
                    }
                    .apply {
                        textSize = 12f
                        minHeight = 36.dp
                        pad(10, 4)
                    },
                WRAP_CONTENT,
                WRAP_CONTENT,
                gap = 6,
            )
        }
        box.add(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(presetRow)
            },
            gap = 4,
        )
        rebuildSliders()
        box.add(slidersHolder, gap = 4)
    }

    fun common() {
        section("Оба экрана")
        if (script.enabled("background")) {
            val bgRow =
                row().apply {
                    pad(14, 10)
                    background = bg(surfaceContainer, 14, outlineVariant, 1)
                    minimumHeight = 52.dp
                }
            val swatch = View(this)
            val bgHex = label("", 14, mint, true).apply { typeface = Typeface.MONOSPACE }
            fun syncBg() {
                val c = draft.optInt("${scope}bgColor", SceneConfig.DEFAULT_BG_COLOR)
                swatch.background =
                    GradientDrawable().apply {
                        setColor(c)
                        cornerRadius = 10.dp.toFloat()
                        setStroke(1.dp, 0x55ffffff)
                    }
                bgHex.text = String.format("#%06X", 0xFFFFFF and c)
            }
            syncBg()
            bgRow.add(swatch, 32.dp, 32.dp)
            bgRow.add(label("Цвет фона", 15), 0, WRAP_CONTENT, 1f, 12)
            bgRow.add(bgHex, WRAP_CONTENT, WRAP_CONTENT, gap = 6)
            bgRow.openOnClick {
                colorPickerDialog(
                    "Цвет фона",
                    draft.optInt("${scope}bgColor", SceneConfig.DEFAULT_BG_COLOR),
                ) { picked ->
                    draft.put("${scope}bgColor", picked)
                    syncBg()
                    live()
                }
            }
            box.add(bgRow, gap = 6)
        }
        if (script.enabled("quality")) {
            val levels = aaModes.keys.toList()
            val aa = aaModes.values.toTypedArray()
            var index = levels.indexOf(draft.optInt("${scope}msaa", 2)).takeIf { it >= 0 } ?: 1
            val selector = button("Сглаживание · " + aa[index]) {}
            selector.openOnClick {
                menuSheet("Сглаживание", aa, index) { i ->
                    index = i
                    selector.text = "Сглаживание · " + aa[i]
                    draft.put("${scope}msaa", levels[i])
                    live()
                }
            }
            box.add(selector, gap = 10)
            box.add(
                label(
                    "FXAA смягчает контрастные края. MSAA сохраняет резкость деталей. Число выборок зависит от GPU.",
                    13,
                    muted,
                ),
                gap = 4,
            )
        }
        if (script.enabled("animation")) {
            section("Смена анимаций")
            box.add(
                com.google.android.material.materialswitch.MaterialSwitch(this).apply {
                    text = "Использовать переходные клипы"
                    setTextColor(white)
                    minHeight = 48.dp
                    isChecked = draft.optBoolean("${scope}bridges", true)
                    setOnCheckedChangeListener { _, v ->
                        draft.put("${scope}bridges", v)
                        live()
                    }
                }
            )
            box.add(
                label(
                    "При автосмене персонаж завершит действие. Если есть подходящие клипы, он начнёт и закончит движение с их помощью.",
                    13,
                    muted,
                )
            )
            floatSlider("${scope}crossfade", "Смешивание поз", 0.28, 0.05, 0.8, 0.01) {
                "${(it*1000).roundToInt()} мс"
            }
        }
        if (script.enabled("flight")) {
            section("Перелёт камеры")
            floatSlider("${scope}camTrans", "Длительность перехода камеры", 0.75, 0.2, 3.0, 0.05) {
                String.format(java.util.Locale.US, "%.2f сек", it)
            }
            val curve =
                object : View(this@sceneSettings) {
                    val paint =
                        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE
                            strokeWidth = 2.dp.toFloat()
                        }

                    override fun onDraw(canvas: android.graphics.Canvas) {
                        val a = draft.optDouble("${scope}ease1", 0.0).toFloat().coerceIn(0f, 1f)
                        val b = draft.optDouble("${scope}ease2", 1.0).toFloat().coerceIn(0f, 1f)
                        val pad = 12.dp.toFloat()
                        val w = width - 2 * pad
                        val h = height - 2 * pad
                        canvas.translate(pad, pad)
                        paint.color = 0x44ffffff
                        canvas.drawLine(0f, h, w, 0f, paint)
                        paint.color = mint
                        canvas.drawPath(
                            android.graphics.Path().apply {
                                moveTo(0f, h)
                                cubicTo(w / 3, h * (1 - a), 2 * w / 3, h * (1 - b), w, 0f)
                            },
                            paint,
                        )
                    }
                }
            curve.background = bg(surfaceContainer, 14, outlineVariant, 1)
            graph = curve
            box.add(curve, MATCH_PARENT, 96.dp)
            box.add(
                label(
                    "Кривая показывает путь от начала до конца перелёта во времени. Чем круче линия, тем быстрее камера.",
                    13,
                    muted,
                ),
                gap = 4,
            )
            fun value(v: Double) = String.format(java.util.Locale.getDefault(), "%.2f", v)
            floatSlider("${scope}ease1", "Первая точка кривой", 0.0, 0.0, 1.0, 0.01, ::value)
            floatSlider("${scope}ease2", "Вторая точка кривой", 1.0, 0.0, 1.0, 0.01, ::value)
            floatSlider("${scope}arcX", "Изгиб в сторону", 0.0, -1.0, 1.0, 0.01, ::value)
            floatSlider("${scope}arcY", "Изгиб по высоте", 0.0, -1.0, 1.0, 0.01, ::value)
        }
    }
    val screens = listOf("lock" to "Блокировка", "home" to "Главный", "both" to "Общее")
    fun rebuild() {
        if (tabs.childCount == 0)
            screens.forEachIndexed { i, (id, title) ->
                tabs.add(
                    button(title) {
                            if (screen == id) return@button
                            screen = id
                            if (id != "both") player.previewLockOverride = id == "lock"
                            rebuild()
                            box.arrive(14.dp)
                        }
                        .apply {
                            textSize = 13f
                            pad(2, 4)
                        },
                    0,
                    44.dp,
                    1f,
                    if (i == 0) 0 else 4,
                )
            }
        indicator.select(screens.indexOfFirst { it.first == screen })
        box.removeAllViews()
        if (screen == "both") {
            common()
            if (script.enabled("parallax"))
                floatSlider("${scope}parallax", "Параллакс", 1.0, 0.0, 2.0, 0.1) {
                    String.format(java.util.Locale.getDefault(), "%.1f×", it)
                }
            if (script.enabled("tracking"))
                box.add(
                    com.google.android.material.materialswitch.MaterialSwitch(this).apply {
                        text = "Следить за головой"
                        setTextColor(white)
                        minHeight = 48.dp
                        isChecked = draft.optBoolean("${scope}follow", true)
                        setOnCheckedChangeListener { _, v ->
                            draft.put("${scope}follow", v)
                            live()
                        }
                    }
                )
        } else {
            if (script.enabled("animation")) animations()
            if (script.enabled("camera"))
                if (screen == "lock")
                    cameraSection("Камера", "${scope}lockCam", SceneConfig.DEFAULT_LOCK_CAM)
                else
                    cameraSection(
                        "Камера",
                        "${scope}homeCam",
                        SceneConfig.DEFAULT_HOME_CAM,
                        "${scope}lockCam",
                    )
        }
        box.add(
            button("Сбросить эту вкладку") {
                val prefix = "${scope}$screen"
                draft
                    .keys()
                    .asSequence()
                    .toList()
                    .filter {
                        if (screen == "both")
                            it in
                                listOf(
                                    "${scope}parallax",
                                    "${scope}follow",
                                    "${scope}camTrans",
                                    "${scope}msaa",
                                    "${scope}ease1",
                                    "${scope}ease2",
                                    "${scope}arcX",
                                    "${scope}arcY",
                                    "${scope}crossfade",
                                    "${scope}bridges",
                                    "${scope}bgColor",
                                )
                        else it.startsWith(prefix)
                    }
                    .forEach { draft.remove(it) }
                val restored = script.defaults(draft)
                restored.keys().forEach { if (!draft.has(it)) draft.put(it, restored.get(it)) }
                rebuild()
                live()
            },
            gap = 12,
        )
    }
    rebuild()
    dialog(
            "Сцена",
            content,
            compact = true,
            expanded = {
                script.supportsSequence &&
                    screen != "both" &&
                    draft.optBoolean("${scope}${screen}Sequence")
            },
        ) {
            cfg = draft
            saveOptions()
            onSaved()
        }
        .setOnDismissListener {
            player.previewLockOverride = previous
            player.updateOptions(cfg)
        }
}
