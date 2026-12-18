package org.jetbrains.skiko

import kotlin.math.ceil

internal class WebFrameScheduler(
    private var highRefreshRate: Boolean,
    private val drawFrame: (Double) -> Unit
) {
    private val clock: WebFrameClock = WebFrameClock()

    private var requested = false
    private var disposed = false
    private var timer: Int? = null
    private var task: Int? = null
    private var raf: Int? = null
    private var phase = Double.NaN
    private var lastDraw = Double.NEGATIVE_INFINITY
    private var deadline = Double.NEGATIVE_INFINITY
    private var drawing = false
    private var frameInterval = Double.NaN
    private val sampleInterval get() = frameInterval / 2
    private val minFrameSpacing get() = frameInterval - sampleInterval / 2
    private val refreshRate = WebRefreshRate { fps ->
        val interval = if (fps > 0) 1000.0 / fps else Double.NaN
        if (interval != frameInterval) {
            stop()
            frameInterval = interval
            phase = Double.NaN
            lastDraw = Double.NEGATIVE_INFINITY
            deadline = Double.NEGATIVE_INFINITY
            if (requested && !drawing && !disposed) schedule()
        }
    }
    private val visibilityChanged: () -> Unit = {
        if (clock.isVisible()) {
            phase = Double.NaN
            lastDraw = Double.NEGATIVE_INFINITY
            deadline = Double.NEGATIVE_INFINITY
            if (requested) schedule()
        } else {
            stop()
        }
    }

    private val animationCallback: (Double) -> Unit = { onAnimationFrame(it) }

    init {
        if (highRefreshRate) {
            clock.setVisibilityListener(visibilityChanged)
            refreshRate.start()
        }
    }

    private fun onAnimationFrame(timestamp: Double) {
        raf = null
        if (disposed) return
        if (!highRefreshRate || frameInterval.isNaN()) {
            if (!highRefreshRate || clock.isVisible()) renderFrame(timestamp)
        } else if (requested && clock.isVisible()) {
            // Queued rendering updates make Safari flush scroll positions without waiting for IPC acknowledgements.
            phase = timestamp
            raf = clock.requestAnimationFrame(animationCallback)
        }
    }

    fun setHighRefreshRateEnabled(enabled: Boolean) {
        if (disposed || highRefreshRate == enabled) return
        stop()
        highRefreshRate = enabled
        phase = Double.NaN
        lastDraw = Double.NEGATIVE_INFINITY
        deadline = Double.NEGATIVE_INFINITY
        clock.setVisibilityListener(if (enabled) visibilityChanged else null)
        if (enabled) refreshRate.start() else {
            refreshRate.stop()
            frameInterval = Double.NaN
        }
        if (requested && !drawing && raf == null && task == null && timer == null) schedule()
    }

    fun requestFrame() {
        if (disposed || requested) return
        requested = true
        if (!drawing) schedule()
    }

    private fun schedule() {
        if (disposed) return
        if (!highRefreshRate) {
            raf = clock.requestAnimationFrame(animationCallback)
            return
        }
        if (!clock.isVisible() || task != null || timer != null) return
        clock.setHighRefreshRateActive(true)
        if (raf == null) raf = clock.requestAnimationFrame(animationCallback)
        if (frameInterval.isNaN()) return
        // MessageChannel computes the next phase-locked sample, then a timer executes it.
        // This also breaks nested timer clamping.
        task = clock.postTask {
            task = null
            if (!disposed && requested && clock.isVisible()) {
                val now = clock.now()
                val anchor = if (phase.isNaN()) 0.0 else phase
                val earliest = maxOf(now, deadline + sampleInterval / 2)
                deadline = anchor +
                    ceil((earliest - anchor + LEAD_TIME) / sampleInterval) * sampleInterval - LEAD_TIME
                timer = clock.setTimeout({
                    timer = null
                    tick()
                }, maxOf(0.0, deadline - now))
            }
        }
    }

    private fun tick() {
        if (disposed || !requested || !clock.isVisible()) return
        val now = clock.now()
        // Poll twice per refresh, but draw at most once per display interval, allowing
        // for iOS's rounded clock.
        if (now - lastDraw < minFrameSpacing) {
            schedule()
            return
        }
        lastDraw = now
        renderFrame(now)
    }

    private fun renderFrame(timestamp: Double) {
        requested = false
        drawing = true
        try {
            drawFrame(timestamp)
        } finally {
            drawing = false
            // Include the complete draw/submit work before scheduling the next sample.
            if (requested && !disposed) schedule() else stop()
        }
    }

    private fun stop() {
        timer?.let(clock::cancelTimeout)
        task?.let(clock::cancelTask)
        raf?.let(clock::cancelAnimationFrame)
        timer = null
        task = null
        raf = null
        clock.setHighRefreshRateActive(false)
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        requested = false
        stop()
        refreshRate.stop()
        clock.close()
    }
}

private const val LEAD_TIME = 1.0
