package org.jetbrains.skiko

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
import org.jetbrains.skiko.util.uiTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class OpenGlFrameClockTest {
    // SKIKO-1250: only compare timestamps from the same layer. The first draw may
    // be forced by the window toolkit, so explicitly request a scheduled frame first.
    @Test
    fun `scheduled and immediate draws use the same timeline`() {
        val selected = System.getProperty("skiko.test.ui.renderApi", "all")
        assumeTrue("OpenGL not requested", selected == "all" || selected == "OPENGL")
        assumeTrue("No OpenGL backend for this target", GraphicsApi.OPENGL in SkikoProperties.fallbackRenderApiQueue(null))
        uiTest {
            if (renderApi != GraphicsApi.OPENGL) return@uiTest
            val window = UiTestWindow()
            try {
                val frames = Channel<Long>(Channel.CONFLATED)
                window.layer.renderDelegate = SkikoRenderDelegate { _, _, _, time -> frames.trySend(time) }
                window.isUndecorated = true
                window.setSize(160, 120)
                window.isVisible = true
                assertRenderApiFor(window.layer)
                // CI machines may use the software fallback. Never count that as an OpenGL assertion.
                assumeTrue("OpenGL is unavailable: software fallback", window.layer.renderApi == GraphicsApi.OPENGL)

                suspend fun scheduledFrame(): Long {
                    frames.tryReceive()
                    window.layer.needRender(true)
                    return withTimeout(5000L) { frames.receive() }
                }

                val before = scheduledFrame()
                frames.tryReceive()
                window.layer.renderImmediately()
                val immediate = frames.tryReceive().getOrThrow()
                val after = scheduledFrame()
                assertEquals(GraphicsApi.OPENGL, window.layer.renderApi)
                assertTrue("Frame time went backwards: $before -> $immediate -> $after", immediate in before..after)
            } finally {
                window.dispose()
            }
        }
    }
}
