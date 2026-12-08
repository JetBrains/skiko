package org.jetbrains.skiko

import kotlinx.browser.document
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.Paint
import org.jetbrains.skiko.tests.runTest
import org.jetbrains.skiko.wasm.EmscriptenWebGLContextAttributes
import org.khronos.webgl.WebGLRenderingContext
import org.khronos.webgl.WebGLRenderingContextBase
import org.w3c.dom.HTMLCanvasElement
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsNumber
import kotlin.js.js
import kotlin.js.toInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SkiaLayerTest {

    @Test
    fun explicitResizeRecreatesSurface() = runTest {
        withLayer(100, 100) { canvas, layer ->
            val renderDelegate = TestRenderDelegate(fillColor = Color.RED)
            layer.renderDelegate = renderDelegate

            layer.attachTo(canvas)
            val activeContextsAfterAttach = createdGlContexts(canvas)

            assertTrue(activeContextsAfterAttach > 0, "the WebGL spy must observe the first attach")
            assertEquals(100, layer.state?.width)
            assertEquals(100, layer.state?.height)

            layer.requestAndAwaitRender()
            assertEquals(1, renderDelegate.renders, "exactly one frame per needRender()")
            renderDelegate.assertRendered(100, 100, Color.RED, "initial frame")

            canvas.width = 200
            canvas.height = 150
            layer.resize(200, 150)
            assertEquals(200, layer.state?.width)
            assertEquals(150, layer.state?.height)

            layer.requestAndAwaitRender()
            assertEquals(2, renderDelegate.renders, "resize must not skip or duplicate frames")
            renderDelegate.assertRendered(200, 150, Color.RED, "frame after growing resize")

            // Shrinking must recreate the surface as well.
            canvas.width = 60
            canvas.height = 40
            layer.resize(60, 40)
            layer.requestAndAwaitRender()
            assertEquals(3, renderDelegate.renders, "resize must not skip or duplicate frames")
            renderDelegate.assertRendered(60, 40, Color.RED, "frame after shrinking resize")

            // Resizing to the same size is a no-op in CanvasRenderer.resize, but must keep
            // rendering: the canvas drawing buffer is still cleared by the attribute write.
            layer.resize(60, 40)
            layer.requestAndAwaitRender()
            assertEquals(4, renderDelegate.renders, "resize must not skip or duplicate frames")
            renderDelegate.assertRendered(60, 40, Color.RED, "frame after same-size resize")

            assertEquals(
                activeContextsAfterAttach, createdGlContexts(canvas),
                "resize must reuse the existing WebGL context"
            )
        }
    }

    @Test
    fun reattachToSameCanvasReusesWebGlContext() = runTest {
        withLayer(100, 100) { canvas, layer ->
            val renderDelegate = TestRenderDelegate(fillColor = Color.RED)
            layer.renderDelegate = renderDelegate

            layer.attachTo(canvas)
            val initialState = assertNotNull(layer.state)
            val activeContextsAfterAttach = createdGlContexts(canvas)
            assertTrue(activeContextsAfterAttach > 0, "the WebGL spy must observe the first attach")

            layer.requestAndAwaitRender()
            assertEquals(1, renderDelegate.renders, "resize must not skip or duplicate frames")

            // Simulate Compose's behaviour: it calls attachTo() on every resize;
            // each call used to create another emscripten context handle + DirectContext over the same WebGLRenderingContext,
            // and eventually the orphaned one corrupted the live context's GL state cache when the GC
            // finally destroyed it (CMP-8615).
            repeat(100) { i ->
                val newSize = 120 + i * 10
                canvas.width = newSize
                canvas.height = newSize
                layer.attachTo(canvas)

                assertEquals(
                    activeContextsAfterAttach, createdGlContexts(canvas),
                    "same-canvas re-attach must not create another WebGL context / DirectContext"
                )
                assertSame(
                    initialState, layer.state,
                    "same-canvas re-attach must reuse the CanvasRenderer"
                )
                assertEquals(newSize, layer.state?.width)
                assertEquals(newSize, layer.state?.height)

                layer.requestAndAwaitRender()
                assertEquals(2 + i, renderDelegate.renders, "the rendering is expected to continue after re-attach")
                renderDelegate.assertRendered(newSize, newSize, Color.RED, "frame after re-attach #$i")
            }
        }
    }

    @Test
    fun detachAndAttachToDifferentCanvas() = runTest {
        withCanvas(100, 100) { canvas1 ->
            withCanvas(200, 200) { canvas2 ->
                val layer = SkiaLayer()
                try {
                    val renderDelegate = TestRenderDelegate(fillColor = Color.RED)
                    layer.renderDelegate = renderDelegate

                    layer.attachTo(canvas1)
                    val state1 = assertNotNull(layer.state)
                    layer.requestAndAwaitRender()
                    renderDelegate.assertRendered(100, 100, Color.RED, "frame on the first canvas")

                    layer.detach()
                    assertNull(layer.state)
                    assertTrue(state1.isDisposed, "previous renderer must be disposed on detach")

                    layer.attachTo(canvas2)
                    val state2 = assertNotNull(layer.state)
                    assertNotSame(state1, state2, "a different canvas needs a new renderer")
                    assertFalse(state2.isDisposed)
                    assertEquals(200, state2.width)
                    assertEquals(200, state2.height)

                    layer.requestAndAwaitRender()
                    renderDelegate.assertRendered(200, 200, Color.RED, "frame on the second canvas")
                } finally {
                    layer.detach()
                }
            }
        }
    }

    @Test
    fun twoLayersOnTwoCanvasesDoNotInterfere() = runTest {
        withCanvas(100, 100) { canvasRed ->
            withCanvas(100, 100) { canvasBlue ->
                val layerRed = SkiaLayer()
                val layerBlur = SkiaLayer()
                try {
                    val renderDelegateRed = TestRenderDelegate(fillColor = Color.RED)
                    val renderDelegateBlue = TestRenderDelegate(fillColor = Color.BLUE)
                    layerRed.renderDelegate = renderDelegateRed
                    layerBlur.renderDelegate = renderDelegateBlue

                    layerRed.attachTo(canvasRed)
                    layerBlur.attachTo(canvasBlue)

                    layerBlur.needRender()
                    layerRed.needRender()
                    awaitAnimationFrame()

                    renderDelegateRed.assertRendered(100, 100, Color.RED, "red layer, initial frame")
                    renderDelegateBlue.assertRendered(100, 100, Color.BLUE, "blue layer, initial frame")
                    assertNoGlError(canvasRed, "after the initial frames")
                    assertNoGlError(canvasBlue, "after the initial frames")

                    // check that layer blue resize makes its context current to not interfere with layer red.
                    layerRed.requestAndAwaitRender()
                    canvasBlue.width = 250
                    canvasBlue.height = 180
                    layerBlur.resize(250, 180)

                    layerBlur.needRender()
                    layerRed.needRender()
                    awaitAnimationFrame()

                    renderDelegateBlue.assertRendered(250, 180, Color.BLUE, "blue layer after resize")
                    renderDelegateRed.assertRendered(100, 100, Color.RED, "red layer must be unaffected by blue layer resize")

                    // red layer context is current here, and blue layer dispose() must not interfere with the red one.
                    layerBlur.detach()
                    layerRed.requestAndAwaitRender()

                    renderDelegateRed.assertRendered(100, 100, Color.RED, "red layer after blue layer was detached")
                    assertNoGlError(canvasRed, "disposing another layer must not affect this one")
                    assertNoGlError(canvasBlue, "no errors after disposing")
                } finally {
                    layerRed.detach()
                    layerBlur.detach()
                }
            }
        }
    }

    @OptIn(ExperimentalWasmJsInterop::class)
    @Test
    fun createSkiaLayerWithRequestedContextAttributes() = runTest {
        withCanvas(200, 200) { canvas ->
            val layer = SkiaLayer()
            try {
                layer.attachTo(canvas)
                layer.requestAndAwaitRender()
                assertNoGlError(canvas, "no errors after creating")

                val webgl2Context = canvas.getContext("webgl2") as? WebGLRenderingContextBase
                assertNotNull(webgl2Context, "the requested context must be provided by the canvas")
                assertEquals(webgl2Context, currentGLContext(GL))

                val samples = (webgl2Context.getParameter(WebGLRenderingContext.SAMPLES) as JsNumber).toInt()
                assertEquals(0, samples)
                assertEquals(1, layer.state?.requestedSampleCount)
            } finally {
                layer.detach()
            }
        }

        withCanvas(200, 200) { canvas ->
            val layer = SkiaLayer.makeWithContextAttributes(testContextAttributes(enableAntialias = true))
            try {
                layer.attachTo(canvas)
                layer.requestAndAwaitRender()
                assertNoGlError(canvas, "no errors after creating")

                val webgl2Context = canvas.getContext("webgl2") as? WebGLRenderingContextBase
                assertNotNull(webgl2Context, "the requested context must be provided by the canvas")
                assertEquals(webgl2Context, currentGLContext(GL))

                val samples = (webgl2Context.getParameter(WebGLRenderingContext.SAMPLES) as JsNumber).toInt()
                assertTrue(samples > 1, "samples expected to be > 1, but was $samples")
                assertEquals(samples, layer.state?.requestedSampleCount)
            } finally {
                layer.detach()
            }
        }
    }

    @Test
    fun drawsAgainAfterContextIsRestored() = runTest {
        withLayer(100, 100) { canvas, layer ->
            val renderDelegate = TestRenderDelegate(fillColor = Color.RED)
            layer.renderDelegate = renderDelegate
            layer.attachTo(canvas)
            layer.requestAndAwaitRender()
            assertEquals(1, renderDelegate.renders)

            awaitEvent(canvas, "webglcontextlost") { loseContext(canvas) }
            layer.requestAndAwaitRender()
            assertEquals(1, renderDelegate.renders, "no frame is drawn while the context is lost")

            awaitEvent(canvas, "webglcontextrestored") { restoreContext(canvas) }
            renderDelegate.resetAsserts()
            awaitAnimationFrame()
            assertEquals(2, renderDelegate.renders, "the restore must redraw on its own")
            renderDelegate.assertRendered(100, 100, Color.RED, "frame after restore")
        }
    }

    @Test
    fun resizeWhileContextIsLostAppliesOnRestore() = runTest {
        withLayer(100, 100) { canvas, layer ->
            val renderDelegate = TestRenderDelegate(fillColor = Color.RED)
            layer.renderDelegate = renderDelegate
            layer.attachTo(canvas)
            layer.requestAndAwaitRender()

            awaitEvent(canvas, "webglcontextlost") { loseContext(canvas) }
            canvas.width = 200
            canvas.height = 150
            layer.resize(200, 150)
            awaitEvent(canvas, "webglcontextrestored") { restoreContext(canvas) }
            awaitAnimationFrame()

            renderDelegate.assertRendered(200, 150, Color.RED, "frame after restore")
        }
    }

    @Test
    fun detachStopsHandlingContextLoss() = runTest {
        withLayer(100, 100) { canvas, layer ->
            layer.attachTo(canvas)
            layer.detach()

            val restoreRequested = awaitEvent(canvas, "webglcontextlost") { loseContext(canvas) }

            assertFalse(restoreRequested, "a detached layer must not handle events of its old canvas")
        }
    }

    @Test
    fun restoreReplacesTheContextHandle() = runTest {
        withLayer(100, 100) { canvas, layer ->
            layer.attachTo(canvas)
            val handles = registeredGlContexts(GL)

            awaitEvent(canvas, "webglcontextlost") { loseContext(canvas) }
            awaitEvent(canvas, "webglcontextrestored") { restoreContext(canvas) }

            assertEquals(handles, registeredGlContexts(GL), "the restore must unregister the previous handle")
            assertTrue(isCanvasContextRegistered(GL, canvas), "the canvas must still point at its registered handle")
        }
    }
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun registeredGlContexts(gl: GLInterface): Int =
    js("Object.values(gl.contexts).filter(function(c) { return c; }).length")

@OptIn(ExperimentalWasmJsInterop::class)
private fun isCanvasContextRegistered(gl: GLInterface, canvas: HTMLCanvasElement): Boolean =
    js("!!canvas.GLctxObject && gl.contexts[canvas.GLctxObject.handle] === canvas.GLctxObject")

//language=js
private fun testContextAttributes(enableAntialias: Boolean): EmscriptenWebGLContextAttributes = js(
    """(function() {
        return { antialias: enableAntialias ? 1 : 0 };
    })()"""
)

@OptIn(ExperimentalWasmJsInterop::class)
private fun windowRequestAnimationFrame(callback: (Double) -> Unit): Int =
    js("window.requestAnimationFrame(callback)")

/**
 * Counts `canvas.getContext(...)` calls and remembers the returned `WebGLRenderingContext`.
 * Must be installed before the first `attachTo`.
 */
@OptIn(ExperimentalWasmJsInterop::class)
//language=js
private fun installWebGlSpy(canvas: HTMLCanvasElement): Unit = js(
    """(function() {
    var spy = { calls: 0, gl: null };
    canvas.__skikoSpy = spy;
    var original = canvas.getContext;
    canvas.getContext = function() {
        var gl = original.apply(this, arguments);
        if (gl) {
            spy.calls++;
            spy.gl = gl;
        }
        return gl;
    };
})()"""
)

/**
 * Return the number of `getContext` calls that returned a context for this canvas.
 */
@OptIn(ExperimentalWasmJsInterop::class)
private fun createdGlContexts(canvas: HTMLCanvasElement): Int =
    js("canvas.__skikoSpy ? canvas.__skikoSpy.calls : -1")

/**
 * https://developer.mozilla.org/en-US/docs/Web/API/WebGLRenderingContext/getError
 */
@OptIn(ExperimentalWasmJsInterop::class)
private fun glError(canvas: HTMLCanvasElement): Int =
    js("canvas.__skikoSpy && canvas.__skikoSpy.gl ? canvas.__skikoSpy.gl.getError() : -1")

/**
 * Best-effort: Skia calls `glGetError` internally, so it may consume a flag before we look here.
 * Good at catching errors, not proof of their absence - the pixel probes carry that weight.
 */
private fun assertNoGlError(canvas: HTMLCanvasElement, message: String) {
    assertEquals(0, glError(canvas), "$message: unexpected WebGL error")
}

private suspend fun awaitAnimationFrame(): Double = suspendCoroutine { cont ->
    windowRequestAnimationFrame { cont.resume(it) }
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun onNextEvent(canvas: HTMLCanvasElement, type: String, callback: (Boolean) -> Unit): Unit =
    js("canvas.addEventListener(type, function(event) { callback(event.defaultPrevented); }, { once: true })")

/** Runs [trigger] and returns whether the next [type] event of [canvas] had its default prevented. */
private suspend fun awaitEvent(canvas: HTMLCanvasElement, type: String, trigger: () -> Unit): Boolean =
    suspendCoroutine { cont ->
        onNextEvent(canvas, type) { cont.resume(it) }
        trigger()
    }

@OptIn(ExperimentalWasmJsInterop::class)
//language=js
private fun loseContext(canvas: HTMLCanvasElement): Unit = js(
    """(function() {
    canvas.__skikoLoseContext = canvas.getContext('webgl2').getExtension('WEBGL_lose_context');
    canvas.__skikoLoseContext.loseContext();
})()"""
)

/** Restores from a later task: browsers refuse a restore requested while the lost event is still dispatching. */
@OptIn(ExperimentalWasmJsInterop::class)
private fun restoreContext(canvas: HTMLCanvasElement): Unit =
    js("window.setTimeout(function() { canvas.__skikoLoseContext.restoreContext(); }, 0)")

/**
 * Creates a canvas (with the WebGL spy installed) and guarantees cleanup: a leaked
 * canvas keeps its WebGL context alive, and browsers drop the oldest context once the
 * per-page limit (~16) is reached, which would break unrelated tests.
 */
private suspend fun withCanvas(
    width: Int,
    height: Int,
    block: suspend (HTMLCanvasElement) -> Unit
) {
    val canvas = document.createElement("canvas") as HTMLCanvasElement
    canvas.width = width
    canvas.height = height
    document.body!!.appendChild(canvas)

    installWebGlSpy(canvas)
    try {
        block(canvas)
    } finally {
        canvas.remove()
    }
}

private suspend fun withLayer(
    width: Int,
    height: Int,
    block: suspend (HTMLCanvasElement, SkiaLayer) -> Unit
) = withCanvas(width, height) { canvas ->
    val layer = SkiaLayer()
    try {
        block(canvas, layer)
    } finally {
        layer.detach()
    }
}

/**
 * A delegate that fills the surface and probes the pixel at the far corner of the
 * requested size. The probe fails (or reads an unexpected color) if the Skia surface is
 * smaller than [SkiaLayer]'s reported size - which is what happens if `resize` updates
 * the dimensions without recreating the render target and surface.
 */
private class TestRenderDelegate(private val fillColor: Int) : SkikoRenderDelegate {
    var renders = 0
        private set
    var lastWidth = -1
        private set
    var lastHeight = -1
        private set
    var cornerReadSucceeded = false
        private set
    var cornerColor = 0
        private set

    override fun onRender(canvas: Canvas, width: Int, height: Int, nanoTime: Long) {
        renders++
        lastWidth = width
        lastHeight = height
        canvas.clear(fillColor)

        // Draw actual geometry: `clear` alone is a glClear and never binds a shader program.
        val paint = Paint()
        paint.color = fillColor
        canvas.drawCircle(
            width / 2f,
            height / 2f,
            maxOf(width, height).toFloat(),
            paint
        )
        paint.close()

        val pixel = Bitmap()
        pixel.allocN32Pixels(1, 1)
        cornerReadSucceeded = canvas.readPixels(pixel, width - 1, height - 1)
        cornerColor = if (cornerReadSucceeded) pixel.getColor(0, 0) else 0
        pixel.close()
    }

    fun assertRendered(expectedWidth: Int, expectedHeight: Int, expectedColor: Int, message: String) {
        assertEquals(expectedWidth, lastWidth, "$message: reported width")
        assertEquals(expectedHeight, lastHeight, "$message: reported height")
        assertTrue(
            cornerReadSucceeded,
            "$message: surface must contain the pixel at (${expectedWidth - 1}, ${expectedHeight - 1}); " +
                    "a failed read means the surface is still the old size"
        )
        assertEquals(
            expectedColor, cornerColor,
            "$message: unexpected color at the far corner of the surface"
        )
    }

    fun resetAsserts() {
        lastWidth = -1
        lastHeight = -1
        cornerReadSucceeded = false
        cornerColor = 0
    }
}

private suspend fun SkiaLayer.requestAndAwaitRender() {
    needRender()
    awaitAnimationFrame()
}