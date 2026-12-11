package org.jetbrains.skiko.benchmarks.cases.simd

/**
 * Reads pixels from an sRGB surface into a Display P3 bitmap repeatedly.
 * Exercises SIMD-accelerated gamma curve and color space transform in SkOpts::color_xform.
 */

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import org.jetbrains.skiko.benchmarks.BenchmarkCase
import org.jetbrains.skiko.benchmarks.BenchmarkFixture

val colorSpaceConversionBenchmark = BenchmarkCase("simd_color_space_conversion",
    tearDown = { inputs.close() },
) {
    runColorSpaceConversion(inputs.get())
}

private class ColorSpaceConversionInputs(val srcSurface: Surface, val bitmap: Bitmap)

// The source surface is drawn and the target bitmap allocated once per case; only readback is measured
private val inputs = BenchmarkFixture(
    create = { ColorSpaceConversionInputs(makeSourceSurface(), makeDisplayP3Bitmap()) },
    release = {
        it.bitmap.close()
        it.srcSurface.close()
    },
)

private fun makeSourceSurface(): Surface {
    // Create a source surface in sRGB
    val srcSurface = Surface.makeRasterN32Premul(512, 512)
    Paint().use { paint ->
        val canvas = srcSurface.canvas
        canvas.clear(0xFFFFFFFF.toInt())
        paint.mode = PaintMode.FILL
        // Fill with varied colors
        for (y in 0 until 512 step 4) {
            for (x in 0 until 512 step 4) {
                val r = (x * 251 + y * 127) and 0xFF
                val g = (x * 59 + y * 199) and 0xFF
                val b = (x * 173 + y * 83) and 0xFF
                paint.color = 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + 4).toFloat(), (y + 4).toFloat(), paint)
            }
        }
    }
    return srcSurface
}

private fun makeDisplayP3Bitmap(): Bitmap {
    val bitmap = Bitmap()
    // ColorSpace.displayP3 is a shared instance and must not be closed
    val targetInfo = ImageInfo(
        512, 512,
        ColorType.RGBA_8888,
        ColorAlphaType.PREMUL,
        ColorSpace.displayP3,
    )
    bitmap.allocPixels(targetInfo)
    return bitmap
}

private fun runColorSpaceConversion(inputs: ColorSpaceConversionInputs): Long {
    val srcSurface = inputs.srcSurface
    val bitmap = inputs.bitmap
    // Read pixels back with different color space (triggers sRGB <-> linear conversion)
    var checksum = 0L
    repeat(60) { index ->
        srcSurface.readPixels(bitmap, 0, 0)
        checksum += bitmap.rowBytes.toLong() + index
    }
    return checksum
}
