package org.jetbrains.skiko.benchmarks.cases.simd

import org.jetbrains.skia.Font
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Path
import org.jetbrains.skia.RRect
import org.jetbrains.skia.TextBlob
import org.jetbrains.skia.gpu.ganesh.flushAndSubmit
import org.jetbrains.skia.impl.use
import org.jetbrains.skiko.benchmarks.BenchmarkCase
import org.jetbrains.skiko.benchmarks.BenchmarkFixture
import org.jetbrains.skiko.benchmarks.BenchmarkFonts
import org.jetbrains.skiko.benchmarks.BenchmarkSurfaceProvider
import org.jetbrains.skiko.benchmarks.GpuBenchmarkSurfaceProvider
import org.jetbrains.skiko.benchmarks.RasterBenchmarkSurfaceProvider
import kotlin.math.roundToLong

/**
 * Renders 30 list items (rect background + text + small icon path), shifting positions
 * each frame to simulate scrolling. Tests combined text + shape + compositing path
 * that dominates mobile/web UIs.
 */
val uiListScrollSimulationBenchmark = BenchmarkCase("ui_list_scroll_simulation",
    tearDown = { inputs.close() },
) {
    runUIListScroll(RasterBenchmarkSurfaceProvider, inputs.get())
}

val uiListScrollSimulationGpuBenchmark = BenchmarkCase("ui_list_scroll_simulation_gpu",
    isSupported = { GpuBenchmarkSurfaceProvider.isSupported() },
    tearDown = {
        inputs.close()
        GpuBenchmarkSurfaceProvider.close()
    },
) {
    runUIListScroll(GpuBenchmarkSurfaceProvider.get()!!, inputs.get())
}

private class UIListScrollInputs(val font: Font, val itemLabels: List<TextBlob>, val iconPath: Path)

private val inputs = BenchmarkFixture(
    create = {
        val font = BenchmarkFonts.font(14f)
        // Pre-build text blobs for list items
        val itemLabels = (0 until 30).map { i ->
            BenchmarkFonts.textBlob("List item #${i + 1} - Description text here", font, 0f, 0f, advance = 8f)
        }

        // Small icon path (chevron arrow)
        val iconPath = Path.makeFromSVGString("M4,2 L12,10 L4,18")
        UIListScrollInputs(font, itemLabels, iconPath)
    },
    release = {
        it.itemLabels.forEach(TextBlob::close)
        it.iconPath.close()
        it.font.close()
    },
)

private fun runUIListScroll(surfaceProvider: BenchmarkSurfaceProvider, inputs: UIListScrollInputs): Long {
    val itemLabels = inputs.itemLabels
    val iconPath = inputs.iconPath
    return surfaceProvider.withSurface(512, 1024) { surface ->
        Paint().use { bgPaint ->
            Paint().use { textPaint ->
                Paint().use { iconPaint ->
                    Paint().use { dividerPaint ->
                        val canvas = surface.canvas
                        var checksum = 0L
                        val itemHeight = 56f

                        textPaint.color = 0xFF212121.toInt()
                        textPaint.isAntiAlias = true
                        iconPaint.isAntiAlias = true
                        iconPaint.mode = PaintMode.STROKE
                        iconPaint.strokeWidth = 2f
                        iconPaint.color = 0xFF757575.toInt()
                        dividerPaint.color = 0xFFE0E0E0.toInt()

                        repeat(40) { frame ->
                            canvas.clear(0xFFFAFAFA.toInt())
                            val scrollOffset = (frame * 8f) % (30 * itemHeight)

                            for (i in 0 until 30) {
                                val y = i * itemHeight - scrollOffset
                                if (y < -itemHeight || y > 1024f) continue

                                // Item background
                                val bgAlpha = if (i % 2 == 0) 0xFFFFFFFF.toInt() else 0xFFF5F5F5.toInt()
                                bgPaint.color = bgAlpha
                                canvas.drawRRect(
                                    RRect.makeXYWH(0f, y, 512f, itemHeight, 0f),
                                    bgPaint
                                )

                                // Text label
                                val label = itemLabels[i]
                                canvas.drawTextBlob(label, 56f, y + 34f, textPaint)

                                // Icon (chevron)
                                canvas.save()
                                canvas.translate(480f, y + 19f)
                                canvas.drawPath(iconPath, iconPaint)
                                canvas.restore()

                                // Divider line
                                canvas.drawLine(56f, y + itemHeight - 1f, 512f, y + itemHeight - 1f, dividerPaint)

                                checksum += (y + i).toLong() + label.bounds.width.roundToLong()
                            }
                        }
                        surface.flushAndSubmit()
                        checksum
                    }
                }
            }
        }
    }
}
