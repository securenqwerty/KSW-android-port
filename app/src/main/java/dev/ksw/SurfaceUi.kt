package dev.ksw

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.os.Build
import android.view.*
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import kotlin.math.*

enum class Symbol {
    ADD,
    SETTINGS,
    SEARCH,
    STAR,
    BACK,
    NEXT,
    CLOSE,
    PLAY,
    PAUSE,
    FILE,
    LINK,
    CODE,
    SYNC,
}

class Glyph(private val symbol: Symbol, private val tint: Int, private val solid: Boolean = false) :
    Drawable() {
    private val pen =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = if (solid) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 1.9f
        }

    override fun draw(c: Canvas) {
        c.save()
        c.translate(bounds.left.toFloat(), bounds.top.toFloat())
        c.scale(bounds.width() / 24f, bounds.height() / 24f)
        fun line(vararg a: Int) {
            val p = Path()
            p.moveTo(a[0].toFloat(), a[1].toFloat())
            for (i in 2 until a.size step 2) p.lineTo(a[i].toFloat(), a[i + 1].toFloat())
            c.drawPath(p, pen)
        }
        when (symbol) {
            Symbol.ADD -> {
                line(4, 12, 20, 12)
                line(12, 4, 12, 20)
            }
            Symbol.SEARCH -> {
                c.drawCircle(10.5f, 10.5f, 6.8f, pen)
                line(16, 16, 21, 21)
            }
            Symbol.SETTINGS -> {
                c.drawCircle(12f, 12f, 3.4f, pen)
                val rim = Path()
                for (i in 0 until 32) {
                    val a = (i - 0.5) * PI / 16
                    val r = if (i % 4 < 2) 10f else 7.8f
                    val x = 12 + r * cos(a).toFloat()
                    val y = 12 + r * sin(a).toFloat()
                    if (i == 0) rim.moveTo(x, y) else rim.lineTo(x, y)
                }
                rim.close()
                c.drawPath(rim, pen)
            }
            Symbol.STAR ->
                line(12, 2, 15, 9, 22, 10, 17, 15, 18, 22, 12, 18, 6, 22, 7, 15, 2, 10, 9, 9, 12, 2)
            Symbol.BACK -> {
                line(11, 5, 4, 12, 11, 19)
                line(4, 12, 21, 12)
            }
            Symbol.NEXT -> line(9, 6, 15, 12, 9, 18)
            Symbol.CLOSE -> {
                line(6, 6, 18, 18)
                line(6, 18, 18, 6)
            }
            Symbol.PAUSE -> {
                line(8, 5, 8, 19)
                line(16, 5, 16, 19)
            }
            Symbol.PLAY -> line(7, 4, 20, 12, 7, 20, 7, 4)
            Symbol.FILE -> {
                line(5, 2, 14, 2, 19, 7, 19, 22, 5, 22, 5, 2)
                line(13, 3, 13, 8, 18, 8)
                line(9, 13, 15, 13)
                line(9, 17, 13, 17)
            }
            Symbol.CODE -> {
                line(7, 6, 2, 12, 7, 18)
                line(17, 6, 22, 12, 17, 18)
                line(14, 3, 10, 21)
            }
            Symbol.SYNC -> {
                c.drawArc(4f, 4f, 20f, 20f, 25f, 140f, false, pen)
                c.drawArc(4f, 4f, 20f, 20f, 205f, 140f, false, pen)
                line(15, 10, 21, 10, 21, 4)
                line(3, 20, 3, 14, 9, 14)
            }
            Symbol.LINK -> {
                c.rotate(-45f, 12f, 12f)
                c.drawArc(1.5f, 7f, 11.5f, 17f, 90f, 180f, false, pen)
                c.drawArc(12.5f, 7f, 22.5f, 17f, -90f, 180f, false, pen)
                line(7, 7, 9, 7)
                line(7, 17, 9, 17)
                line(15, 7, 17, 7)
                line(15, 17, 17, 17)
                line(8, 12, 16, 12)
            }
        }
        c.restore()
    }

    override fun setAlpha(alpha: Int) {
        pen.alpha = alpha
    }

    override fun setColorFilter(f: ColorFilter?) {
        pen.colorFilter = f
    }

    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

fun MainActivity.icon(
    symbol: Symbol,
    description: String,
    diameter: Int = 48,
    ink: Int = white,
    fill: Int = panel,
    size: Int = 24,
    action: () -> Unit,
) =
    ImageButton(this).apply {
        contentDescription = description
        scaleType = ImageView.ScaleType.FIT_CENTER
        pad((diameter - size) / 2)
        setImageDrawable(Glyph(symbol, ink))
        background =
            RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                bg(fill, diameter),
                bg(0xffffffff.toInt(), diameter),
            )
        elastic()
        openOnClick(action)
    }

fun MainActivity.dialog(
    title: String,
    body: View,
    confirm: String = "Сохранить",
    compact: Boolean = false,
    expanded: () -> Boolean = { false },
    heading: View? = null,
    pinned: View? = null,
    save: (() -> Unit)? = null,
): Dialog {
    currentFocus?.let {
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(it.windowToken, 0)
    }
    val origin = openingBox
    val d =
        object : Dialog(this) {
            var motion: ContainerMotion? = null

            private fun finish() = super.dismiss()

            override fun dismiss() {
                if (isShowing && !isFinishing && !isDestroyed && motion != null)
                    motion?.close { finish() }
                else finish()
            }
        }
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val pane =
        object : LinearLayout(this) {
                override fun onMeasure(w: Int, h: Int) {
                    val cap =
                        (root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels) *
                            (if (!compact) 93
                            else if (heading != null) 55 else if (expanded()) 78 else 46) / 100
                    super.onMeasure(
                        w,
                        MeasureSpec.makeMeasureSpec(
                            min(cap, MeasureSpec.getSize(h).takeIf { it > 0 } ?: cap),
                            if (
                                pinned != null &&
                                    MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED &&
                                    MeasureSpec.getSize(h) >= cap
                            )
                                MeasureSpec.EXACTLY
                            else MeasureSpec.AT_MOST,
                        ),
                    )
                }
            }
            .apply {
                orientation = LinearLayout.VERTICAL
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
                elevation = 8.dp.toFloat()
                setPadding(0, 12.dp, 0, 16.dp)
            }
    // Official M3 drag handle: 32x4dp, onSurfaceVariant at ~40%, 12dp top / 10dp bottom
    pane.addView(
        View(this).apply {
            background = bg((onSurfaceVariant and 0x00ffffff) or 0x66000000, 2)
        },
        LinearLayout.LayoutParams(32.dp, 4.dp).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = 12.dp
        },
    )
    val top = row().apply { setPadding(24.dp, 0, 12.dp, 8.dp) }
    top.add(heading ?: label(title, 22, onSurface, true), 0, WRAP_CONTENT, 1f)
    top.add(
        icon(Symbol.CLOSE, "Закрыть", ink = onSurfaceVariant, fill = Color.TRANSPARENT) {
            d.dismiss()
        },
        48.dp,
        48.dp,
    )
    pane.add(top)
    pinned?.let { field ->
        pane.add(
            col().apply {
                setPadding(24.dp, 0, 24.dp, 8.dp)
                add(field)
            }
        )
    }
    val scroll =
        ScrollView(this).apply {
            setPadding(24.dp, 0, 24.dp, 12.dp)
            addView(body)
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            scrollBarSize = 4.dp
            if (Build.VERSION.SDK_INT >= 29)
                verticalScrollbarThumbDrawable = bg(outlineVariant, 4)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
    pane.add(scroll, MATCH_PARENT, WRAP_CONTENT, 1f)
    (scroll.layoutParams as LinearLayout.LayoutParams).rightMargin = 4.dp
    if (save != null) {
        pane.addView(
            View(this).apply { setBackgroundColor(outlineVariant) },
            LinearLayout.LayoutParams(MATCH_PARENT, 1.dp),
        )
        val footer = row().apply { setPadding(24.dp, 12.dp, 24.dp, 0) }
        footer.add(textButton("Отмена") { d.dismiss() }, 0, 44.dp, 1f)
        footer.add(
            button(confirm, true) {
                runCatching(save)
                    .onSuccess { d.dismiss() }
                    .onFailure { toast(it.message ?: "Проверьте значения") }
            },
            0,
            44.dp,
            1.35f,
            12,
        )
        pane.add(footer)
    }
    val container =
        FrameLayout(this).apply {
            setOnClickListener { d.cancel() }
            pane.isClickable = true
            addView(
                pane,
                FrameLayout.LayoutParams(
                    min(resources.displayMetrics.widthPixels, 640.dp),
                    WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
                ),
            )
        }
    container.addOnAttachStateChangeListener(
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = menuVisible(true)

            override fun onViewDetachedFromWindow(v: View) = menuVisible(false)
        }
    )
    d.setContentView(container)
    d.setCanceledOnTouchOutside(true)
    d.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setDimAmount(if (compact) .20f else .32f)
        setGravity(Gravity.BOTTOM)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    d.window?.setWindowAnimations(0)
    d.show()
    d.window?.setLayout(MATCH_PARENT, MATCH_PARENT)
    if (origin != null && android.animation.ValueAnimator.areAnimatorsEnabled()) {
        d.motion = ContainerMotion(pane, origin, 26.dp.toFloat()).also { it.open() }
    } else pane.arrive(48.dp)
    return d
}

fun MainActivity.menuSheet(
    title: String,
    names: Array<String>,
    selected: Int = -1,
    pick: (Int) -> Unit,
) {
    val body = col()
    lateinit var sheet: Dialog
    val icons = listOf(Symbol.FILE, Symbol.LINK, Symbol.CODE, Symbol.SYNC)
    names.forEachIndexed { i, name ->
        val line =
            row().apply {
                pad(16, 12)
                minimumHeight = 56.dp
                background =
                    RippleDrawable(
                        ColorStateList.valueOf(rippleColor),
                        bg(
                            if (i == selected) secondaryContainer else surfaceContainer,
                            16,
                            if (i == selected) Color.TRANSPARENT else outlineVariant,
                            if (i == selected) 0 else 1,
                        ),
                        bg(0xffffffff.toInt(), 16),
                    )
                elastic()
                openOnClick {
                    sheet.dismiss()
                    pick(i)
                }
            }
        if (title == "Импорт")
            line.add(
                ImageView(this).apply { setImageDrawable(Glyph(icons[i], primary)) },
                24.dp,
                24.dp,
            )
        line.add(
            label(
                name,
                16,
                if (i == selected) onSecondaryContainer else onSurface,
                i == selected,
            ),
            0,
            WRAP_CONTENT,
            1f,
            if (title == "Импорт") 16 else 0,
        )
        line.add(
            ImageView(this).apply {
                setImageDrawable(Glyph(Symbol.NEXT, if (i == selected) onSecondaryContainer else onSurfaceVariant))
            },
            20.dp,
            20.dp,
            gap = 6,
        )
        body.add(line, gap = 8)
    }
    sheet = dialog(title, body)
}

// A narrow visible thumb and a wider drag target. Leave normal gallery
// gestures alone when the initial press is outside the thumb.
@android.annotation.SuppressLint("ViewConstructor")
class GalleryScroll(private val host: MainActivity, private val grid: GridView) : View(host) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = host.outlineVariant }
    private var topY = 0f
    private var extent = 0f
    private var grab = 0f
    private var lastRow = 0

    override fun onDraw(canvas: Canvas) {
        extent = 0f
        val cols = max(1, grid.numColumns)
        val first = grid.getChildAt(0) ?: return
        val stride = first.height + grid.verticalSpacing
        if (stride <= 0) return
        val rows = (grid.count + cols - 1) / cols
        val total = rows * stride + grid.paddingBottom + grid.paddingTop - grid.verticalSpacing
        val range = total - grid.height
        if (range <= 0) {
            extent = 0f
            return
        }
        extent = min(height.toFloat(), max(60 * density, height * grid.height.toFloat() / total))
        val offset = grid.firstVisiblePosition / cols * stride + grid.paddingTop - first.top
        lastRow = ceil(range.toFloat() / stride).toInt()
        topY = (height - extent) * (offset.toFloat() / range).coerceIn(0f, 1f)
        val x = width - 7 * density
        val r = if (isPressed) 4 * density else 2.5f * density
        paint.color = if (isPressed) host.primary else host.outlineVariant
        canvas.drawRoundRect(x - r, topY, x + r, topY + extent, r, r, paint)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (extent == 0f || e.y !in (topY - 10 * density)..(topY + extent + 10 * density))
                    return false
                grab = e.y - topY
                isPressed = true
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val ratio = ((e.y - grab) / (height - extent).coerceAtLeast(1f)).coerceIn(0f, 1f)
                grid.setSelection((ratio * lastRow).roundToInt() * max(1, grid.numColumns))
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
                isPressed = false
                parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        invalidate()
        return true
    }
}
