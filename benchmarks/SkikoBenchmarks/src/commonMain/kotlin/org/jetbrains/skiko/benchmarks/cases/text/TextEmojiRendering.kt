package org.jetbrains.skiko.benchmarks.cases.text

import org.jetbrains.skiko.benchmarks.BenchmarkCase
import org.jetbrains.skiko.benchmarks.GpuBenchmarkSurfaceProvider
import org.jetbrains.skiko.benchmarks.RasterBenchmarkSurfaceProvider

/**
 * Color emoji use pre-rendered RGBA bitmaps (CBDT/CBLC, sbix) bypassing A8 mask
 * expansion and exercising the SkRasterPipeline image blit stage.
 * Validates SIMD doesn't regress the bitmap glyph path.
 *
 * Latin text uses the bundled font; emoji fall back to the platform font manager.
 * On web the default font manager only provides Roboto, so emoji may render as
 * missing-glyph boxes there, and results are not comparable with desktop targets.
 */
val textEmojiRenderingBenchmark = BenchmarkCase("text_emoji_rendering",
    tearDown = { inputs.close() },
) {
    paintParagraphFrames(RasterBenchmarkSurfaceProvider, inputs.get().paragraph, frames = 40)
}

val textEmojiRenderingGpuBenchmark = BenchmarkCase("text_emoji_rendering_gpu",
    isSupported = { GpuBenchmarkSurfaceProvider.isSupported() },
    tearDown = {
        inputs.close()
        GpuBenchmarkSurfaceProvider.close()
    },
) {
    paintParagraphFrames(GpuBenchmarkSurfaceProvider.get()!!, inputs.get().paragraph, frames = 40)
}

// Built and laid out once per case (on the first operation), released in tearDown
private val inputs = laidOutParagraphFixture(width = 1024f) {
    // Mix of color emoji and regular text
    buildString {
        repeat(10) {
            append("\uD83D\uDE00\uD83D\uDE03\uD83D\uDE04\uD83D\uDE01\uD83D\uDE06") // 😀😃😄😁😆
            append(" Hello World ")
            append("\uD83C\uDF1F\uD83C\uDF1E\u2B50\uD83C\uDF19\u2600\uFE0F") // 🌟🌞⭐🌙☀️
            append(" Testing emoji rendering ")
            append("\uD83D\uDC4D\uD83D\uDC4E\uD83D\uDC4B\u270C\uFE0F\uD83E\uDD1E") // 👍👎👋✌️🤞
            append("\n")
        }
    }
}
