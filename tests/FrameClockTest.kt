package dev.ksw

import kotlin.math.abs

fun main() {
    for (hz in listOf(60, 90, 120)) {
        for (fps in listOf(24, 30, 45, 60, 90, 120)) {
            val clock = FrameClock()
            val frames = (0 until hz * 10).map { clock.advance(it * 1_000_000_000L / hz, fps) }.filter { it > 0 }
            check(frames.size == minOf(hz, fps) * 10) { "$hz/$fps: ${frames.size}" }
            check(abs(frames.sum() - 10_000_000_000L) < 80_000_000L)
            if (hz % fps == 0) check(frames.max() - frames.min() <= 1L)
        }
    }
    val clock = FrameClock()
    val dt = 16_666_667L
    val steps = (0..20).filter { it != 4 }.map { clock.advance(it * dt, 60) }
    check(steps.max() <= 20_000_000L && abs(steps.sum() - 21*dt) <= 1L)
    clock.reset()
    check(clock.advance(99_000_000_000L, 30) == 33_333_333L)
    clock.reset()
    val missed = listOf(0,1,3,4,5,6,7,8,9).map { clock.advance(it*dt,30) }
    check(missed[3] == 0L && missed[2] <= 40_000_000L)
    clock.reset()
    check(clock.advance(0L,30) > 0 && clock.advance(dt,60) > 0)
    check(clock.advance(2*dt,30) == 0L && clock.advance(3*dt,30) > 0)
    println("Frame clock OK")
}
