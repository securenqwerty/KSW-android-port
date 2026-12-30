package dev.ksw

import android.animation.*
import android.view.*
import android.view.ViewGroup.LayoutParams.*
import android.view.animation.*
import android.widget.*
import kotlin.math.*

private val settle = OvershootInterpolator(1.12f)
private val ease = DecelerateInterpolator(1.6f)

internal fun View.elastic() {
    if (!ValueAnimator.areAnimatorsEnabled()) return
    fun scale(x: Float, y: Float, down: Boolean) =
        ObjectAnimator.ofPropertyValuesHolder(
                this,
                PropertyValuesHolder.ofFloat(View.SCALE_X, x),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, y),
            )
            .apply {
                duration = if (down) 100L else 200L
                interpolator = m3Standard
            }
    stateListAnimator =
        StateListAnimator().apply {
            addState(intArrayOf(android.R.attr.state_pressed), scale(.97f, .97f, true))
            addState(intArrayOf(), scale(1f, 1f, false))
        }
    jumpDrawablesToCurrentState()
}

internal fun View.arrive(dy: Int, delay: Long = 0) {
    if (!ValueAnimator.areAnimatorsEnabled()) return
    animate().cancel()
    translationY = dy.toFloat()
    alpha = 0f
    scaleX = 1f
    scaleY = 1f
    animate()
        .alpha(1f)
        .translationY(0f)
        .setStartDelay(delay)
        .setDuration(400)
        .setInterpolator(m3EmphasizedDecel)
        .withEndAction { animate().setStartDelay(0) }
        .start()
}

// Material 3 Horizontal Floating Toolbar (64dp pill, 8dp padding, 4dp item spacing).
internal fun MainActivity.transport(
    stage: FrameLayout,
    toggle: () -> Boolean,
    skip: (Int) -> Unit,
) {
    val bar =
        row().apply {
            background = bg(surfaceContainerHigh, 32, outlineVariant, 1)
            elevation = 3.dp.toFloat()
            setPadding(8.dp, 8.dp, 8.dp, 8.dp)
            clipChildren = false
        }
    val prev =
        icon(Symbol.NEXT, "Предыдущий шейдер", diameter = 48, ink = onSurface, fill = android.graphics.Color.TRANSPARENT, size = 24) {
                skip(-1)
            }
            .apply { rotation = 180f }
    val pause =
        icon(Symbol.PAUSE, "Пауза", diameter = 48, ink = onPrimaryContainer, fill = primaryContainer, size = 24) {}
    val next =
        icon(Symbol.NEXT, "Следующий шейдер", diameter = 48, ink = onSurface, fill = android.graphics.Color.TRANSPARENT, size = 24) {
            skip(1)
        }
    bar.add(prev, 48.dp, 48.dp)
    bar.add(pause, 48.dp, 48.dp, gap = 4)
    bar.add(next, 48.dp, 48.dp, gap = 4)
    stage.addView(
        bar,
        FrameLayout.LayoutParams(WRAP_CONTENT, 64.dp, Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = 16.dp
            bottomMargin = 40.dp
        },
    )
    fun expand(playing: Boolean) {
        for (side in listOf(prev, next)) {
            side.animate().cancel()
            side.isEnabled = playing
            if (playing) {
                side.visibility = View.VISIBLE
                side
                    .animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(250)
                    .setInterpolator(m3EmphasizedDecel)
                    .start()
            } else {
                side
                    .animate()
                    .alpha(0f)
                    .scaleX(0.6f)
                    .scaleY(0.6f)
                    .setDuration(150)
                    .setInterpolator(m3EmphasizedAccel)
                    .withEndAction { side.visibility = View.GONE }
                    .start()
            }
        }
    }
    pause.setOnClickListener {
        val paused = toggle()
        pause.contentDescription = if (paused) "Продолжить" else "Пауза"
        pause.setImageDrawable(
            Glyph(if (paused) Symbol.PLAY else Symbol.PAUSE, onPrimaryContainer, paused)
        )
        expand(!paused)
    }
    expand(true)
}

internal class Actions(val host: MainActivity, val anchor: View) {
    private val layer = FrameLayout(host)
    private val items = mutableListOf<View>()
    private val origin = IntArray(2)
    private var closing = false
    private var hovered: View? = null
    private val screenPoint = IntArray(2)
    private val dim = View(host).apply { setBackgroundColor(0x88040c18.toInt()) }
    private val root = host.root
    private val density = host.resources.displayMetrics.density
    private val previousFocus = root.getChildAt(0)
    private val oldAccess = previousFocus.importantForAccessibility
    private val offsets = mutableListOf<Pair<Float, Float>>()

    init {
        val base = IntArray(2)
        root.getLocationOnScreen(base)
        anchor.getLocationOnScreen(origin)
        origin[0] += anchor.width / 2 - base[0] - root.paddingLeft
        origin[1] += anchor.height / 2 - base[1] - root.paddingTop
        layer.addView(dim, MATCH_PARENT, MATCH_PARENT)
        dim.setOnClickListener { close() }
        previousFocus.importantForAccessibility =
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        root.addView(layer)
        dim.alpha = 0f
        dim.animate().alpha(1f).setDuration(180).start()
    }

    fun add(v: View, action: () -> Unit) {
        val i = items.size
        val available = root.width - root.paddingLeft - root.paddingRight
        val w = (52 * density).toInt()
        val h = w
        val sign = if (origin[0] < available / 2) 1 else -1
        val angle = (i - 1) * .92
        val x = origin[0] + (sign * 78 * density * cos(angle)).toInt() - w / 2
        val cy =
            origin[1].coerceIn(
                (94 * density).toInt(),
                max(
                    (94 * density).toInt(),
                    root.height - root.paddingTop - root.paddingBottom - (94 * density).toInt(),
                ),
            )
        val y = cy + (78 * density * sin(angle)).toInt() - h / 2
        layer.addView(
            v,
            FrameLayout.LayoutParams(w, h).apply {
                leftMargin = x.coerceIn(0, max(0, available - w))
                topMargin = y
            },
        )
        v.setOnClickListener { close(action) }
        val dx = (origin[0] - x - w / 2).toFloat()
        val dy = (origin[1] - y - h / 2).toFloat()
        offsets.add(dx to dy)
        items.add(v)
        v.alpha = 0f
        v.translationY = dy
        v.translationX = dx
        v.scaleX = .48f
        v.scaleY = .48f
        v.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .translationX(0f)
            .setInterpolator(settle)
            .setStartDelay(i * 34L)
            .setDuration(360)
            .start()
    }

    fun drag(e: MotionEvent) {
        if (closing) return
        val xy = screenPoint
        layer.getLocationOnScreen(xy)
        val target =
            items.firstOrNull {
                hypot(
                    e.rawX - xy[0] - it.left - it.width / 2,
                    e.rawY - xy[1] - it.top - it.height / 2,
                ) < density * 31
            }
        if (hovered !== target) {
            hovered?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(140)?.start()
            hovered = target
            target?.animate()?.scaleX(1.24f)?.scaleY(1.24f)?.setDuration(160)?.start()
        }
        if (e.actionMasked == MotionEvent.ACTION_UP) target?.performClick()
        if (e.actionMasked == MotionEvent.ACTION_CANCEL) close()
    }

    fun close(action: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        items.forEachIndexed { i, v ->
            v.animate().cancel()
            v.animate()
                .translationX(offsets[i].first)
                .translationY(offsets[i].second)
                .alpha(0f)
                .scaleX(.25f)
                .scaleY(.5f)
                .setStartDelay(0)
                .setDuration(160)
                .setInterpolator(AccelerateInterpolator())
                .start()
        }
        dim.animate()
            .alpha(0f)
            .setDuration(180)
            .withEndAction {
                previousFocus.importantForAccessibility = oldAccess
                root.removeView(layer)
                if (host.actions === this) {
                    host.finishActions()
                    if (!host.isFinishing && !host.isDestroyed) action?.invoke()
                }
            }
            .start()
    }
}

// Material 3 sliding selection indicator for filter chips (8dp unselected -> pill selected) and tabs.
internal class Selection(
    private val host: MainActivity,
    private val row: LinearLayout,
    private val fill: Boolean = false,
) {
    private val selectedRadius = if (fill) 20 else 16
    private val idleRadius = if (fill) 20 else 8
    private val marker = host.bg(host.secondaryContainer, selectedRadius)
    val frame =
        object : FrameLayout(host) {
            init {
                setWillNotDraw(false)
            }

            override fun onDraw(canvas: android.graphics.Canvas) = marker.draw(canvas)
        }
    private var index = -1
    private var slide: ValueAnimator? = null

    init {
        frame.addView(
            row,
            FrameLayout.LayoutParams(if (fill) MATCH_PARENT else WRAP_CONTENT, WRAP_CONTENT),
        )
        row.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> position(false) }
    }

    private fun position(animate: Boolean) {
        val v = row.getChildAt(index) ?: return
        if (v.width == 0) return
        val from = marker.copyBounds()
        slide?.cancel()
        fun draw(t: Float) {
            fun lerp(a: Int, b: Int) = (a + (b - a) * t).roundToInt()
            marker.setBounds(lerp(from.left, v.left), v.top, lerp(from.right, v.right), v.bottom)
            frame.invalidate()
        }
        if (!animate || from.isEmpty || !ValueAnimator.areAnimatorsEnabled()) {
            draw(1f)
            return
        }
        slide =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 300
                interpolator = m3Emphasized
                addUpdateListener { draw(it.animatedValue as Float) }
                start()
            }
    }

    fun select(next: Int) {
        val previous = index
        index = next
        for (i in 0 until row.childCount) {
            val label = row.getChildAt(i) as TextView
            if (previous >= 0 && i != previous && i != next) continue
            label.isSelected = i == next
            if (previous < 0)
                label.background =
                    host.bg(
                        if (fill) host.surfaceContainerHigh else host.surfaceBg,
                        idleRadius,
                        host.outlineVariant,
                        1,
                    )
            label.background.alpha = if (i == next) 0 else 255
            label.setTextColor(
                if (i == next) host.onSecondaryContainer else host.onSurfaceVariant
            )
        }
        position(previous >= 0)
    }
}
