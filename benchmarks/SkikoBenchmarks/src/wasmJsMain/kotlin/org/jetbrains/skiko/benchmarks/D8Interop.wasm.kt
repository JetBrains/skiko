package org.jetbrains.skiko.benchmarks

import kotlin.js.ExperimentalJsExport
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsExport

internal actual val isD8Runtime: Boolean = isD8Shell()

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => typeof d8 !== 'undefined'")
private external fun isD8Shell(): Boolean

@OptIn(ExperimentalJsExport::class)
@JsExport
fun discoverD8BenchmarkCases(serializedArguments: String): String = try {
    SkikoBenchmarkSuite.supportedBenchmarkNames(
        BenchmarkConfig.fromArgs(parseD8Arguments(serializedArguments))
    ).joinToString("\n")
} catch (error: IllegalArgumentException) {
    "BENCHMARK_ERROR:${error.message ?: "Invalid benchmark selection"}"
}

@OptIn(ExperimentalJsExport::class)
@JsExport
fun runD8Benchmark(serializedArguments: String) {
    val config = BenchmarkConfig.fromArgs(parseD8Arguments(serializedArguments))
    val report = SkikoBenchmarkSuite.run(platform = "wasmd8", config = config)
    report.results.forEach { result ->
        val json = result.toReportJson(platform = "wasmd8", versionInfo = config.versionInfo)
        println("BENCHMARK_REPORT:${json.replace("\n", "")}")
    }
}

private fun parseD8Arguments(serializedArguments: String): List<String> =
    if (serializedArguments.isEmpty()) emptyList() else serializedArguments.split('\u0000')