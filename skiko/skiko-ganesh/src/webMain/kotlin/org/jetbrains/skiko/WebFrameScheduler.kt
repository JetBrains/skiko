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

    init {
        if (highRefreshRate) clock.setVisibilityListener(visibilityChanged)
    }

    private val animationCallback: (Double) -> Unit = { onAnimationFrame(it) }

    private fun onAnimationFrame(timestamp: Double) {
        raf = null
        if (disposed) return
        if (!highRefreshRate) {
            renderFrame(timestamp)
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
        if (requested && !drawing) schedule()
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
        // As in the article's controller: MessageChannel computes the next phase-locked
        // sample, then a timer executes it. This also breaks nested timer clamping.
        task = clock.postTask {
            task = null
            if (!disposed && requested && clock.isVisible()) {
                val now = clock.now()
                val anchor = if (phase.isNaN()) 0.0 else phase
                val earliest = maxOf(now, deadline + SAMPLE_INTERVAL / 2)
                deadline = anchor +
                    ceil((earliest - anchor + LEAD_TIME) / SAMPLE_INTERVAL) * SAMPLE_INTERVAL - LEAD_TIME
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
        // for iOS's rounded clock just as the article's renderer does.
        if (now - lastDraw < MIN_FRAME_SPACING) {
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
        clock.close()
    }
}

private const val FRAME_INTERVAL = 1000.0 / 120
private const val SAMPLE_INTERVAL = FRAME_INTERVAL / 2
private const val LEAD_TIME = 1.0
private const val MIN_FRAME_SPACING = FRAME_INTERVAL - SAMPLE_INTERVAL / 2
