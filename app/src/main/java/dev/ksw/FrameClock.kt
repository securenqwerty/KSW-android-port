package dev.ksw

/** Render-thread clock. All timestamps are from Choreographer, including after resume. */
internal class FrameClock {
    private var previous = -1L
    private var callback = -1L
    private var deadline = 0L
    private var period = 0L
    private var debt = 0L

    fun reset() {
        previous = -1L
        callback = -1L
        debt = 0L
        period = 0L
    }

    /** Zero skips a display refresh. A positive result is the animation step in nanoseconds. */
    fun advance(now: Long, fps: Int): Long {
        if (now <= callback) return 0L
        val gap = now - callback
        callback = now
        val interval = 1_000_000_000L / fps.coerceIn(1, 120)
        if (interval != period) {
            period = interval
            deadline = if (previous < 0) now else previous + interval
        }
        if (now + 1_000_000L < deadline) return 0L
        val elapsed = if (previous < 0) interval else now - previous
        previous = now

        // Keep fractional phase for e.g. 60 fps on 90 Hz. After a missed callback
        // don't repay a late frame with an unusually short presentation.
        val late = now - deadline
        if (
            late >= interval ||
                (late > interval / 3 && gap > interval * 9 / 10) ||
                kotlin.math.abs(late) < 250_000L
        )
            deadline = now
        deadline += interval

        // Spread an isolated hitch over subsequent frames. Bound the backlog so
        // sustained GPU overload follows actual throughput without accumulating lag.
        val available = elapsed.coerceAtMost(150_000_000L) + debt
        debt = (available - interval - interval / 5).coerceIn(0L, minOf(50_000_000L, interval * 2))
        return (available - debt).coerceAtMost(150_000_000L)
    }
}
