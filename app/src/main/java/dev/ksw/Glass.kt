package dev.ksw

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

// Plain Material 3 tonal surface backdrop (replaces the old animated aurora shader).
class Aurora(context: Context) : View(context) {
    var running = false
    var surfaceColor: Int = 0xff0f1413.toInt()
        set(value) {
            field = value
            setBackgroundColor(value)
        }

    init {
        setBackgroundColor(surfaceColor)
    }
}

// Standard container replacing the old AGSL refractive lens stage.
class GlassStage(ctx: Context) : FrameLayout(ctx) {
    var settings: View? = null
    var add: View? = null
}

// Material 3 Filled Card with crisp 16dp rounding, tonal surface, hairline border, and ripple.
fun MainActivity.glassCard() =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val base =
            GradientDrawable().apply {
                setColor(surfaceContainerLow)
                cornerRadius = 16.dp.toFloat()
                setStroke(1.dp, outlineVariant)
            }
        val mask =
            GradientDrawable().apply {
                setColor(0xffffffff.toInt())
                cornerRadius = 16.dp.toFloat()
            }
        background = RippleDrawable(ColorStateList.valueOf(rippleColor), base, mask)
        clipToOutline = true
        outlineProvider =
            object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, 16.dp.toFloat())
                }
            }
    }
