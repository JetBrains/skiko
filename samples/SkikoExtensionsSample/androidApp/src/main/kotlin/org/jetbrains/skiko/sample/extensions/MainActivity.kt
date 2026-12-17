package org.jetbrains.skiko.sample.extensions

import android.app.Activity
import android.os.Bundle
import android.widget.FrameLayout
import org.jetbrains.skiko.SkiaLayer
import org.jetbrains.skiko.SkiaLayerRenderDelegate

class MainActivity : Activity() {
    private val layer = SkiaLayer()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val player = loadSkottieAnimationPlayer()
        layer.renderDelegate = SkiaLayerRenderDelegate(layer) { canvas, width, height, _ ->
            player.render(canvas, width, height)
        }
        val container = FrameLayout(this)
        setContentView(container)
        layer.attachTo(container)
    }

    override fun onDestroy() {
        layer.detach()
        super.onDestroy()
    }
}
