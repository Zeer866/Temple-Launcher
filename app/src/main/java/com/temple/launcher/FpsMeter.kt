package com.temple.launcher

import android.view.Choreographer
import kotlin.math.roundToInt

/** Mide los fotogramas por segundo que dibuja la pantalla del launcher. */
class FpsMeter(private val onFps: (Int) -> Unit) : Choreographer.FrameCallback {
    private var frames = 0
    private var last = 0L
    private var running = false

    fun start() {
        if (running) return
        running = true
        frames = 0
        last = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (last == 0L) last = frameTimeNanos
        frames++
        val dt = frameTimeNanos - last
        if (dt >= 1_000_000_000L) {
            onFps((frames * 1_000_000_000.0 / dt).roundToInt())
            frames = 0
            last = frameTimeNanos
        }
        Choreographer.getInstance().postFrameCallback(this)
    }
}
