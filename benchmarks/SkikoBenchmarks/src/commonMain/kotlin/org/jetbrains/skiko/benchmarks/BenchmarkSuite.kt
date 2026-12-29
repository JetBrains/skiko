package org.jetbrains.skiko.benchmarks

import org.jetbrains.skiko.benchmarks.cases.drawing.clipTransformDrawBenchmark
import org.jetbrains.skiko.benchmarks.cases.drawing.clipTransformDrawGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.drawing.rectGridDrawBenchmark
import org.jetbrains.skiko.benchmarks.cases.drawing.rectGridDrawGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.image.imageScaleDrawBenchmark
import org.jetbrains.skiko.benchmarks.cases.image.imageScaleDrawGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.image.imageSnapshotEncodeBenchmark
import org.jetbrains.skiko.benchmarks.cases.image.imageSnapshotEncodeGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.path.pathBooleanOpsBenchmark
import org.jetbrains.skiko.benchmarks.cases.path.pathParseAndDrawBenchmark
import org.jetbrains.skiko.benchmarks.cases.path.pathParseAndDrawGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.readback.surfaceReadPixelsBenchmark
import org.jetbrains.skiko.benchmarks.cases.readback.surfaceReadPixelsGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.surface.surfaceAllocationBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textBlobDrawBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textBlobDrawGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.alphaCompositingBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.alphaCompositingGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.antiAliasedCirclesBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.antiAliasedCirclesGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.bulkTextRenderingBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.bulkTextRenderingGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.colorMatrixFilterBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.colorMatrixFilterGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.colorSpaceConversionBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.complexPathRenderingBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.complexPathRenderingGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.gradientFillBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.gradientFillGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.imageDecodePngBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.imageDecodeJpegBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.imageTransformDrawBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.imageTransformDrawGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.premultiplyReadbackBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaRoundedRectsBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaRoundedRectsGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaLargeCirclesBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaLargeCirclesGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaOvalsBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaOvalsGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaLinesBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.aaLinesGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.noAACirclesBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.noAACirclesGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.mixedShapesAABenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.mixedShapesAAGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.blendModesBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.blendModesGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.subpixelTransformBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.subpixelTransformGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.uiDashboardSimulationBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.uiDashboardSimulationGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.uiListScrollSimulationBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.uiListScrollSimulationGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.svgIconGridBenchmark
import org.jetbrains.skiko.benchmarks.cases.simd.svgIconGridGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textParagraphLayoutBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textParagraphLayoutGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textMixedScriptsBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textMixedScriptsGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textSmallLabelsBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textSmallLabelsGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textLargeFontBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textLargeFontGpuBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textEmojiRenderingBenchmark
import org.jetbrains.skiko.benchmarks.cases.text.textEmojiRenderingGpuBenchmark
import kotlin.math.roundToLong
import kotlin.time.TimeSource

data class BenchmarkReport(
    val platform: String,
    val versionInfo: String?,
    val results: List<BenchmarkResult>,
) {
    fun toJson(): String = buildString {
        append("{\n")
        append("  \"platform\": \"").append(platform.escapeJson()).append("\",\n")
        versionInfo?.let {
            append("  \"versionInfo\": \"").append(it.escapeJson()).append("\",\n")
        }
        append("  \"results\": [\n")
        results.forEachIndexed { index, result ->
            append(result.toJson("    "))
            if (index != results.lastIndex) append(",")
            append("\n")
        }
        append("  ]\n")
        append("}")
    }

    fun prettyPrint() {
        println()
        println("=== Skiko Benchmark Results ===")
        println("Platform: $platform")
        versionInfo?.let { println("Version: $it") }
        println("Benchmark                         | mode            | avg ms   | min ms   | max ms   | checksum")
        println("-".repeat(104))
        results.forEach { result ->
            println(
                "${result.name.padEnd(33)} | " +
                        "${result.mode.argumentName.padEnd(15)} | " +
                        "${result.averageMillis.formatMillis().padStart(8)} | " +
                        "${result.minMillis.formatMillis().padStart(8)} | " +
                        "${result.maxMillis.formatMillis().padStart(8)} | " +
                        result.checksum
            )
        }
        println()
    }
}

data class BenchmarkResult(
    val name: String,
    val mode: BenchmarkMode,
    val warmups: Int,
    val iterations: Int,
    val averageMillis: Double,
    val medianMillis: Double,
    val minMillis: Double,
    val maxMillis: Double,
    val checksum: Long,
) {
    fun toJson(indent: String): String = buildString {
        append(indent).append("{\n")
        append(indent).append("  \"name\": \"").append(name.escapeJson()).append("\",\n")
        append(indent).append("  \"mode\": \"").append(mode.argumentName).append("\",\n")
        append(indent).append("  \"warmups\": ").append(warmups).append(",\n")
        append(indent).append("  \"iterations\": ").append(iterations).append(",\n")
        append(indent).append("  \"averageMillis\": ").append(averageMillis.formatMillis()).append(",\n")
        append(indent).append("  \"medianMillis\": ").append(medianMillis.formatMillis()).append(",\n")
        append(indent).append("  \"minMillis\": ").append(minMillis.formatMillis()).append(",\n")
        append(indent).append("  \"maxMillis\": ").append(maxMillis.formatMillis()).append(",\n")
        append(indent).append("  \"checksum\": ").append(checksum).append("\n")
        append(indent).append("}")
    }

    fun toReportJson(platform: String, versionInfo: String?): String =
        BenchmarkReport(platform, versionInfo, listOf(this)).toJson()
}

class BenchmarkCase(
    val name: String,
    val warmups: Int = 5,
    val iterations: Int = 25,
    val isSupported: () -> Boolean = { true },
    val tearDown: () -> Unit = {},
    val operation: () -> Long,
)

object SkikoBenchmarkSuite {
    fun benchmarkNames(): List<String> = cases.map { it.name }

    fun supportedBenchmarkNames(config: BenchmarkConfig = BenchmarkConfig()): List<String> =
        selectCases(config).map { it.name }

    fun run(
        platform: String,
        config: BenchmarkConfig = BenchmarkConfig(),
    ): BenchmarkReport {
        val selectedCases = selectCases(config)

        return BenchmarkReport(
            platform = platform,
            versionInfo = config.versionInfo,
            results = selectedCases.flatMap { case ->
                try {
                    config.modes.sortedBy { it.executionOrder }.map { mode ->
                        case.run(mode, config)
                    }
                } finally {
                    case.tearDown()
                }
            }
        )
    }

    private fun selectCases(config: BenchmarkConfig): List<BenchmarkCase> {
        val requestedCases = if (config.benchmarks.isNullOrEmpty()) {
            cases
        } else {
            val normalized = config.benchmarks.map { it.lowercase() }.toSet()
            cases.filter { it.name.lowercase() in normalized }
        }

        require(requestedCases.isNotEmpty()) {
            "No Skiko benchmarks matched ${config.benchmarks.orEmpty().joinToString(",")}" 
        }

        val selectedCases = requestedCases.filter { it.isSupported() }
        require(selectedCases.isNotEmpty()) {
            "Requested Skiko benchmarks are not supported on this platform: " +
                    requestedCases.joinToString(", ") { it.name }
        }

        return selectedCases
    }

    private val cases = listOf(
        surfaceAllocationBenchmark,
        rectGridDrawBenchmark,
        rectGridDrawGpuBenchmark,
        pathParseAndDrawBenchmark,
        pathParseAndDrawGpuBenchmark,
        imageSnapshotEncodeBenchmark,
        imageSnapshotEncodeGpuBenchmark,
        imageScaleDrawBenchmark,
        imageScaleDrawGpuBenchmark,
        clipTransformDrawBenchmark,
        clipTransformDrawGpuBenchmark,
        pathBooleanOpsBenchmark,
        surfaceReadPixelsBenchmark,
        surfaceReadPixelsGpuBenchmark,
        textBlobDrawBenchmark,
        textBlobDrawGpuBenchmark,
        alphaCompositingBenchmark,
        alphaCompositingGpuBenchmark,
        colorMatrixFilterBenchmark,
        colorMatrixFilterGpuBenchmark,
        gradientFillBenchmark,
        gradientFillGpuBenchmark,
        complexPathRenderingBenchmark,
        complexPathRenderingGpuBenchmark,
        antiAliasedCirclesBenchmark,
        antiAliasedCirclesGpuBenchmark,
        bulkTextRenderingBenchmark,
        bulkTextRenderingGpuBenchmark,
        imageTransformDrawBenchmark,
        imageTransformDrawGpuBenchmark,
        colorSpaceConversionBenchmark,
        premultiplyReadbackBenchmark,
        imageDecodePngBenchmark,
        imageDecodeJpegBenchmark,
        // Text rendering validation (SIMD glyph mask blitting)
        textParagraphLayoutBenchmark,
        textParagraphLayoutGpuBenchmark,
        textMixedScriptsBenchmark,
        textMixedScriptsGpuBenchmark,
        textSmallLabelsBenchmark,
        textSmallLabelsGpuBenchmark,
        textLargeFontBenchmark,
        textLargeFontGpuBenchmark,
        textEmojiRenderingBenchmark,
        textEmojiRenderingGpuBenchmark,
        // AA regression diagnostics
        aaRoundedRectsBenchmark,
        aaRoundedRectsGpuBenchmark,
        aaLargeCirclesBenchmark,
        aaLargeCirclesGpuBenchmark,
        aaOvalsBenchmark,
        aaOvalsGpuBenchmark,
        aaLinesBenchmark,
        aaLinesGpuBenchmark,
        noAACirclesBenchmark,
        noAACirclesGpuBenchmark,
        mixedShapesAABenchmark,
        mixedShapesAAGpuBenchmark,
        // Critical gaps: blend modes & transform variations
        blendModesBenchmark,
        blendModesGpuBenchmark,
        subpixelTransformBenchmark,
        subpixelTransformGpuBenchmark,
        // Real-world composite scenarios
        uiDashboardSimulationBenchmark,
        uiDashboardSimulationGpuBenchmark,
        uiListScrollSimulationBenchmark,
        uiListScrollSimulationGpuBenchmark,
        svgIconGridBenchmark,
        svgIconGridGpuBenchmark,
    )

    private fun BenchmarkCase.run(mode: BenchmarkMode, config: BenchmarkConfig): BenchmarkResult =
        when (mode) {
            BenchmarkMode.SIMPLE -> runRepeated(BenchmarkMode.SIMPLE, config)
            BenchmarkMode.STARTUP -> runStartup()
        }

    private fun BenchmarkCase.runRepeated(mode: BenchmarkMode, config: BenchmarkConfig): BenchmarkResult {
        val warmups = config.warmupsOverride ?: warmups
        val iterations = config.iterationsOverride ?: iterations

        repeat(warmups) { operation() }

        var checksum = 0L
        val samples = DoubleArray(iterations)
        repeat(iterations) { index ->
            val mark = TimeSource.Monotonic.markNow()
            checksum += operation()
            samples[index] = mark.elapsedNow().inWholeNanoseconds / 1_000_000.0
        }

        return BenchmarkResult(
            name = modeName(mode),
            mode = mode,
            warmups = warmups,
            iterations = iterations,
            averageMillis = samples.average(),
            medianMillis = samples.median(),
            minMillis = samples.minOrNull() ?: 0.0,
            maxMillis = samples.maxOrNull() ?: 0.0,
            checksum = checksum,
        )
    }

    private fun BenchmarkCase.runStartup(): BenchmarkResult {
        val mark = TimeSource.Monotonic.markNow()
        val checksum = operation()
        val elapsedMillis = mark.elapsedNow().inWholeNanoseconds / 1_000_000.0

        return BenchmarkResult(
            name = modeName(BenchmarkMode.STARTUP),
            mode = BenchmarkMode.STARTUP,
            warmups = 0,
            iterations = 1,
            averageMillis = elapsedMillis,
            medianMillis = elapsedMillis,
            minMillis = elapsedMillis,
            maxMillis = elapsedMillis,
            checksum = checksum,
        )
    }

    private fun BenchmarkCase.modeName(mode: BenchmarkMode): String =
        mode.resultSuffix?.let { "${name}_$it" } ?: name
}

private val BenchmarkMode.executionOrder: Int
    get() = when (this) {
        BenchmarkMode.STARTUP -> 0
        BenchmarkMode.SIMPLE -> 1
    }

private fun DoubleArray.median(): Double {
    require(isNotEmpty()) { "Cannot calculate median of an empty array" }

    val sorted = sortedArray()
    val middle = sorted.size / 2

    return if (sorted.size % 2 == 0) {
        (sorted[middle - 1] + sorted[middle]) / 2
    } else {
        sorted[middle]
    }
}

private fun String.escapeJson(): String =
    replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

private fun Double.formatMillis(): String =
    (this * 1000.0).roundToLong().let { rounded ->
        val whole = rounded / 1000
        val fraction = (rounded % 1000).toString().padStart(3, '0')
        "$whole.$fraction"
    }
