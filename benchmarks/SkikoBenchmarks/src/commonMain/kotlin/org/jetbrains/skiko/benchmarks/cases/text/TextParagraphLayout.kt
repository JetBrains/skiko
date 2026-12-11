package org.jetbrains.skiko.benchmarks.cases.text

import org.jetbrains.skiko.benchmarks.BenchmarkCase
import org.jetbrains.skiko.benchmarks.GpuBenchmarkSurfaceProvider
import org.jetbrains.skiko.benchmarks.RasterBenchmarkSurfaceProvider

/**
 * Measures isolated text blitting performance by pre-laying out a multi-line paragraph
 * and benchmarking only the paint (rasterization + blit) phase.
 * Separates HarfBuzz shaping cost from SIMD-accelerated glyph mask blitting.
 *
 * The paragraph is built and laid out once per case (on the first operation) and released in tearDown.
 */
val textParagraphLayoutBenchmark = BenchmarkCase("text_paragraph_layout",
    tearDown = { inputs.close() },
) {
    paintParagraphFrames(RasterBenchmarkSurfaceProvider, inputs.get().paragraph, frames = 60)
}

val textParagraphLayoutGpuBenchmark = BenchmarkCase("text_paragraph_layout_gpu",
    isSupported = { GpuBenchmarkSurfaceProvider.isSupported() },
    tearDown = {
        inputs.close()
        GpuBenchmarkSurfaceProvider.close()
    },
) {
    paintParagraphFrames(GpuBenchmarkSurfaceProvider.get()!!, inputs.get().paragraph, frames = 60)
}

private val inputs = laidOutParagraphFixture(width = 1024f) {
    buildString {
        repeat(20) {
            append("Lorem ipsum dolor sit amet, consectetur adipiscing elit. ")
            append("Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua. ")
        }
    }
}
