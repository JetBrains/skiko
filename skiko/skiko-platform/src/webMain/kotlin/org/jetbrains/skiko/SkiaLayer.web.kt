package org.jetbrains.skiko

import kotlinx.browser.window
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.PixelGeometry
import org.jetbrains.skiko.wasm.EmscriptenWebGLContextAttributes
import org.jetbrains.skiko.wasm.createWebGLContext
import org.khronos.webgl.WebGLRenderingContext
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.events.Event
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsNumber
import kotlin.js.toInt
import kotlin.js.unsafeCast

/**
 * Provides a way to render the content and to receive the input events.
 * Rendering and events processing should be implemented in [renderDelegate].
 *
 * SkikoLayer needs to be initialized with [HTMLCanvasElement] instance
 * using [attachTo] method.
 */
actual open class SkiaLayer {

    companion object {
        /**
         * @param emscriptenWebGLContextAttributes - the preferred attributes. It's not guaranteed that the browser will respect them.
         * https://github.com/emscripten-core/emscripten/blob/main/system/include/emscripten/html5_webgl.h#L31
         */
        @InternalSkikoApi
        fun makeWithContextAttributes(emscriptenWebGLContextAttributes: EmscriptenWebGLContextAttributes): SkiaLayer {
            return SkiaLayer().apply {
                requestEmscriptenWebGLContextAttributes = emscriptenWebGLContextAttributes
            }
        }
    }

    internal var state: CanvasRenderer? = null

    internal var requestEmscriptenWebGLContextAttributes: EmscriptenWebGLContextAttributes? = null

    /**
     * [GraphicsApi.WEBGL] is the only supported renderApi for k/js (browser).
     */
    actual var renderApi: GraphicsApi = GraphicsApi.WEBGL

    /**
     * See https://developer.mozilla.org/en-US/docs/Web/API/Window/devicePixelRatio
     */
    actual val contentScale: Float
        get() = window.devicePixelRatio.toFloat()

    /**
     * Fullscreen is not supported
     */
    actual var fullscreen: Boolean
        get() = false
        set(value) {
            if (value) throw Exception("Fullscreen is not supported!")
        }

    /**
     * Schedules a drawFrame to the appropriate moment.
     */
    actual fun needRender(throttledToVsync: Boolean) {
        state?.needRedraw()
    }

    @Deprecated(
        message = "Use needRender() instead",
        replaceWith = ReplaceWith("needRender()")
    )
    actual fun needRedraw() = needRender()

    /**
     * An implementation of [SkikoRenderDelegate] with content rendering and
     * event processing logic.
     */
    actual var renderDelegate: SkikoRenderDelegate? = null

    /**
     * @param container - should be an instance of [HTMLCanvasElement]
     */
    actual fun attachTo(container: Any) {
        attachTo(container as HTMLCanvasElement)
    }

    actual fun detach() {
        removeContextLossListeners?.invoke()
        removeContextLossListeners = null
        state?.dispose()
        state = null
        htmlCanvas = null
    }

    /**
     * Recreates the drawing surface to match the current size of the attached canvas
     * element. Call this after changing the canvas element's `width`/`height` attributes.
     */
    fun resize(width: Int, height: Int) {
        checkNotNull(state) { "SkiaLayer is not attached to a canvas" }.resize(width, height)
    }

    actual val component: Any?
        get() = this.htmlCanvas

    private var htmlCanvas: HTMLCanvasElement? = null

    private var removeContextLossListeners: (() -> Unit)? = null

    /**
     * Initializes the [CanvasRenderer] and events listeners.
     * Delegates rendering and events processing to [renderDelegate].
     */
    @OptIn(ExperimentalWasmJsInterop::class)
    private fun attachTo(htmlCanvas: HTMLCanvasElement) {
        if (this.htmlCanvas === htmlCanvas && state != null) {
            // Re-attaching to the same canvas: reuse the WebGL context and DirectContext.
            // Creating a second DirectContext over the same WebGLRenderingContext corrupts
            // both contexts' GL state caches once either of them is destroyed (CMP-8615).
            state!!.resize(htmlCanvas.width, htmlCanvas.height)
            return
        }
        detach()
        this.htmlCanvas = htmlCanvas

        val contextPointer = createWebGLContext(htmlCanvas, requestEmscriptenWebGLContextAttributes)
        GL.makeContextCurrent(contextPointer)

        // Get the actual sampling in the current webgl context and pass it to Skia.
        // This value affects the Skia's antialiasing strategy choice.
        val sampleCount: Int =
            currentGLContext(GL)?.getParameter(WebGLRenderingContext.SAMPLES)?.unsafeCast<JsNumber>()?.toInt() ?: 0

        val renderer = object : CanvasRenderer(
            contextPointer = contextPointer,
            width = htmlCanvas.width,
            height = htmlCanvas.height,
            requestedSampleCount = sampleCount
        ) {
            override fun drawFrame(currentTimestamp: Double) {
                // currentTimestamp is in milliseconds.
                val currentNanos = currentTimestamp * 1_000_000
                renderDelegate?.onRender(canvas!!, width, height, currentNanos.toLong())
            }
        }
        state = renderer
        removeContextLossListeners = listenForContextLoss(htmlCanvas, renderer)
    }

    /**
     * Keeps [renderer] working across WebGL context losses of [canvas].
     *
     * @return removes the listeners
     */
    private fun listenForContextLoss(canvas: HTMLCanvasElement, renderer: CanvasRenderer): () -> Unit {
        val onLost: (Event) -> Unit = { event ->
            // The browser only restores the context if the default is prevented.
            event.preventDefault()
            renderer.onContextLost()
        }
        val onRestored: (Event) -> Unit = {
            renderer.onContextRestored { createWebGLContext(canvas, requestEmscriptenWebGLContextAttributes) }
        }
        canvas.addEventListener("webglcontextlost", onLost)
        canvas.addEventListener("webglcontextrestored", onRestored)
        return {
            canvas.removeEventListener("webglcontextlost", onLost)
            canvas.removeEventListener("webglcontextrestored", onRestored)
        }
    }

    internal actual fun draw(canvas: Canvas) {
        canvas.clear(Color.WHITE)
        renderDelegate?.onRender(canvas, state!!.width, state!!.height, currentNanoTime())
    }

    actual val pixelGeometry: PixelGeometry
        get() = PixelGeometry.UNKNOWN
}