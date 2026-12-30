package dev.ksw

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

// Plain Material 3 tonal surface backdrop.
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

class GlassStage(ctx: Context) : FrameLayout(ctx) {
    var settings: View? = null
    var add: View? = null
}

// Material 3 Filled Card: flat tonal elevation 0, 12dp medium shape corner radius, ripple.
fun MainActivity.glassCard() =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val r = 12.dp.toFloat()
        val base =
            GradientDrawable().apply {
                setColor(surfaceContainerHighest)
                cornerRadius = r
            }
        val mask =
            GradientDrawable().apply {
                setColor(0xffffffff.toInt())
                cornerRadius = r
            }
        background = RippleDrawable(ColorStateList.valueOf(rippleColor), base, mask)
        clipToOutline = true
        outlineProvider =
            object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
    }
