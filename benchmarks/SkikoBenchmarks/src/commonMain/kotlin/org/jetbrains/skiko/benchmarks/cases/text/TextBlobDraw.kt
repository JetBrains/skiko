package org.jetbrains.skiko.benchmarks.cases.text

/**
 * Draws a single pre-built text blob with positioned glyphs.
 * Measures baseline glyph mask blitting performance.
 */

import org.jetbrains.skia.Font
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Point
import org.jetbrains.skia.TextBlob
import org.jetbrains.skia.gpu.ganesh.flushAndSubmit
import org.jetbrains.skia.impl.use
import org.jetbrains.skiko.benchmarks.BenchmarkFixture
import org.jetbrains.skiko.benchmarks.BenchmarkFonts
import org.jetbrains.skiko.benchmarks.BenchmarkSurfaceProvider
import org.jetbrains.skiko.benchmarks.BenchmarkCase
import org.jetbrains.skiko.benchmarks.GpuBenchmarkSurfaceProvider
import org.jetbrains.skiko.benchmarks.RasterBenchmarkSurfaceProvider
import kotlin.math.roundToLong

private class TextBlobDrawInputs(val font: Font, val blob: TextBlob)

private val inputs = BenchmarkFixture(
    create = {
        val font = BenchmarkFonts.font(18f)
        // Printable ASCII '!'..'Z' laid out in a 24x4 grid.
        val text = CharArray(96) { ((it % 58) + 33).toChar() }.concatToString()
        val glyphs = font.getStringGlyphs(text)
        val positions = Array(glyphs.size) { index ->
            Point((index % 24) * 20f, (index / 24) * 26f)
        }
        TextBlobDrawInputs(font, requireNotNull(TextBlob.makeFromPos(glyphs, positions, font)))
    },
    release = {
        it.blob.close()
        it.font.close()
    },
)

val textBlobDrawBenchmark = BenchmarkCase("text_blob_draw",
    tearDown = { inputs.close() },
) {
    runTextBlobDraw(RasterBenchmarkSurfaceProvider, inputs.get())
}

val textBlobDrawGpuBenchmark = BenchmarkCase("text_blob_draw_gpu",
    isSupported = { GpuBenchmarkSurfaceProvider.isSupported() },
    tearDown = {
        inputs.close()
        GpuBenchmarkSurfaceProvider.close()
    },
) {
    runTextBlobDraw(GpuBenchmarkSurfaceProvider.get()!!, inputs.get())
}

private fun runTextBlobDraw(surfaceProvider: BenchmarkSurfaceProvider, inputs: TextBlobDrawInputs): Long {
    val textBlob = inputs.blob
    return surfaceProvider.withSurface(512, 256) { surface ->
        Paint().use { paint ->
            val canvas = surface.canvas
            canvas.clear(0xFFFFFFFF.toInt())
            paint.color = 0xFF202124.toInt()
            var checksum = 0L
            repeat(220) { index ->
                canvas.drawTextBlob(textBlob, (index % 9) * 3f, 24f + (index % 7), paint)
                checksum += textBlob.bounds.width.roundToLong() + index
            }
            surface.flushAndSubmit()
            checksum
        }
    }
}
