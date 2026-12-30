package dev.ksw

import android.animation.*
import android.graphics.Outline
import android.graphics.Rect
import android.view.*
import android.view.animation.PathInterpolator
import androidx.core.view.doOnPreDraw
import kotlin.math.roundToInt

// Official Material Design 3 easing tokens (m3.material.io/styles/motion/easing-and-duration)
internal val m3Emphasized = PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f)
internal val m3EmphasizedDecel = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)
internal val m3EmphasizedAccel = PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f)
internal val m3Standard = PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f)
internal val containerEase = m3Emphasized

internal fun View.screenBox(): Rect {
    val xy = IntArray(2)
    getLocationOnScreen(xy)
    return Rect(xy[0], xy[1], xy[0] + width, xy[1] + height)
}

// Reveal the actual destination through a moving rounded outline. It keeps its
// final layout, including TextureView, throughout the transition.
internal class ContainerMotion(
    private val target: ViewGroup,
    private val origin: Rect,
    private val endRadius: Float,
    private val backdrop: View? = null,
    private val onOpen: () -> Unit = {},
) {
    private val mask = Rect()
    private var radius = 0f
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private val original = target.outlineProvider
    private val clip = target.clipToOutline
    private val outline =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, out: Outline) {
                out.setRoundRect(mask, radius)
            }
        }
    private val originalLayer = (backdrop ?: target).layerType
    private var closing = false

    fun open() {
        target.doOnPreDraw { if (!closing) run(true, onOpen) }
    }

    fun close(done: () -> Unit) {
        if (closing) return
        closing = true
        run(false, done)
    }

    private fun run(opening: Boolean, done: () -> Unit) {
        animator?.apply {
            removeAllListeners()
            cancel()
        }
        if (!target.isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
            (backdrop ?: target).setLayerType(originalLayer, null)
            target.outlineProvider = original
            target.clipToOutline = clip
            done()
            return
        }
        // Cache just the static half of the transition. A live TextureView
        // must continue updating independently from the reveal.
        val cached = backdrop ?: target
        if (cached.isHardwareAccelerated) cached.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        val end = target.screenBox()
        end.offset(-target.translationX.roundToInt(), -target.translationY.roundToInt())
        val w = end.width()
        val h = end.height()
        val startW = origin.width().coerceIn(1, w)
        val startH = origin.height().coerceIn(1, h)
        val left = (origin.centerX() - end.left - startW / 2).coerceIn(0, w - startW)
        val top = (origin.centerY() - end.top - startH / 2).coerceIn(0, h - startH)
        val dx = origin.centerX() - (end.left + left + startW / 2)
        val dy = origin.centerY() - (end.top + top + startH / 2)
        val startRadius =
            if (backdrop != null) 20f * target.resources.displayMetrics.density
            else minOf(startW, startH) * .5f
        target.outlineProvider = outline
        target.clipToOutline = true
        fun render(t: Float) {
            progress = t
            backdrop?.alpha = 1f - t
            val u = 1f - t
            target.translationX = dx * u
            target.translationY = dy * u
            mask.set(
                (left * u).roundToInt(),
                (top * u).roundToInt(),
                w - ((w - left - startW) * u).roundToInt(),
                h - ((h - top - startH) * u).roundToInt(),
            )
            radius = startRadius * u + endRadius * t
            target.invalidateOutline()
            target.alpha = (t * 3f).coerceIn(0f, 1f)
        }
        render(progress)
        animator =
            ValueAnimator.ofFloat(progress, if (opening) 1f else 0f).apply {
                duration = if (opening) 400L else (200L * progress).toLong().coerceAtLeast(100L)
                interpolator = if (opening) m3EmphasizedDecel else m3EmphasizedAccel
                addUpdateListener { render(it.animatedValue as Float) }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (!opening || backdrop != null)
                                cached.setLayerType(originalLayer, null)
                            target.outlineProvider = original
                            target.clipToOutline = clip
                            done()
                        }
                    }
                )
                start()
            }
    }
}
