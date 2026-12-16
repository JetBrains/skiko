package org.jetbrains.skiko.benchmarks.cases.text

import org.jetbrains.skia.Font
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Point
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
 * Tests SIMD pipeline setup/teardown overhead when blitting fragmented 3-8 glyph spans.
 * Simulates UI labels/buttons scattered across the canvas.
 * Blob positions are fixed across runs to avoid profiling transform recomputation.
 */
val textSmallLabelsBenchmark = BenchmarkCase("text_small_labels",
    tearDown = { inputs.close() },
) {
    runTextSmallLabels(RasterBenchmarkSurfaceProvider, inputs.get())
}

val textSmallLabelsGpuBenchmark = BenchmarkCase("text_small_labels_gpu",
    isSupported = { GpuBenchmarkSurfaceProvider.isSupported() },
    tearDown = {
        inputs.close()
        GpuBenchmarkSurfaceProvider.close()
    },
) {
    runTextSmallLabels(GpuBenchmarkSurfaceProvider.get()!!, inputs.get())
}

private class TextSmallLabelsInputs(
    val font: Font,
    val labels: List<TextBlob>,
    val labelPositions: List<Point>,
)

private val inputs = BenchmarkFixture(
    create = {
        val font = BenchmarkFonts.font(14f)
        // 200 short text blobs (3-8 printable ASCII glyphs each)
        val labels = (0 until 200).map { i ->
            val glyphCount = 3 + (i % 6) // 3 to 8 glyphs
            val text = CharArray(glyphCount) { ((it + i * 7) % 58 + 33).toChar() }.concatToString()
            val glyphs = font.getStringGlyphs(text)
            val positions = Array(glyphs.size) { idx ->
                Point(idx * 9f, 0f)
            }
            requireNotNull(TextBlob.makeFromPos(glyphs, positions, font))
        }

        // Fixed positions for each label (deterministic, no per-frame recomputation)
        val labelPositions = (0 until labels.size).map { i ->
            val x = ((i * 97) % 980 + 10).toFloat()
            val y = ((i * 53) % 980 + 14).toFloat()
            Point(x, y)
        }
        TextSmallLabelsInputs(font, labels, labelPositions)
    },
    release = {
        it.labels.forEach(TextBlob::close)
        it.font.close()
    },
)

private fun runTextSmallLabels(surfaceProvider: BenchmarkSurfaceProvider, inputs: TextSmallLabelsInputs): Long {
    val labels = inputs.labels
    val labelPositions = inputs.labelPositions
    return surfaceProvider.withSurface(1024, 1024) { surface ->
        Paint().use { paint ->
            val canvas = surface.canvas
            paint.color = 0xFF202124.toInt()
            paint.isAntiAlias = true
            var checksum = 0L

            repeat(80) { frame ->
                canvas.clear(0xFFFFFFFF.toInt())
                labels.forEachIndexed { index, blob ->
                    val pos = labelPositions[index]
                    canvas.drawTextBlob(blob, pos.x, pos.y, paint)
                    checksum += blob.bounds.width.roundToLong() + index
                }
            }
            surface.flushAndSubmit()
            checksum
        }
    }
}
