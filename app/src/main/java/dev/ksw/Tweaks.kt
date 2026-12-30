package dev.ksw

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.widget.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class TweakEntry(
    val kind: String, // "float" | "int" | "bool" | "color" | "vec3" | "define-float" | "define-int"
    val name: String,
    val label: String,
    val line: Int,
    val declaration: String,
    val defaultValue: Any,
    var value: Any,
    val min: Double = 0.0,
    val max: Double = 1.0,
    val step: Double = 0.01,
)

object ShaderTweaks {
    private val rangeRe =
        Regex(
            """@range\s*\(\s*([+-]?\d*\.?\d+)\s*,\s*([+-]?\d*\.?\d+)(?:\s*,\s*([+-]?\d*\.?\d+))?\s*\)"""
        )
    private val labelRe = Regex("""@label\s*\(\s*["']([^"']+)["']\s*\)""")
    private val colorRe = Regex("""@color\b""")
    private val vec3Re = Regex("""@vec3\b""")
    private val hiddenRe = Regex("""@hidden\b""")

    private val floatDeclRe =
        Regex(
            """^\s*(?:uniform\s+|const\s+)?float\s+([A-Za-z_]\w*)\s*=\s*([+-]?(?:\d+\.?\d*|\.\d+))\s*;"""
        )
    private val intDeclRe =
        Regex("""^\s*(?:uniform\s+|const\s+)?int\s+([A-Za-z_]\w*)\s*=\s*([+-]?\d+)\s*;""")
    private val boolDeclRe =
        Regex("""^\s*(?:uniform\s+|const\s+)?bool\s+([A-Za-z_]\w*)\s*=\s*(true|false)\s*;""")
    private val vec3DeclRe =
        Regex(
            """^\s*(?:uniform\s+|const\s+)?vec3\s+([A-Za-z_]\w*)\s*=\s*vec3\s*\(\s*([+-]?\d*\.?\d+)\s*,\s*([+-]?\d*\.?\d+)\s*,\s*([+-]?\d*\.?\d+)\s*\)\s*;"""
        )
    private val defFloatRe = Regex("""^\s*#define\s+([A-Za-z_]\w*)\s+([+-]?\d+\.\d*|\.\d+)\s*$""")
    private val defIntRe = Regex("""^\s*#define\s+([A-Za-z_]\w*)\s+([+-]?\d+)\s*$""")

    private val floatReplRe =
        Regex(
            """^(\s*(?:uniform\s+|const\s+)?float\s+\w+\s*=\s*)([+-]?(?:\d+\.?\d*|\.\d+))(\s*;)"""
        )
    private val intReplRe =
        Regex("""^(\s*(?:uniform\s+|const\s+)?int\s+\w+\s*=\s*)([+-]?\d+)(\s*;)""")
    private val boolReplRe =
        Regex("""^(\s*(?:uniform\s+|const\s+)?bool\s+\w+\s*=\s*)(true|false)(\s*;)""")
    private val vec3ReplRe =
        Regex(
            """^(\s*(?:uniform\s+|const\s+)?vec3\s+\w+\s*=\s*vec3\s*\(\s*)([+-]?\d*\.?\d+)(\s*,\s*)([+-]?\d*\.?\d+)(\s*,\s*)([+-]?\d*\.?\d+)(\s*\)\s*;)"""
        )
    private val defFloatReplRe = Regex("""^(\s*#define\s+\w+\s+)([+-]?\d+\.\d*|\.\d+)(\s*)$""")
    private val defIntReplRe = Regex("""^(\s*#define\s+\w+\s+)([+-]?\d+)(\s*)$""")

    private fun guessFloatMin(v: Double): Double =
        when {
            v in 0.0..1.0 -> 0.0
            v in -1.0..1.0 -> -1.0
            v >= 0.0 -> 0.0
            else -> -max(1.0, abs(v) * 4.0)
        }

    private fun guessFloatMax(v: Double): Double =
        when {
            v in 0.0..1.0 -> 1.0
            v in -1.0..1.0 -> 1.0
            else -> max(1.0, abs(v) * 4.0)
        }

    fun formatFloat(v: Double): String {
        if (!v.isFinite()) return "0.0"
        val r = v.roundToInt().toDouble()
        if (abs(v - r) < 1e-6) return String.format(java.util.Locale.US, "%.1f", r)
        val s = String.format(java.util.Locale.US, "%.4f", v).trimEnd('0')
        return if (s.endsWith('.')) s + "0" else s
    }

    fun formatShort(v: Double): String =
        if (abs(v) < 0.01 && v != 0.0) String.format(java.util.Locale.US, "%.4f", v)
        else String.format(java.util.Locale.US, "%.3f", v)

    fun parse(code: String): List<TweakEntry> {
        val lines = code.split('\n')
        val out = mutableListOf<TweakEntry>()
        val seen = mutableSetOf<String>()
        var braceDepth = 0
        var inBlockComment = false

        for (i in lines.indices) {
            val origLine = lines[i]
            val sb = StringBuilder()
            var j = 0
            while (j < origLine.length) {
                if (inBlockComment) {
                    val end = origLine.indexOf("*/", j)
                    if (end < 0) j = origLine.length
                    else {
                        j = end + 2
                        inBlockComment = false
                    }
                } else {
                    val start = origLine.indexOf("/*", j)
                    if (start < 0) {
                        sb.append(origLine.substring(j))
                        break
                    }
                    sb.append(origLine.substring(j, start))
                    j = start + 2
                    inBlockComment = true
                }
            }
            var work = sb.toString()
            var metaComment = ""
            val ci = work.indexOf("//")
            if (ci >= 0) {
                metaComment = work.substring(ci + 2)
                work = work.substring(0, ci)
            }
            for (ch in work) {
                if (ch == '{') braceDepth++ else if (ch == '}') braceDepth = max(0, braceDepth - 1)
            }
            if (braceDepth > 0 || work.isBlank()) continue
            if (hiddenRe.containsMatchIn(metaComment)) continue

            val rm = rangeRe.find(metaComment)
            val metaMin = rm?.groupValues?.get(1)?.toDoubleOrNull()
            val metaMax = rm?.groupValues?.get(2)?.toDoubleOrNull()
            val metaStep =
                rm?.groupValues?.getOrNull(3)?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()
            val metaLabel = labelRe.find(metaComment)?.groupValues?.get(1)
            val forceColor = colorRe.containsMatchIn(metaComment)
            val forceVec3 = vec3Re.containsMatchIn(metaComment)

            val entry: TweakEntry? =
                when {
                    floatDeclRe.find(work) != null -> {
                        val m = floatDeclRe.find(work)!!
                        val v = m.groupValues[2].toDoubleOrNull() ?: 0.0
                        val lo = metaMin ?: guessFloatMin(v)
                        val hi = metaMax ?: guessFloatMax(v)
                        val st =
                            metaStep?.takeIf { it > 0 } ?: ((hi - lo) / 200.0).coerceAtLeast(1e-5)
                        TweakEntry(
                            "float",
                            m.groupValues[1],
                            metaLabel ?: m.groupValues[1],
                            i,
                            origLine,
                            v,
                            v,
                            lo,
                            hi,
                            st,
                        )
                    }
                    intDeclRe.find(work) != null -> {
                        val m = intDeclRe.find(work)!!
                        val v = m.groupValues[2].toIntOrNull() ?: 0
                        val lo = metaMin ?: min(0.0, v.toDouble())
                        val hi = metaMax ?: max(16.0, if (v > 0) v * 4.0 else 16.0)
                        TweakEntry(
                            "int",
                            m.groupValues[1],
                            metaLabel ?: m.groupValues[1],
                            i,
                            origLine,
                            v,
                            v,
                            lo,
                            hi,
                            1.0,
                        )
                    }
                    boolDeclRe.find(work) != null -> {
                        val m = boolDeclRe.find(work)!!
                        val v = m.groupValues[2] == "true"
                        TweakEntry(
                            "bool",
                            m.groupValues[1],
                            metaLabel ?: m.groupValues[1],
                            i,
                            origLine,
                            v,
                            v,
                        )
                    }
                    vec3DeclRe.find(work) != null -> {
                        val m = vec3DeclRe.find(work)!!
                        val r = m.groupValues[2].toDoubleOrNull() ?: 0.0
                        val g = m.groupValues[3].toDoubleOrNull() ?: 0.0
                        val b = m.groupValues[4].toDoubleOrNull() ?: 0.0
                        val inUnit = r in 0.0..1.0 && g in 0.0..1.0 && b in 0.0..1.0
                        val isColor = !forceVec3 && (forceColor || inUnit)
                        val arr = doubleArrayOf(r, g, b)
                        val lo = metaMin ?: if (isColor) 0.0 else min(-1.0, minOf(r, g, b))
                        val hi = metaMax ?: if (isColor) 1.0 else max(1.0, maxOf(r, g, b))
                        TweakEntry(
                            if (isColor) "color" else "vec3",
                            m.groupValues[1],
                            metaLabel ?: m.groupValues[1],
                            i,
                            origLine,
                            arr.copyOf(),
                            arr.copyOf(),
                            lo,
                            hi,
                            0.005,
                        )
                    }
                    defFloatRe.find(work) != null -> {
                        val m = defFloatRe.find(work)!!
                        val v = m.groupValues[2].toDoubleOrNull() ?: 0.0
                        val lo = metaMin ?: guessFloatMin(v)
                        val hi = metaMax ?: guessFloatMax(v)
                        val st =
                            metaStep?.takeIf { it > 0 } ?: ((hi - lo) / 200.0).coerceAtLeast(1e-5)
                        TweakEntry(
                            "define-float",
                            m.groupValues[1],
                            metaLabel ?: m.groupValues[1],
                            i,
                            origLine,
                            v,
                            v,
                            lo,
                            hi,
                            st,
                        )
                    }
                    defIntRe.find(work) != null -> {
                        val m = defIntRe.find(work)!!
                        val v = m.groupValues[2].toIntOrNull() ?: 0
                        val lo = metaMin ?: min(0.0, v.toDouble())
                        val hi = metaMax ?: max(16.0, if (v > 0) v * 4.0 else 16.0)
                        TweakEntry(
                            "define-int",
                            m.groupValues[1],
                            metaLabel ?: m.groupValues[1],
                            i,
                            origLine,
                            v,
                            v,
                            lo,
                            hi,
                            1.0,
                        )
                    }
                    else -> null
                }
            if (entry != null && seen.add(entry.name)) out.add(entry)
        }
        return out
    }

    fun isSame(a: Any, b: Any): Boolean =
        when {
            a is DoubleArray && b is DoubleArray ->
                abs(a[0] - b[0]) < 1e-6 && abs(a[1] - b[1]) < 1e-6 && abs(a[2] - b[2]) < 1e-6
            a is Number && b is Number -> abs(a.toDouble() - b.toDouble()) < 1e-6
            else -> a == b
        }

    fun cloneValue(v: Any): Any = if (v is DoubleArray) v.copyOf() else v

    fun mergeCurrent(original: String, current: String): List<TweakEntry> {
        val defaults = parse(original).associateBy { it.name }
        if (current.isBlank()) return defaults.values.toList()
        return parse(current).map { c ->
            val base = defaults[c.name]
            if (base != null && base.kind == c.kind)
                c.copy(defaultValue = cloneValue(base.defaultValue))
            else c
        }
    }

    fun rewrite(baseCode: String, entries: List<TweakEntry>): String {
        val lines = baseCode.split('\n').toMutableList()
        val lineByName = parse(baseCode).associateBy { it.name }
        for (t in entries) {
            val original = lineByName[t.name] ?: continue
            if (original.kind != t.kind || isSame(original.value, t.value)) continue
            val idx = original.line
            if (idx !in lines.indices) continue
            lines[idx] = rewriteLine(lines[idx], t)
        }
        return lines.joinToString("\n")
    }

    private fun rewriteLine(line: String, t: TweakEntry): String =
        when (t.kind) {
            "float" ->
                floatReplRe.replace(line) { m ->
                    m.groupValues[1] +
                        formatFloat((t.value as Number).toDouble()) +
                        m.groupValues[3]
                }
            "int" ->
                intReplRe.replace(line) { m ->
                    m.groupValues[1] + (t.value as Number).toInt().toString() + m.groupValues[3]
                }
            "bool" ->
                boolReplRe.replace(line) { m ->
                    m.groupValues[1] + (if (t.value == true) "true" else "false") + m.groupValues[3]
                }
            "color",
            "vec3" -> {
                val arr = t.value as DoubleArray
                vec3ReplRe.replace(line) { m ->
                    m.groupValues[1] +
                        formatFloat(arr[0]) +
                        m.groupValues[3] +
                        formatFloat(arr[1]) +
                        m.groupValues[5] +
                        formatFloat(arr[2]) +
                        m.groupValues[7]
                }
            }
            "define-float" ->
                defFloatReplRe.replace(line) { m ->
                    m.groupValues[1] +
                        formatFloat((t.value as Number).toDouble()) +
                        m.groupValues[3]
                }
            "define-int" ->
                defIntReplRe.replace(line) { m ->
                    m.groupValues[1] + (t.value as Number).toInt().toString() + m.groupValues[3]
                }
            else -> line
        }

    fun toHex(r: Double, g: Double, b: Double): String {
        val ri = (r * 255).roundToInt().coerceIn(0, 255)
        val gi = (g * 255).roundToInt().coerceIn(0, 255)
        val bi = (b * 255).roundToInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", ri, gi, bi)
    }
}

fun MainActivity.colorPickerDialog(title: String, initial: Int, onPicked: (Int) -> Unit) {
    val box = col()
    val rgb = intArrayOf(Color.red(initial), Color.green(initial), Color.blue(initial))
    val previewSwatch = View(this)
    val hexField =
        field("#RRGGBB", String.format("#%06X", 0xFFFFFF and Color.rgb(rgb[0], rgb[1], rgb[2])))
    hexField.typeface = Typeface.MONOSPACE
    val bars = mutableListOf<com.google.android.material.slider.Slider>()
    val labels = mutableListOf<TextView>()
    var updatingFromCode = false

    fun updatePreview(syncHex: Boolean = true) {
        val colInt = Color.rgb(rgb[0], rgb[1], rgb[2])
        previewSwatch.background = bg(colInt, 14)
        labels.forEachIndexed { i, tv -> tv.text = rgb[i].toString() }
        if (syncHex && !updatingFromCode) {
            updatingFromCode = true
            hexField.setText(String.format("#%06X", 0xFFFFFF and colInt))
            hexField.setSelection(hexField.text.length)
            updatingFromCode = false
        }
    }

    box.add(previewSwatch, MATCH_PARENT, 56.dp)
    box.add(hexField, MATCH_PARENT, WRAP_CONTENT, gap = 10)

    // Preset aesthetic swatches
    val presets =
        intArrayOf(
            0xff1c1f33.toInt(),
            0xff0d111a.toInt(),
            0xff2b1b2e.toInt(),
            0xff1b2b34.toInt(),
            0xff3b2330.toInt(),
            0xff242138.toInt(),
            0xffefe8ef.toInt(),
            0xffd7e5f2.toInt(),
            0xfff5d7df.toInt(),
        )
    val swatchRow = row().apply { pad(0, 6) }
    presets.forEachIndexed { idx, p ->
        val dot =
            View(this).apply {
                background =
                    GradientDrawable().apply {
                        setColor(p)
                        cornerRadius = 18.dp.toFloat()
                        setStroke(1.dp, 0x55ffffff)
                    }
                setOnClickListener {
                    rgb[0] = Color.red(p)
                    rgb[1] = Color.green(p)
                    rgb[2] = Color.blue(p)
                    bars.forEachIndexed { i, b -> b.value = rgb[i].toFloat() }
                    updatePreview()
                }
            }
        swatchRow.add(dot, 30.dp, 30.dp, gap = if (idx == 0) 0 else 6)
    }
    box.add(
        HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(swatchRow)
        },
        gap = 6,
    )

    val names = arrayOf("R", "G", "B")
    val tints = intArrayOf(0xffff8a80.toInt(), primary, 0xff82b1ff.toInt())
    repeat(3) { i ->
        val line = row()
        line.add(label(names[i], 14, onSurfaceVariant, true), 24.dp, WRAP_CONTENT)
        val numTv = label(rgb[i].toString(), 14, onSurface).apply { typeface = Typeface.MONOSPACE }
        labels.add(numTv)
        val bar =
            com.google.android.material.slider.Slider(this).apply {
                valueFrom = 0f
                valueTo = 255f
                stepSize = 1f
                isTickVisible = false
                value = rgb[i].toFloat()
                trackActiveTintList = ColorStateList.valueOf(tints[i])
                thumbTintList = ColorStateList.valueOf(tints[i])
                addOnChangeListener { _, raw, user ->
                    if (user) {
                        rgb[i] = raw.roundToInt()
                        updatePreview()
                    }
                }
            }
        bars.add(bar)
        line.add(bar, 0, 44.dp, 1f, 6)
        line.add(numTv, 38.dp, WRAP_CONTENT, gap = 6)
        box.add(line, gap = 2)
    }

    hexField.addTextChangedListener(
        object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}

            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}

            override fun afterTextChanged(s: Editable?) {
                if (updatingFromCode) return
                val raw = s?.toString()?.trim().orEmpty()
                if (raw.matches(Regex("^#?[0-9a-fA-F]{6}$"))) {
                    val parsed = Color.parseColor(if (raw.startsWith("#")) raw else "#$raw")
                    rgb[0] = Color.red(parsed)
                    rgb[1] = Color.green(parsed)
                    rgb[2] = Color.blue(parsed)
                    updatingFromCode = true
                    bars.forEachIndexed { i, b -> b.value = rgb[i].toFloat() }
                    updatePreview(syncHex = false)
                    updatingFromCode = false
                }
            }
        }
    )

    updatePreview()
    dialog(title, box, "Выбрать") { onPicked(Color.rgb(rgb[0], rgb[1], rgb[2])) }
}

/**
 * Collapsible "Настроить шейдер" (Tweak this shader) panel mirroring original KSW's
 * ShaderTweaksPanel.qml.
 */
fun MainActivity.buildTweaksPanel(
    entry: Entry,
    moveControls: (Float, Long) -> Unit,
    onLiveUpdate: () -> Unit,
): View {
    val isModel = entry.path.isScene()
    val savedCode =
        if (isModel) source(entry.path) else Shader(this, entry.path, cfg, desktop = true).code
    val files = suffix.map { entry.path.removeSuffix(".frag") + it + ".frag" }
    val controlsByPass =
        (if (isModel) listOf(4) else listOf(4, 5, 0, 1, 2, 3)).associateWith { i ->
            if (savedCode[i].isBlank()) return@associateWith emptyList<TweakEntry>()
            val name = files[i]
            val baseline =
                prefs.getString("base:" + name, null)
                    ?: runCatching { openResource(name).bufferedReader().use { it.readText() } }
                        .getOrDefault(savedCode[i])
            ShaderTweaks.mergeCurrent(baseline, savedCode[i]).map {
                if (i == 4) it else it.copy(label = passes[i] + " · " + it.label)
            }
        }
    val entries = controlsByPass.values.flatten()
    fun amended(): Array<String> {
        val code = source(entry.path)
        for ((pass, controls) in controlsByPass) if (controls.isNotEmpty()) {
            code[pass] = ShaderTweaks.rewrite(code[pass], controls)
        }
        return code
    }
    val wrapper =
        col().apply {
            background =
                GradientDrawable().apply {
                    setColor(surfaceContainerLow)
                    cornerRadii =
                        floatArrayOf(
                            28.dp.toFloat(), 28.dp.toFloat(),
                            28.dp.toFloat(), 28.dp.toFloat(),
                            0f, 0f,
                            0f, 0f,
                        )
                }
        }
    if (entries.isEmpty()) {
        wrapper.visibility = View.GONE
        return wrapper
    }

    val handler = Handler(Looper.getMainLooper())
    var expanded = false
    var pendingEmit: Runnable? = null
    wrapper.addOnAttachStateChangeListener(
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                pendingEmit?.let { handler.removeCallbacks(it) }
                wrapper.animate().cancel()
            }
        }
    )

    fun anyDirty() = entries.any { !ShaderTweaks.isSame(it.value, it.defaultValue) }

    // Official M3 Standard Bottom Sheet header: 32x4dp drag handle + vector chevron.
    val handleWrap =
        FrameLayout(this).apply {
            setPadding(0, 12.dp, 0, 4.dp)
            addView(
                View(this@buildTweaksPanel).apply {
                    background = bg((onSurfaceVariant and 0x00ffffff) or 0x66000000, 2)
                },
                FrameLayout.LayoutParams(32.dp, 4.dp, Gravity.CENTER_HORIZONTAL),
            )
        }
    val header =
        col().apply {
            add(handleWrap)
            add(
                row().apply {
                    pad(20, 8)
                    minimumHeight = 48.dp
                    tag = "headerRow"
                }
            )
        }
    val headerRow = header.getChildAt(1) as LinearLayout
    val chevron =
        ImageView(this).apply {
            setImageDrawable(Glyph(Symbol.NEXT, onSurfaceVariant))
            rotation = -90f // points up (collapsed -> ready to expand)
        }
    headerRow.add(chevron, 22.dp, 22.dp)
    headerRow.add(label("Настроить шейдер", 15, onSurface, true), 0, WRAP_CONTENT, 1f, 10)
    val dirtyDotHeader =
        View(this).apply {
            background = bg(primary, 6)
            visibility = if (anyDirty()) View.VISIBLE else View.GONE
        }
    headerRow.add(dirtyDotHeader, 8.dp, 8.dp, gap = 8)
    val countBadge =
        label("${entries.size} ${pluralParams(entries.size)}", 12, onSecondaryContainer, true).apply {
            pad(10, 4)
            background = bg(secondaryContainer, 12)
        }
    headerRow.add(countBadge, WRAP_CONTENT, WRAP_CONTENT, gap = 8)
    wrapper.add(header)

    val bodyContainer =
        col().apply {
            visibility = View.INVISIBLE
            pad(12, 0)
        }
    val divider = View(this).apply { setBackgroundColor(outlineVariant) }
    bodyContainer.add(divider, MATCH_PARENT, 1.dp)

    // Action row: M3 40dp buttons (Reset = Outlined, Save = Tonal, Save As = Text)
    val actions = row().apply { pad(4, 10) }
    val resetAllBtn = outlinedButton("Сбросить") {}
    val saveBtn = button("Сохранить") {}
    val saveAsBtn = outlinedButton("Новый…") {}
    listOf(resetAllBtn, saveBtn, saveAsBtn).forEach { b ->
        b.textSize = 13f
        b.minHeight = 40.dp
        b.pad(16, 6)
    }
    actions.add(resetAllBtn, WRAP_CONTENT, WRAP_CONTENT)
    if (!isModel) {
        actions.add(saveBtn, WRAP_CONTENT, WRAP_CONTENT, gap = 8)
        actions.add(saveAsBtn, WRAP_CONTENT, WRAP_CONTENT, gap = 8)
    }
    bodyContainer.add(
        HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(actions)
        }
    )

    val rowsScroll =
        ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
    val rowsBox = col().apply { pad(0, 4) }
    rowsScroll.addView(rowsBox)
    // Cap expanded panel height so the live shader preview remains visible above
    val maxListH = (resources.displayMetrics.heightPixels * 0.30f).toInt().coerceAtLeast(180.dp)
    bodyContainer.add(rowsScroll, MATCH_PARENT, maxListH, 1f)
    bodyContainer.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    wrapper.add(bodyContainer)

    val rowDirtyDots = mutableListOf<View>()
    val rowResetBtns = mutableListOf<TextView>()
    val rowBinders = mutableListOf<() -> Unit>()

    var refreshPlots: () -> Unit = {}
    fun refreshDirtyChrome() {
        refreshPlots()
        val dirty = anyDirty()
        dirtyDotHeader.visibility = if (dirty) View.VISIBLE else View.GONE
        resetAllBtn.isEnabled = dirty
        resetAllBtn.alpha = if (dirty) 1f else 0.45f
        saveBtn.isEnabled = dirty
        saveBtn.alpha = if (dirty) 1f else 0.45f
        saveAsBtn.isEnabled = dirty
        saveAsBtn.alpha = if (dirty) 1f else 0.45f
        entries.forEachIndexed { idx, t ->
            val d = !ShaderTweaks.isSame(t.value, t.defaultValue)
            rowDirtyDots.getOrNull(idx)?.background =
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (d) setColor(mint)
                    else {
                        setColor(Color.TRANSPARENT)
                        setStroke(1.dp, muted)
                    }
                }
            rowResetBtns.getOrNull(idx)?.apply {
                isEnabled = d
                alpha = if (d) 1f else 0.3f
            }
        }
    }

    fun applyLive(immediate: Boolean = false) {
        refreshDirtyChrome()
        pendingEmit?.let { handler.removeCallbacks(it) }
        val job = Runnable {
            if (isModel) {
                // Zero-latency live uniform update for Pheony 3D
                entries.forEach { t ->
                    when (t.kind) {
                        "vec3" ->
                            repeat(3) {
                                cfg.put(
                                    entry.path.scenePrefix() + t.name + "_" + it,
                                    (t.value as DoubleArray)[it],
                                )
                            }
                        "float",
                        "int",
                        "define-int",
                        "define-float" ->
                            cfg.put(
                                entry.path.scenePrefix() + t.name,
                                (t.value as Number).toDouble(),
                            )
                        "bool" -> cfg.put(entry.path.scenePrefix() + t.name, t.value == true)
                        "color" -> {
                            val arr = t.value as DoubleArray
                            cfg.put(
                                entry.path.scenePrefix() + t.name,
                                Color.rgb(
                                    (arr[0] * 255).roundToInt().coerceIn(0, 255),
                                    (arr[1] * 255).roundToInt().coerceIn(0, 255),
                                    (arr[2] * 255).roundToInt().coerceIn(0, 255),
                                ),
                            )
                        }
                    }
                }
                prefs.edit().putString("options", cfg.toString()).apply()
                onLiveUpdate()
            } else {
                val original = source(entry.path)
                val code = amended()
                val editor = prefs.edit()
                for (i in code.indices) if (original[i] != code[i])
                    editor.putString("edit:" + files[i], code[i])
                // Migrate overrides written by the older options screen.
                controlsByPass[4]?.forEach { cfg.remove(entry.path + ":v" + it.name) }
                editor.putString("options", cfg.toString())
                editor.putLong("revision", System.nanoTime()).apply()
                onLiveUpdate()
            }
        }
        pendingEmit = job
        if (immediate) job.run() else handler.postDelayed(job, 260)
    }

    // For Pheony 3D, hydrate initial values from cfg!
    if (isModel) {
        entries.forEach { t ->
            when (t.kind) {
                "vec3" ->
                    repeat(3) {
                        val arr = t.value as DoubleArray
                        arr[it] =
                            cfg.optDouble(entry.path.scenePrefix() + t.name + "_" + it, arr[it])
                    }
                "int",
                "define-int" ->
                    t.value =
                        cfg.optInt(
                            entry.path.scenePrefix() + t.name,
                            (t.defaultValue as Number).toInt(),
                        )
                "float",
                "define-float" ->
                    if (cfg.has(entry.path.scenePrefix() + t.name))
                        t.value =
                            cfg.optDouble(
                                entry.path.scenePrefix() + t.name,
                                (t.defaultValue as Number).toDouble(),
                            )
                "bool" ->
                    if (cfg.has(entry.path.scenePrefix() + t.name))
                        t.value =
                            cfg.optBoolean(
                                entry.path.scenePrefix() + t.name,
                                t.defaultValue == true,
                            )
                "color" ->
                    if (cfg.has(entry.path.scenePrefix() + t.name)) {
                        val c = cfg.optInt(entry.path.scenePrefix() + t.name, 0xff1c1f33.toInt())
                        t.value =
                            doubleArrayOf(
                                Color.red(c) / 255.0,
                                Color.green(c) / 255.0,
                                Color.blue(c) / 255.0,
                            )
                    }
            }
        }
    }

    refreshPlots = graphCards(rowsBox, savedCode[4], controlsByPass[4].orEmpty()) {
        rowBinders.forEach { it() }
        applyLive(true)
    }
    entries.forEachIndexed { idx, t ->
        val itemBox = col().apply { pad(0, 5) }
        val topLine = row()
        val dot = View(this)
        rowDirtyDots.add(dot)
        topLine.add(dot, 8.dp, 8.dp)
        val lbl =
            label(t.label, 13, white).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
        topLine.add(lbl, 0, WRAP_CONTENT, 1f, 8)
        val valueTv =
            label("", 12, mint).apply {
                typeface = Typeface.MONOSPACE
                gravity = Gravity.END
            }
        if (t.kind == "float" || t.kind == "define-float" || t.kind == "color") {
            topLine.add(valueTv, WRAP_CONTENT, WRAP_CONTENT, gap = 6)
        }
        val resetOne =
            label("↺", 15, muted, true).apply {
                gravity = Gravity.CENTER
                pad(8, 2)
                setOnClickListener {
                    t.value = ShaderTweaks.cloneValue(t.defaultValue)
                    rowBinders[idx]()
                    applyLive(immediate = true)
                }
            }
        rowResetBtns.add(resetOne)
        topLine.add(resetOne, 32.dp, 32.dp, gap = 4)
        itemBox.add(topLine)

        when (t.kind) {
            "float",
            "define-float" -> {
                val lo = t.min
                val hi = t.max
                val step = t.step.coerceAtLeast(1e-5)
                val maxSteps = ((hi - lo) / step).roundToInt().coerceIn(1, 10000)
                val seek =
                    com.google.android.material.slider.Slider(this).apply {
                        contentDescription = t.label
                        valueFrom = 0f
                        valueTo = maxSteps.toFloat()
                        stepSize = 1f
                        isTickVisible = false
                        setLabelFormatter { ShaderTweaks.formatShort(lo + it * step) }
                        addOnChangeListener { _, p, user ->
                            if (user) {
                                val v = (lo + p * step).coerceIn(lo, hi)
                                t.value = v
                                valueTv.text = ShaderTweaks.formatShort(v)
                                applyLive(immediate = false)
                            }
                        }
                        addOnSliderTouchListener(
                            object :
                                com.google.android.material.slider.Slider.OnSliderTouchListener {
                                override fun onStartTrackingTouch(
                                    slider: com.google.android.material.slider.Slider
                                ) {}

                                override fun onStopTrackingTouch(
                                    slider: com.google.android.material.slider.Slider
                                ) {
                                    if (!isModel) applyLive(true)
                                }
                            }
                        )
                    }
                val bind = {
                    val v = (t.value as Number).toDouble()
                    valueTv.text = ShaderTweaks.formatShort(v)
                    seek.value = (((v - lo) / step).roundToInt()).coerceIn(0, maxSteps).toFloat()
                }
                rowBinders.add(bind)
                bind()
                itemBox.add(seek, MATCH_PARENT, 48.dp)
            }
            "int",
            "define-int" -> {
                val intRow = row().apply { pad(0, 2) }
                val num =
                    label("", 14, white, true).apply {
                        typeface = Typeface.MONOSPACE
                        gravity = Gravity.CENTER
                        background = bg(panel, 10)
                        pad(12, 6)
                    }
                fun stepBy(d: Int) {
                    val next =
                        ((t.value as Number).toInt() + d).coerceIn(t.min.toInt(), t.max.toInt())
                    t.value = next
                    num.text = next.toString()
                    applyLive(immediate = true)
                }
                val minus =
                    button("−") { stepBy(-1) }
                        .apply {
                            minHeight = 36.dp
                            pad(14, 2)
                        }
                val plus =
                    button("+") { stepBy(1) }
                        .apply {
                            minHeight = 36.dp
                            pad(14, 2)
                        }
                intRow.add(minus, 44.dp, 36.dp)
                intRow.add(num, 0, 36.dp, 1f, 8)
                intRow.add(plus, 44.dp, 36.dp, gap = 8)
                val bind = { num.text = (t.value as Number).toInt().toString() }
                rowBinders.add(bind)
                bind()
                itemBox.add(intRow)
            }
            "bool" -> {
                val sw =
                    com.google.android.material.materialswitch.MaterialSwitch(this).apply {
                        setTextColor(muted)
                        text = "Выкл. / Вкл."
                        textSize = 12f
                        setOnCheckedChangeListener { _, checked ->
                            if (t.value != checked) {
                                t.value = checked
                                applyLive(immediate = true)
                            }
                        }
                    }
                val bind = { sw.isChecked = t.value == true }
                rowBinders.add(bind)
                bind()
                itemBox.add(sw)
            }
            "color" -> {
                val colorRow = row().apply { pad(0, 2) }
                val swatch =
                    View(this).apply {
                        openOnClick {
                            val arr = t.value as DoubleArray
                            val cur =
                                Color.rgb(
                                    (arr[0] * 255).roundToInt().coerceIn(0, 255),
                                    (arr[1] * 255).roundToInt().coerceIn(0, 255),
                                    (arr[2] * 255).roundToInt().coerceIn(0, 255),
                                )
                            colorPickerDialog(t.label, cur) { picked ->
                                arr[0] = Color.red(picked) / 255.0
                                arr[1] = Color.green(picked) / 255.0
                                arr[2] = Color.blue(picked) / 255.0
                                rowBinders[idx]()
                                applyLive(immediate = true)
                            }
                        }
                    }
                colorRow.add(swatch, 34.dp, 34.dp)
                val sliders = mutableListOf<com.google.android.material.slider.Slider>()
                val chTints = intArrayOf(0xffff8a80.toInt(), primary, 0xff82b1ff.toInt())
                val chCol = row()
                repeat(3) { ci ->
                    val sb =
                        com.google.android.material.slider.Slider(this).apply {
                            valueFrom = 0f
                            valueTo = 255f
                            stepSize = 1f
                            isTickVisible = false
                            trackActiveTintList = ColorStateList.valueOf(chTints[ci])
                            thumbTintList = ColorStateList.valueOf(chTints[ci])
                            addOnChangeListener { _, raw, user ->
                                if (user) {
                                    val arr = t.value as DoubleArray
                                    arr[ci] = raw.toDouble() / 255.0
                                    val c =
                                        Color.rgb(
                                            (arr[0] * 255).roundToInt(),
                                            (arr[1] * 255).roundToInt(),
                                            (arr[2] * 255).roundToInt(),
                                        )
                                    swatch.background =
                                        GradientDrawable().apply {
                                            setColor(c)
                                            cornerRadius = 8.dp.toFloat()
                                            setStroke(1.dp, outlineVariant)
                                        }
                                    valueTv.text = ShaderTweaks.toHex(arr[0], arr[1], arr[2])
                                    applyLive(immediate = false)
                                }
                            }
                            addOnSliderTouchListener(
                                object :
                                    com.google.android.material.slider.Slider.OnSliderTouchListener {
                                    override fun onStartTrackingTouch(
                                        slider: com.google.android.material.slider.Slider
                                    ) {}

                                    override fun onStopTrackingTouch(
                                        slider: com.google.android.material.slider.Slider
                                    ) {
                                        applyLive(immediate = true)
                                    }
                                }
                            )
                        }
                    sliders.add(sb)
                    chCol.add(sb, 0, 40.dp, 1f, if (ci == 0) 6 else 0)
                }
                colorRow.add(chCol, 0, WRAP_CONTENT, 1f)
                val bind = {
                    val a2 = t.value as DoubleArray
                    val c =
                        Color.rgb(
                            (a2[0] * 255).roundToInt().coerceIn(0, 255),
                            (a2[1] * 255).roundToInt().coerceIn(0, 255),
                            (a2[2] * 255).roundToInt().coerceIn(0, 255),
                        )
                    swatch.background =
                        GradientDrawable().apply {
                            setColor(c)
                            cornerRadius = 8.dp.toFloat()
                            setStroke(1.dp, outlineVariant)
                        }
                    valueTv.text = ShaderTweaks.toHex(a2[0], a2[1], a2[2])
                    sliders[0].value = (a2[0] * 255).roundToInt().coerceIn(0, 255).toFloat()
                    sliders[1].value = (a2[1] * 255).roundToInt().coerceIn(0, 255).toFloat()
                    sliders[2].value = (a2[2] * 255).roundToInt().coerceIn(0, 255).toFloat()
                }
                rowBinders.add(bind)
                bind()
                itemBox.add(colorRow)
            }
            "vec3" -> {
                val arr = t.value as DoubleArray
                val vecRow = row().apply { pad(0, 2) }
                val edits = mutableListOf<EditText>()
                val axes = arrayOf("X", "Y", "Z")
                var syncing = false
                repeat(3) { ci ->
                    val ed =
                        field(axes[ci], ShaderTweaks.formatFloat(arr[ci])).apply {
                            inputType =
                                InputType.TYPE_CLASS_NUMBER or
                                    InputType.TYPE_NUMBER_FLAG_DECIMAL or
                                    InputType.TYPE_NUMBER_FLAG_SIGNED
                            textSize = 12f
                            typeface = Typeface.MONOSPACE
                            pad(8, 6)
                            addTextChangedListener(
                                object : TextWatcher {
                                    override fun beforeTextChanged(
                                        s: CharSequence?,
                                        st: Int,
                                        c: Int,
                                        a: Int,
                                    ) {}

                                    override fun onTextChanged(
                                        s: CharSequence?,
                                        st: Int,
                                        b: Int,
                                        c: Int,
                                    ) {}

                                    override fun afterTextChanged(s: Editable?) {
                                        if (syncing) return
                                        s?.toString()?.toDoubleOrNull()?.let { v ->
                                            (t.value as DoubleArray)[ci] = v
                                            applyLive(immediate = false)
                                        }
                                    }
                                }
                            )
                        }
                    edits.add(ed)
                    vecRow.add(ed, 0, WRAP_CONTENT, 1f, if (ci == 0) 0 else 6)
                }
                val bind = {
                    val a2 = t.value as DoubleArray
                    syncing = true
                    repeat(3) { ci -> edits[ci].setText(ShaderTweaks.formatFloat(a2[ci])) }
                    syncing = false
                }
                rowBinders.add(bind)
                itemBox.add(vecRow)
            }
        }
        rowsBox.add(itemBox)
        if (idx < entries.lastIndex) {
            rowsBox.add(View(this).apply { setBackgroundColor(0x18ffffff) }, MATCH_PARENT, 1.dp)
        }
    }

    resetAllBtn.setOnClickListener {
        entries.forEachIndexed { idx, t ->
            t.value = ShaderTweaks.cloneValue(t.defaultValue)
            rowBinders[idx]()
        }
        applyLive(immediate = true)
    }

    saveBtn.setOnClickListener {
        if (isModel) {
            applyLive(true)
            toast("Настройки сцены сохранены")
            return@setOnClickListener
        }
        val code = amended()
        saveSource(entry.path, entry.name, code)
        toast("Твики сохранены в ${entry.name}")
        refreshDirtyChrome()
    }

    saveAsBtn.openOnClick {
        val nameField = field("Название", entry.name + " (копия)")
        dialog("Сохранить как новый", nameField, "Создать") {
            val newName = nameField.text.toString().trim().ifBlank { entry.name + " (копия)" }
            val code = amended()
            val newPath = "Shaders/user-" + java.util.UUID.randomUUID() + ".frag"
            saveSource(newPath, newName, code)
            items = library()
            toast("Создан шейдер «$newName»")
            preview(items.first { it.path == newPath })
        }
    }

    // Clip only the top corners (28dp) so bottom stays completely flush with the action bar.
    wrapper.isClickable = true
    wrapper.clipToOutline = true
    wrapper.outlineProvider =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val r = 28.dp
                outline.setRoundRect(0, 0, view.width, view.height + r, r.toFloat())
            }
        }
    fun reveal(duration: Long) {
        val travel = (wrapper.height - header.height).coerceAtLeast(0).toFloat()
        val y = if (expanded) 0f else travel
        val angle = if (expanded) 90f else -90f
        wrapper.animate().cancel()
        chevron.animate().cancel()
        moveControls(travel - y, duration)
        fun settle() {
            wrapper.clipToOutline = true
            wrapper.invalidateOutline()
            bodyContainer.visibility = if (expanded) View.VISIBLE else View.INVISIBLE
        }
        if (duration == 0L) {
            wrapper.translationY = y
            chevron.rotation = angle
            settle()
            return
        }
        bodyContainer.visibility = View.VISIBLE
        wrapper.clipToOutline = false
        val interp = if (expanded) m3EmphasizedDecel else m3EmphasizedAccel
        wrapper
            .animate()
            .translationY(y)
            .setDuration(duration)
            .setInterpolator(interp)
            .withEndAction { settle() }
            .start()
        chevron
            .animate()
            .rotation(angle)
            .setDuration(duration)
            .setInterpolator(m3Emphasized)
            .start()
    }
    wrapper.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> reveal(0L) }
    header.setOnClickListener {
        expanded = !expanded
        header.isSelected = expanded
        reveal(if (!ValueAnimator.areAnimatorsEnabled()) 0L else if (expanded) 400L else 200L)
    }

    refreshDirtyChrome()
    return wrapper
}

private fun pluralParams(n: Int): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> "параметр"
        m10 in 2..4 && m100 !in 12..14 -> "параметра"
        else -> "параметров"
    }
}
