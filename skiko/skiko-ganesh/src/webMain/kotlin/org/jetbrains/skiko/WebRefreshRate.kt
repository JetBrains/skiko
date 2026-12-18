@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.jetbrains.skiko

import kotlin.js.JsAny
import kotlin.js.js

/** Measures worker rAF cadence while drawing to a DOM-backed OffscreenCanvas, not the panel's native rate. */
internal class WebRefreshRate(private val onChange: (Double) -> Unit) {
    private var subscription: JsAny? = null

    fun start() {
        if (subscription == null) subscription = subscribeRefreshRate(refreshRateState, onChange)
    }

    fun stop() {
        subscription?.let { unsubscribeRefreshRate(refreshRateState, it) }
        subscription = null
    }
}

private val refreshRateState: JsAny = js("({ listeners: new Set(), worker: null, url: null, canvas: null, fps: 0, visibility: null })")

// A Blob keeps the worker self-contained for both Kotlin/JS and Kotlin/Wasm consumers.
// Applications with CSP must allow worker-src blob:.
//language=JavaScript
private fun subscribeRefreshRate(state: JsAny, callback: (Double) -> Unit): JsAny = js("""(function() {
    state.listeners.add(callback);
    if (state.listeners.size === 1) {
        var fail = function(error) {
            if (state.worker) state.worker.terminate();
            if (state.url) URL.revokeObjectURL(state.url);
            if (state.visibility) document.removeEventListener('visibilitychange', state.visibility);
            if (state.canvas) state.canvas.remove();
            state.worker = null;
            state.url = null;
            state.canvas = null;
            state.visibility = null;
            state.fps = 0;
            state.listeners.forEach(function(listener) { listener(0); });
        };
        try {
            var canvas = document.createElement('canvas');
            canvas.width = 1;
            canvas.height = 1;
            canvas.setAttribute('aria-hidden', 'true');
            canvas.setAttribute('data-skiko-refresh-probe', '');
            canvas.style.cssText = 'position:fixed;left:0;bottom:0;width:1px;height:1px;opacity:0;pointer-events:none';
            state.canvas = canvas;
            (document.body || document.documentElement).appendChild(canvas);
            var offscreen = canvas.transferControlToOffscreen();
            var source = '(' + function() {
                var context = null;
                var running = false;
                var raf = null;
                var previous = null;
                var start = null;
                var intervals = [];
                var reported = 0;
                function frame(timestamp) {
                    if (!running) return;
                    context.clearRect(0, 0, 1, 1);
                    if (previous !== null && timestamp > previous) intervals.push(timestamp - previous);
                    previous = timestamp;
                    if (start === null) start = timestamp;
                    if (timestamp - start >= 500 && intervals.length) {
                        intervals.sort(function(a, b) { return a - b; });
                        var middle = Math.floor(intervals.length / 2);
                        var median = intervals.length % 2 ? intervals[middle] :
                            (intervals[middle - 1] + intervals[middle]) / 2;
                        var fps = Math.max(10, Math.round(1000 / median / 10) * 10);
                        if (fps !== reported) {
                            reported = fps;
                            self.postMessage({ fps: fps });
                        }
                        intervals = [];
                        start = timestamp;
                    }
                    raf = self.requestAnimationFrame(frame);
                }
                self.onmessage = function(event) {
                    if (event.data.canvas) {
                        try {
                            context = event.data.canvas.getContext('2d');
                            if (!context) throw new Error('OffscreenCanvas 2D context unavailable');
                        } catch (error) {
                            self.postMessage({ error: String(error) });
                            return;
                        }
                    }
                    running = event.data.visible;
                    if (raf !== null) self.cancelAnimationFrame(raf);
                    raf = null;
                    previous = null;
                    start = null;
                    intervals = [];
                    if (running) {
                        try {
                            raf = self.requestAnimationFrame(frame);
                        } catch (error) {
                            running = false;
                            self.postMessage({ error: String(error) });
                        }
                    }
                };
            }.toString() + ')()';
            state.url = URL.createObjectURL(new Blob([source], { type: 'text/javascript' }));
            var worker = new Worker(state.url);
            state.worker = worker;
            worker.onmessage = function(event) {
                if (state.worker !== worker) return;
                if (event.data.error) {
                    fail(event.data.error);
                    return;
                }
                var fps = event.data.fps;
                if (!Number.isFinite(fps) || fps <= 0 || state.fps === fps) return;
                state.fps = fps;
                state.listeners.forEach(function(listener) { listener(fps); });
            };
            worker.onerror = function(event) {
                if (state.worker === worker) fail(event.message);
            };
            state.visibility = function() { worker.postMessage({ visible: !document.hidden }); };
            document.addEventListener('visibilitychange', state.visibility);
            worker.postMessage({ canvas: offscreen, visible: !document.hidden }, [offscreen]);
        } catch (error) {
            fail(String(error));
        }
    }
    if (state.fps > 0) callback(state.fps);
    return callback;
})()""")

//language=JavaScript
private fun unsubscribeRefreshRate(state: JsAny, subscription: JsAny): Unit = js("""(function() {
    state.listeners.delete(subscription);
    if (state.listeners.size !== 0) return;
    if (state.worker) state.worker.terminate();
    if (state.url) URL.revokeObjectURL(state.url);
    if (state.visibility) document.removeEventListener('visibilitychange', state.visibility);
    if (state.canvas) state.canvas.remove();
    state.worker = null;
    state.url = null;
    state.canvas = null;
    state.visibility = null;
    state.fps = 0;
})()""")
