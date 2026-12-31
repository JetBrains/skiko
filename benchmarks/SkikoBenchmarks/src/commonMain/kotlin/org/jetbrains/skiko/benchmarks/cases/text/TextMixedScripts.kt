package org.jetbrains.skiko.benchmarks.cases.text

import org.jetbrains.skiko.benchmarks.BenchmarkCase
import org.jetbrains.skiko.benchmarks.GpuBenchmarkSurfaceProvider
import org.jetbrains.skiko.benchmarks.RasterBenchmarkSurfaceProvider

/**
 * Validates SIMD benefit across glyph complexities by rendering text mixing
 * Latin, CJK, and Arabic scripts. Pre-layouts text to isolate coverage mask
 * generation and blitting from HarfBuzz shaping overhead.
 *
 * Latin text uses the bundled font; CJK and Arabic fall back to the platform font manager.
 * On web the default font manager only provides Roboto, so CJK and Arabic glyphs may render as
 * missing-glyph boxes there, and results are not comparable with desktop targets.
 */
val textMixedScriptsBenchmark = BenchmarkCase("text_mixed_scripts",
    tearDown = { inputs.close() },
) {
    paintParagraphFrames(RasterBenchmarkSurfaceProvider, inputs.get().paragraph, frames = 40)
}

val textMixedScriptsGpuBenchmark = BenchmarkCase("text_mixed_scripts_gpu",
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
    // Mix of Latin, CJK (Chinese/Japanese), and Arabic scripts
    buildString {
        repeat(8) {
            append("The quick brown fox jumps over the lazy dog. ")
            append("\u4E16\u754C\u4F60\u597D\u3002\u6211\u4EEC\u6B63\u5728\u6D4B\u8BD5\u6587\u672C\u6E32\u67D3\u3002") // 世界你好。我们正在测试文本渲染。
            append("\u0645\u0631\u062D\u0628\u0627 \u0628\u0627\u0644\u0639\u0627\u0644\u0645. ") // مرحبا بالعالم
            append("Pack my box with five dozen liquor jugs. ")
            append("\u65E5\u672C\u8A9E\u306E\u30C6\u30AD\u30B9\u30C8\u3082\u542B\u307E\u308C\u3066\u3044\u307E\u3059\u3002") // 日本語のテキストも含まれています。
            append("\n")
        }
    }
}
