package dev.ksw

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import kotlin.math.hypot
import kotlin.math.roundToInt

// Graph annotations are optional. Unrecognized or incomplete bindings keep ordinary controls.
private data class GraphSpec(
    val title: String,
    val axes: List<TweakEntry>,
    val times: List<TweakEntry>,
) {
    val curve
        get() = axes.size == 4

    fun normalized(i: Int, value: Any = axes[i].value): Float {
        val t = axes[i]
        return (((value as Number).toDouble() - t.min) / (t.max - t.min)).toFloat().coerceIn(0f, 1f)
    }

    fun number(i: Int, fraction: Float): Double {
        val t = axes[i]
        val ticks = ((t.max - t.min) * fraction / t.step).roundToInt()
        return (t.min + ticks * t.step).coerceIn(t.min, t.max)
    }
}

private fun graphs(source: String, controls: List<TweakEntry>): List<GraphSpec> {
    val fields = controls.associateBy { it.name }
    val pattern = Regex("""^\s*//\s*@(bezier|xy)\(([^)]+)\)\s+(.+)$""")
    return source
        .lineSequence()
        .mapNotNull { line ->
            val m = pattern.matchEntire(line) ?: return@mapNotNull null
            val n = if (m.groupValues[1] == "bezier") 4 else 2
            val names = m.groupValues[2].split(',').map { it.trim() }
            if (names.size !in n..(if (n == 4) 6 else 2) || names.distinct().size != names.size)
                return@mapNotNull null
            val params = names.map { fields[it] ?: return@mapNotNull null }
            if (
                params.any {
                    it.kind != "float" ||
                        it.min >= it.max ||
                        it.step <= 0.0 ||
                        !it.min.isFinite() ||
                        !it.max.isFinite() ||
                        !it.step.isFinite() ||
                        !(it.value as Number).toDouble().isFinite() ||
                        !(it.defaultValue as Number).toDouble().isFinite()
                }
            )
                return@mapNotNull null
            val axes = params.take(n)
            if (n == 4 && axes.any { it.min != 0.0 || it.max != 1.0 }) return@mapNotNull null
            GraphSpec(m.groupValues[3].trim().take(70), axes, params.drop(n))
        }
        .take(12)
        .toList()
}

private class Plot(val host: MainActivity, val spec: GraphSpec, val miniature: Boolean) :
    View(host) {
    val points = FloatArray(spec.axes.size) { spec.normalized(it) }
    var edited: (() -> Unit)? = null
    var phase = -1f
    private val dpScale = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val inset = (if (miniature) 5 else 20) * dpScale
    private val spanX
        get() = (width - 2 * inset).coerceAtLeast(1f)

    private val spanY
        get() = (height - 2 * inset).coerceAtLeast(1f)

    private fun x(t: Float) = inset + spanX * t

    private fun y(t: Float) = height - inset - spanY * t

    private var active = -1
    private var previous = 2

    private fun stroke(color: Int, size: Float) {
        paint.color = color
        paint.strokeWidth = size * dpScale
        paint.style = Paint.Style.STROKE
    }

    private fun Canvas.point(u: Float, v: Float, r: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        drawCircle(x(u), y(v), r * dpScale, paint)
    }

    private fun cubic(t: Float, i: Int): Float {
        val s = 1 - t
        return t * (3 * s * (s * points[i] + t * points[i + 2]) + t * t)
    }

    override fun onDraw(canvas: Canvas) =
        with(canvas) {
            val p = points
            stroke(host.outlineVariant, .8f)
            if (!miniature)
                for (i in 0..4) {
                    val u = i / 4f
                    drawLine(x(0f), y(u), x(1f), y(u), paint)
                    drawLine(x(u), y(0f), x(u), y(1f), paint)
                }
            stroke(host.outline, 1.3f)
            if (spec.curve) {
                drawLine(x(0f), y(0f), x(p[0]), y(p[1]), paint)
                drawLine(x(1f), y(1f), x(p[2]), y(p[3]), paint)
                path.rewind()
                path.moveTo(x(0f), y(0f))
                path.cubicTo(x(p[0]), y(p[1]), x(p[2]), y(p[3]), x(1f), y(1f))
                stroke(host.primary, if (miniature) 2f else 3f)
                drawPath(path, paint)
                point(0f, 0f, 3f, host.primary)
                point(1f, 1f, 3f, host.primary)
                if (phase >= 0f) {
                    var l = 0f
                    var h = 1f
                    repeat(16) {
                        val t = (l + h) / 2
                        if (cubic(t, 0) < phase) l = t else h = t
                    }
                    val progress = cubic((l + h) / 2, 1)
                    stroke(host.onSurface, 1f)
                    drawLine(x(phase), y(0f), x(phase), y(progress), paint)
                    point(phase, progress, 5f, host.onSurface)
                }
            } else {
                drawLine(x(0f), y(p[1]), x(1f), y(p[1]), paint)
                drawLine(x(p[0]), y(0f), x(p[0]), y(1f), paint)
            }
            for (i in p.indices step 2) {
                if (!miniature)
                    point(p[i], p[i + 1], if (active == i) 15f else 11f, host.primaryContainer)
                point(p[i], p[i + 1], if (miniature) 3f else 7f, host.primary)
                if (!miniature) point(p[i], p[i + 1], 2.5f, host.onPrimary)
            }
        }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (miniature) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fun distance(i: Int) = hypot(x(points[i]) - e.x, y(points[i + 1]) - e.y)
                active = 0
                if (spec.curve) {
                    val d = distance(2) - distance(0)
                    if (d < 0 || (d == 0f && previous == 0)) active = 2
                    if (distance(active) > 30 * dpScale) {
                        active = -1
                        return false
                    }
                }
                previous = active
                parent.requestDisallowInterceptTouchEvent(true)
                invalidate()
                if (spec.curve) return true
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                active = -1
                parent.requestDisallowInterceptTouchEvent(false)
                invalidate()
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
                return true
            }
            MotionEvent.ACTION_MOVE -> if (active < 0) return false
            else -> return true
        }
        fun update(i: Int, v: Float) {
            points[i] = spec.normalized(i, spec.number(i, v.coerceIn(0f, 1f)))
        }
        update(active, (e.x - inset) / spanX)
        update(active + 1, 1f - (e.y - inset) / spanY)
        edited?.invoke()
        invalidate()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

private fun MainActivity.editGraph(spec: GraphSpec, commit: () -> Unit) {
    val box = col()
    val plot =
        Plot(this, spec, false).apply {
            background = bg(surfaceContainerLowest, 18)
            contentDescription = spec.title
        }
    val numbers = label("", 12, primary, true)
    var animator: ValueAnimator? = null
    fun refresh() {
        animator?.cancel()
        plot.phase = -1f
        numbers.text =
            plot.points.indices.chunked(2).joinToString("    ") { pair ->
                pair.joinToString("  ") { i ->
                    (if (i % 2 == 0) "X" else "Y") +
                        " " +
                        ShaderTweaks.formatShort(spec.number(i, plot.points[i]))
                            .trimEnd('0')
                            .trimEnd('.')
                }
            }
        plot.invalidate()
    }
    plot.edited = ::refresh
    box.add(
        label(
            if (spec.curve) "Перетащите точки. По горизонтали — время, по вертикали — ход перехода."
            else "Перетащите точку по горизонтали и вертикали.",
            13,
            muted,
        )
    )
    box.add(plot, MATCH_PARENT, 216.dp, gap = 12)
    val valuesRow = row()
    valuesRow.add(numbers, 0, WRAP_CONTENT, 1f)
    valuesRow.add(
        textButton("Сбросить") {
                spec.axes.forEachIndexed { i, t ->
                    plot.points[i] = spec.normalized(i, t.defaultValue)
                }
                refresh()
            }
            .apply {
                pad(7, 4)
                textSize = 12f
            },
        WRAP_CONTENT,
        44.dp,
    )
    box.add(valuesRow)
    var presets = row()
    box.add(presets)
    fun preset(name: String, vararg values: Float) {
        if (presets.childCount == 2) {
            presets = row()
            box.add(presets, gap = 6)
        }
        presets.add(
            button(name) {
                values.forEachIndexed { i, v ->
                    plot.points[i] = spec.normalized(i, spec.number(i, v))
                }
                refresh()
            },
            0,
            WRAP_CONTENT,
            1f,
            gap = if (presets.childCount == 0) 0 else 6,
        )
    }
    if (spec.curve) {
        preset("Плавно", .33f, 0f, .67f, 1f)
        preset("Ровно", .25f, .25f, .75f, .75f)
        preset("Разгон", .42f, 0f, 1f, 1f)
        preset("Замедление", .16f, 1f, .30f, 1f)
    } else preset("По центру", .5f, .5f)
    if (spec.curve) {
        val playback = row()
        val items =
            if (spec.times.isEmpty()) listOf(null) else spec.times
        items.forEachIndexed { idx, timeEntry ->
            val seconds =
                (timeEntry?.value as? Number)?.toFloat()?.coerceIn(.1f, 60f) ?: 1f
            val baseLabel =
                timeEntry?.label?.substringBefore('·')?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Просмотр"
            val secText =
                seconds.toString().let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }
            val caption = "$baseLabel\n$secText с"
            playback.add(
                textButton(caption) {
                        animator?.cancel()
                        animator =
                            ValueAnimator.ofFloat(0f, 1f).apply {
                                duration = (seconds * 1000).toLong()
                                interpolator = LinearInterpolator()
                                addUpdateListener {
                                    plot.phase = it.animatedValue as Float
                                    plot.invalidate()
                                }
                                start()
                            }
                    }
                    .apply {
                        textSize = 12.5f
                        pad(8, 6)
                        maxLines = 2
                        gravity = android.view.Gravity.CENTER
                    },
                0,
                WRAP_CONTENT,
                1f,
                gap = if (idx == 0) 0 else 6,
            )
        }
        box.add(playback, gap = 6)
    }
    refresh()
    dialog(spec.title, box, "Применить") {
            spec.axes.forEachIndexed { i, t -> t.value = spec.number(i, plot.points[i]) }
            commit()
        }
        .setOnDismissListener { animator?.cancel() }
}

internal fun MainActivity.graphCards(
    container: LinearLayout,
    source: String,
    fields: List<TweakEntry>,
    commit: () -> Unit,
): () -> Unit {
    val plots = mutableListOf<Plot>()
    graphs(source, fields).chunked(2).forEach { pair ->
        val line = row()
        pair.forEachIndexed { i, spec ->
            val plot = Plot(this, spec, true)
            plots.add(plot)
            val card =
                row().apply {
                    pad(9, 8)
                    background = bg(surfaceContainerHighest, 16)
                    add(plot, 40.dp, 36.dp)
                    add(label(spec.title, 13, white, true), 0, WRAP_CONTENT, 1f, 8)
                    openOnClick { editGraph(spec, commit) }
                }
            line.add(card, 0, WRAP_CONTENT, 1f, if (i == 0) 0 else 6)
        }
        container.add(line, gap = 6)
    }
    return {
        for (plot in plots) {
            for (i in plot.points.indices) plot.points[i] = plot.spec.normalized(i)
            plot.invalidate()
        }
    }
}
