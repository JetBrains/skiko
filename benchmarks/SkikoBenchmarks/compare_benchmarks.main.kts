#!/usr/bin/env kotlin

@file:Import("benchmark_project.main.kts")

import java.io.File

/**
 * Usage:
 *   ./compare_benchmarks.main.kts version=<version>[,<version>] [runs=3]
 *     [benchmarks=<name1,name2>] [platform=<platform>[,<platform>]] [modes=simple|startup] [metric=average|median|min] [skipExisting=true]
 *
 * Compares benchmark targets, where a target is a (version, platform) pair.
 * The `platform`, `modes` and `metric` arguments are case-insensitive.
 * The compared targets are the product of the `version` and `platform` lists, each
 * taking one or two comma-separated values:
 *   - version=A platform=wasm compares A against the current checkout on wasm
 *   - version=A,B platform=wasm compares A against B on wasm (regression comparison)
 *   - version=X platform=js,wasm compares X on js against X on wasm (cross-target)
 *   - version=A,B platform=js,wasm compares all four combinations; the report
 *     contains a version comparison per platform and a platform comparison per version
 *
 * Runs of the targets are interleaved (run 1 of every target, then run 2 of every
 * target, ...) so machine drift cannot systematically bias one side.
 */

val projectDir = findBenchmarkProjectDir()
val CURRENT_CHECKOUT_VERSION_LABEL = "current"
val DEFAULT_PLATFORM = "wasm"
val NOTICEABLE_DIFF_PERCENT = 5.0
val SUPPORTED_PLATFORMS = setOf("wasm", "wasmd8", "js", "jvm", "macos")

val USAGE = """
    Usage: ./compare_benchmarks.main.kts version=<version>[,<version>] [runs=3]
      [benchmarks=<name1,name2>] [platform=<platform>[,<platform>]] [modes=simple|startup] [metric=average|median|min] [skipExisting=true]

    The platform, modes and metric arguments are case-insensitive.

    Targets (the compared targets are the product of the two lists):
      version    one or two Skiko versions, comma-separated
      platform   one or two platforms (wasm, wasmD8, js, jvm, macos), comma-separated

      version=A platform=wasm       A vs the current checkout, both on wasm
      version=A,B platform=wasm     A vs B, both on wasm (regression comparison)
      version=X platform=js,wasm    X on js vs X on wasm (cross-target comparison)
      version=A,B platform=js,wasm  all four combinations: the report shows a
                                    version comparison per platform and a platform
                                    comparison per version

    Modes (comma-separated; default: simple):
      simple     timed after warmups, so one-time setup such as fixture creation or
                 lazy GPU initialization is excluded; stable over many samples, best
                 for regression detection, but blind to first-use costs
      startup    first operation with no warmup, so one-time setup costs are included;
                 a single noisy sample, best for cold-start studies, and the only mode
                 that sees initialization regressions

    Metric (default: average; all metrics are identical for startup, a single sample per run):
      average    compare by averageMillis, the mean over a run's measured iterations;
                 reflects the total time actually spent, but a few slow iterations
                 (GC pause, browser hiccup) can inflate it
      median     compare by medianMillis, the middle iteration, which ignores outliers;
                 steadier in noisy environments, but blind to tail latency — a benchmark
                 that stalls on every 10th iteration keeps its median
      min        compare by minMillis, the fastest measured iteration; a best-case
                 lower bound that noise cannot inflate, but a single lucky iteration
                 can flatter a target

    The compared value is always the mean over the runs' values, so metric=median
    compares the mean of the per-run medians.
""".trimIndent()

data class BenchmarkTarget(
    val version: String,
    val platform: String,
    val composite: Boolean = false,
) {
    val description: String
        get() = if (composite) "$version (current checkout)" else version
}

enum class CompareMetric(
    val argumentName: String,
    val jsonFieldName: String,
    val columnName: String,
) {
    AVERAGE("average", "averageMillis", "average ms"),
    MEDIAN("median", "medianMillis", "median ms"),
    MIN("min", "minMillis", "min ms");

    companion object {
        fun fromArgument(value: String?): CompareMetric {
            val normalized = value?.trim()?.lowercase().orEmpty()
            return when (normalized) {
                "", "average", "avg", "averagemillis" -> AVERAGE
                "median", "med", "medianmillis" -> MEDIAN
                "min", "minmillis" -> MIN
                else -> throw IllegalArgumentException(
                    "Unsupported metric: $value. Supported: average, median, min"
                )
            }
        }
    }
}

enum class CompareBenchmarkMode(val argumentName: String, val resultSuffix: String?) {
    SIMPLE("simple", null),
    STARTUP("startup", "startup");

    companion object {
        fun fromArgument(value: String?): Set<CompareBenchmarkMode> {
            if (value.isNullOrBlank()) return setOf(SIMPLE)

            return value
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { mode ->
                    entries.find { it.argumentName.equals(mode, ignoreCase = true) }
                        ?: throw IllegalArgumentException(
                            "Unsupported mode: $mode. Supported: ${entries.joinToString { it.argumentName }}"
                        )
                }
                .toSet()
                .ifEmpty { setOf(SIMPLE) }
        }
    }
}

fun main(args: Array<String>) {
    val argMap = args.associate {
        val split = it.split("=", limit = 2)
        if (split.size == 2) split[0] to split[1] else it to ""
    }

    val versionArg = argMap["version"]
    if (versionArg.isNullOrBlank()) {
        println(USAGE)
        return
    }

    val platforms = (argMap["platform"] ?: DEFAULT_PLATFORM)
        .split(",")
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()

    if (platforms.isEmpty()) {
        println(USAGE)
        return
    }
    if (platforms.size > 2) {
        println("At most two platforms are supported for now, got: ${platforms.joinToString()}")
        return
    }
    val unsupportedPlatform = platforms.firstOrNull { it !in SUPPORTED_PLATFORMS }
    if (unsupportedPlatform != null) {
        println("Unsupported platform: $unsupportedPlatform. Supported: ${SUPPORTED_PLATFORMS.joinToString()}")
        return
    }

    // No distinct(): version=X,X is an explicit X-vs-X comparison, unlike platform
    // where duplicates collapse to the single-platform case.
    val versions = versionArg.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    if (versions.isEmpty()) {
        println(USAGE)
        return
    }
    if (versions.size > 2) {
        println("At most two versions are supported, got: $versionArg")
        return
    }

    // A single version with a single platform compares against the current checkout.
    val injectedCurrent = versions.size == 1 && platforms.size == 1
    val effectiveVersions =
        if (injectedCurrent) listOf(versions.first(), CURRENT_CHECKOUT_VERSION_LABEL) else versions
    val targets = effectiveVersions.flatMap { version ->
        platforms.map { platform ->
            BenchmarkTarget(
                version = version,
                platform = platform,
                composite = version == CURRENT_CHECKOUT_VERSION_LABEL,
            )
        }
    }

    val runs = argMap["runs"]?.toIntOrNull() ?: 3
    val benchmarkName = argMap["benchmarks"]
    val modes = CompareBenchmarkMode.fromArgument(argMap["modes"])
    val metric = CompareMetric.fromArgument(argMap["metric"])
    val skipExisting = argMap["skipExisting"]?.toBoolean() ?: false
    val requestedBenchmarks = benchmarkName
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.toSet()
    val requestedResultNames = (requestedBenchmarks ?: allBenchmarkNames()).toResultNames(modes)

    println("Comparing Skiko targets:")
    targets.forEachIndexed { index, target ->
        println("  ${index + 1}: ${target.description} (platform: ${target.platform})")
    }
    println("Number of runs: $runs")
    println("Modes: ${modes.joinToString { it.argumentName }}")
    println("Metric: ${metric.argumentName} (${metric.jsonFieldName})")
    if (skipExisting) println("Skip existing runs: true")
    benchmarkName?.let { println("Filtering by benchmark: $it") }

    for (runIndex in 1..runs) {
        for (target in targets) {
            if (skipExisting && hasRunResults(target, runIndex, requestedResultNames)) {
                println("\n=== Run $runIndex for ${target.description} (${target.platform}): results already exist, skipping ===")
            } else {
                println("\n=== Running benchmarks for ${target.description} (${target.platform}), run $runIndex/$runs ===")
                invokeRunBenchmarks(target, runIndex, benchmarkName, modes)
            }
        }
    }

    val results = targets.associateWith { collectTargetResults(it, runs, requestedResultNames, metric) }
    val artifactSizes = targets.associateWith { archivedArtifactSize(it, runs) }

    printComparisonReport(targets, effectiveVersions, platforms, results, artifactSizes, requestedResultNames, metric)
}

fun invokeRunBenchmarks(
    target: BenchmarkTarget,
    runIndex: Int,
    benchmarkName: String?,
    modes: Set<CompareBenchmarkMode>,
) {
    val runArgs = mutableListOf(
        target.platform,
        "runs=1",
        "startRun=$runIndex",
        "version=${target.version}",
        "modes=${modes.joinToString(",") { it.argumentName }}",
    )
    if (target.composite) {
        runArgs.add("composite=true")
    }
    benchmarkName?.let { runArgs.add("benchmarks=$it") }

    val process = ProcessBuilder(
        projectDir.resolve("run_benchmarks.main.kts").absolutePath,
        *runArgs.toTypedArray()
    ).directory(projectDir).inheritIO().start()

    val exitCode = process.waitFor()
    if (exitCode != 0) {
        throw RuntimeException("run_benchmarks.main.kts failed with exit code $exitCode")
    }
}

fun hasRunResults(
    target: BenchmarkTarget,
    runIndex: Int,
    requestedResultNames: Set<String>,
): Boolean {
    val archiveDir = projectDir.resolve("build/benchmarks/archive/${target.platform}/${target.version}_run$runIndex")
    if (!archiveDir.exists()) return false
    val existingBenchmarks = archiveDir.listFiles { file -> file.extension == "json" }
        ?.map { it.nameWithoutExtension }
        ?.toSet()
        .orEmpty()
    val requiredResults = if (target.platform == "wasmd8") {
        requestedResultNames.filterNot { it.removeSuffix("_startup").endsWith("_gpu") }.toSet()
    } else {
        requestedResultNames
    }
    return requiredResults.isNotEmpty() && existingBenchmarks.containsAll(requiredResults)
}

fun collectTargetResults(
    target: BenchmarkTarget,
    runs: Int,
    requestedResultNames: Set<String>,
    metric: CompareMetric,
): Map<String, List<Double>> {
    val allRunsResults = mutableMapOf<String, MutableList<Double>>()
    for (i in 1..runs) {
        collectResults(target.platform, target.version, i, requestedResultNames, metric).forEach { (name, value) ->
            allRunsResults.getOrPut(name) { mutableListOf() }.add(value)
        }
    }
    return allRunsResults
}

/**
 * Reads the artifact size recorded at run time into the run's archive dir.
 * Falls back to the published artifact in mavenLocal when the archive has no recorded
 * size: jvm runs resolve the skiko jar through Gradle without a local copy, and older
 * archives predate size recording.
 */
fun archivedArtifactSize(target: BenchmarkTarget, runs: Int): String? {
    for (i in 1..runs) {
        val sizeFile = projectDir.resolve("build/benchmarks/archive/${target.platform}/${target.version}_run$i/artifact-size.txt")
        if (sizeFile.exists()) {
            val size = sizeFile.readText().trim()
            if (size.isNotEmpty()) return size
        }
    }
    return publishedArtifactSize(target.platform, target.version)
}

/**
 * The size of the artifact a published version resolves to, from mavenLocal. Composite
 * targets benchmark the current checkout rather than a published artifact, and their
 * "current" version label resolves to nothing here. For js and wasm the recorded size is
 * the extracted skiko.wasm, so the fallback reads that entry from the published runtime
 * jar to stay comparable with recorded sizes. d8 uses the same wasm binary size.
 */
fun publishedArtifactSize(platform: String, version: String): String? {
    val repository = File(System.getProperty("user.home")).resolve(".m2/repository/org/jetbrains/skiko")
    return when (platform) {
        "jvm" ->
            repository.resolve("skiko/$version/skiko-$version.jar")
                .takeIf { it.isFile }?.length()?.let(::formatFileSize)
        "macos" ->
            repository.resolve("skiko-macosarm64/$version/skiko-macosarm64-$version.klib")
                .takeIf { it.isFile }?.length()?.let(::formatFileSize)
        "js" ->
            runtimeJarEntrySize(
                repository.resolve("skiko-js/$version/skiko-js-$version-skiko-runtime.jar")
            )
        "wasm", "wasmd8" ->
            runtimeJarEntrySize(
                repository.resolve("skiko-wasm-js/$version/skiko-wasm-js-$version-skiko-runtime.jar")
            )
        else -> null
    }
}

fun runtimeJarEntrySize(jar: File): String? {
    if (!jar.isFile) return null
    return java.util.zip.ZipFile(jar).use { zip ->
        zip.getEntry("skiko.wasm")?.size?.toLong()?.let(::formatFileSize)
    }
}

fun collectResults(
    platform: String,
    version: String,
    runIndex: Int,
    requestedResultNames: Set<String>,
    metric: CompareMetric,
): Map<String, Double> {
    val archiveDir = projectDir.resolve("build/benchmarks/archive/$platform/${version}_run$runIndex")
    val resultMap = mutableMapOf<String, Double>()

    if (!archiveDir.exists()) {
        println("Warning: Results directory not found: ${archiveDir.absolutePath}")
        return resultMap
    }

    archiveDir.listFiles { file -> file.extension == "json" && file.nameWithoutExtension in requestedResultNames }?.forEach { file ->
        val metricValue = parseJsonNumberValue(file.readText(), metric.jsonFieldName)
        if (metricValue != null) {
            resultMap[file.nameWithoutExtension] = metricValue
        } else {
            println("Warning: ${metric.jsonFieldName} not found in ${file.absolutePath}")
        }
    }

    return resultMap
}

data class TargetPair(
    val title: String,
    val first: BenchmarkTarget,
    val second: BenchmarkTarget,
)

fun printComparisonReport(
    targets: List<BenchmarkTarget>,
    effectiveVersions: List<String>,
    platforms: List<String>,
    results: Map<BenchmarkTarget, Map<String, List<Double>>>,
    artifactSizes: Map<BenchmarkTarget, String?>,
    requestedResultNames: Set<String>,
    metric: CompareMetric,
) {
    // Identity-keyed: duplicate-but-equal targets (version=X,X) are distinct instances and
    // get distinct numbers, matching the positional numbering of the "Comparing Skiko
    // targets" preamble.
    val targetNumbers = java.util.IdentityHashMap<BenchmarkTarget, Int>()
    targets.forEachIndexed { index, target -> targetNumbers[target] = index + 1 }

    println("\n=== Comparison Report ===")
    printTargetLegend(targets, artifactSizes, targetNumbers)

    // The product matrix decomposes into comparisons along one axis at a time:
    // a version comparison per platform and a platform comparison per version.
    // Pairs that differ in both dimensions conflate the two changes and are not shown.
    val pairs = buildList {
        if (effectiveVersions.size == 2) {
            platforms.forEach { platform ->
                // First and last occurrence, so an explicit version=X,X compares the two
                // distinct instances instead of one target with itself.
                val first = targets.firstByVersionPlatform(effectiveVersions.first(), platform)
                val second = targets.lastByVersionPlatform(effectiveVersions.last(), platform)
                add(
                    TargetPair(
                        title = "$platform: [${targetNumbers[first]}] vs [${targetNumbers[second]}]",
                        first = first,
                        second = second,
                    )
                )
            }
        }
        if (platforms.size == 2) {
            effectiveVersions.forEach { version ->
                val first = targets.firstByVersionPlatform(version, platforms.first())
                val second = targets.firstByVersionPlatform(version, platforms.last())
                add(
                    TargetPair(
                        title = "$version: [${targetNumbers[first]}] vs [${targetNumbers[second]}]",
                        first = first,
                        second = second,
                    )
                )
            }
        }
    }

    pairs.forEachIndexed { index, pair ->
        if (pairs.size > 1) {
            if (index > 0) println("")
            println("--- ${pair.title} ---")
        }
        renderComparisonTable(pair, results, requestedResultNames, metric, targetNumbers)
    }
}

// Legend entries map the [N] column headers back to full target configurations.
fun printTargetLegend(
    targets: List<BenchmarkTarget>,
    artifactSizes: Map<BenchmarkTarget, String?>,
    targetNumbers: Map<BenchmarkTarget, Int>,
) {
    targets.forEach { target ->
        val details = buildList {
            if (target.composite) add("current checkout")
            artifactSizes[target]?.let { add(it) }
        }
        val suffix = if (details.isEmpty()) "" else " (${details.joinToString(", ")})"
        println("[${targetNumbers[target]}] ${target.platform}/${target.version}$suffix")
    }
    println("")
}

// composite is part of BenchmarkTarget equality, so pairs must reference the actual target
// instances instead of constructing equal-looking ones; the numbering map is identity-keyed
// for the same reason.
fun List<BenchmarkTarget>.firstByVersionPlatform(version: String, platform: String): BenchmarkTarget =
    first { it.version == version && it.platform == platform }

fun List<BenchmarkTarget>.lastByVersionPlatform(version: String, platform: String): BenchmarkTarget =
    last { it.version == version && it.platform == platform }

fun renderComparisonTable(
    pair: TargetPair,
    results: Map<BenchmarkTarget, Map<String, List<Double>>>,
    requestedResultNames: Set<String>,
    metric: CompareMetric,
    targetNumbers: Map<BenchmarkTarget, Int>,
) {
    val res1 = results[pair.first].orEmpty()
    val res2 = results[pair.second].orEmpty()
    val crossPlatform = pair.first.platform != pair.second.platform

    val allResultNames = (res1.keys + res2.keys)
        .filter { it in requestedResultNames }
        .sorted()

    val entries = allResultNames
        .map { name ->
            val displayName = DisplayBenchmarkName.fromResultName(name)
            ComparisonEntry(
                benchmark = displayName.benchmark,
                mode = displayName.mode,
                avg1 = res1[name].averageOrNull(),
                avg2 = res2[name].averageOrNull(),
            )
        }
        .sortedWith(compareBy<ComparisonEntry> { it.benchmark }.thenBy { it.modeOrder })

    val rows = entries.map { it.toRow(crossPlatform) }

    val header1 = "[${targetNumbers[pair.first]}] ${metric.columnName}"
    val header2 = "[${targetNumbers[pair.second]}] ${metric.columnName}"
    val diffHeader = if (crossPlatform) "Ratio" else "Diff %"
    val benchmarkWidth = maxOf("Benchmark".length, rows.maxOfOrNull { it.benchmark.length } ?: 0)
    val modeWidth = maxOf("Mode".length, rows.maxOfOrNull { it.mode.length } ?: 0)
    val value1Width = maxOf(header1.length, rows.maxOfOrNull { it.value1.length } ?: 0)
    val value2Width = maxOf(header2.length, rows.maxOfOrNull { it.value2.length } ?: 0)
    val diffWidth = maxOf(diffHeader.length, rows.maxOfOrNull { it.diff.length } ?: 0)
    val statusWidth = maxOf("Status".length, rows.maxOfOrNull { it.status.length } ?: 0)

    fun line(
        benchmark: String,
        mode: String,
        value1: String,
        value2: String,
        diff: String,
        status: String,
    ): String =
        benchmark.padEnd(benchmarkWidth) + " | " +
            mode.padEnd(modeWidth) + " | " +
            value1.padStart(value1Width) + " | " +
            value2.padStart(value2Width) + " | " +
            diff.padStart(diffWidth) + " | " +
            status.padEnd(statusWidth)

    println(line("Benchmark", "Mode", header1, header2, diffHeader, "Status"))
    println("-".repeat(benchmarkWidth + modeWidth + value1Width + value2Width + diffWidth + statusWidth + 15))
    rows.forEach { row ->
        println(line(row.benchmark, row.mode, row.value1, row.value2, row.diff, row.status))
    }

    if (crossPlatform) {
        printCrossPlatformSummary(entries, pair.first, pair.second)
    }
}

fun printCrossPlatformSummary(
    entries: List<ComparisonEntry>,
    target1: BenchmarkTarget,
    target2: BenchmarkTarget,
) {
    val comparable = entries.filter { it.avg1 != null && it.avg2 != null }
    if (comparable.isEmpty()) return

    val target2FasterCount = comparable.count { it.avg2!! < it.avg1!! }
    val target1FasterCount = comparable.count { it.avg1!! < it.avg2!! }
    val total = comparable.size
    println("")
    when {
        target2FasterCount > target1FasterCount ->
            println("${target2.platform} was faster than ${target1.platform} on $target2FasterCount of $total benchmarks")
        target1FasterCount > target2FasterCount ->
            println("${target1.platform} was faster than ${target2.platform} on $target1FasterCount of $total benchmarks")
        else ->
            println("${target1.platform} and ${target2.platform} were evenly matched ($target1FasterCount faster each of $total benchmarks)")
    }
}

data class DisplayBenchmarkName(
    val benchmark: String,
    val mode: String,
) {
    companion object {
        fun fromResultName(name: String): DisplayBenchmarkName {
            CompareBenchmarkMode.entries
                .filter { it.resultSuffix != null }
                .forEach { mode ->
                    val suffix = "_${mode.resultSuffix}"
                    if (name.endsWith(suffix)) {
                        return DisplayBenchmarkName(
                            benchmark = name.removeSuffix(suffix),
                            mode = mode.argumentName,
                        )
                    }
                }

            return DisplayBenchmarkName(name, CompareBenchmarkMode.SIMPLE.argumentName)
        }
    }
}

data class ComparisonEntry(
    val benchmark: String,
    val mode: String,
    val avg1: Double?,
    val avg2: Double?,
) {
    val modeOrder: Int
        get() = CompareBenchmarkMode.entries.indexOfFirst { it.argumentName == mode }.let {
            if (it == -1) Int.MAX_VALUE else it
        }

    fun toRow(crossPlatform: Boolean): ComparisonRow {
        if (avg1 == null || avg2 == null) {
            return ComparisonRow(
                benchmark = benchmark,
                mode = mode,
                value1 = avg1?.format3() ?: "N/A",
                value2 = avg2?.format3() ?: "N/A",
                diff = "N/A",
                status = "Missing",
            )
        }

        // The same margin defines the status on every row: ++ when the second target is
        // more than NOTICEABLE_DIFF_PERCENT faster, -- when slower, ~~ within the margin.
        val diff = if (avg1 != 0.0) (avg2 - avg1) / avg1 * 100.0 else 0.0
        val status = when {
            diff > NOTICEABLE_DIFF_PERCENT -> "--"
            diff < -NOTICEABLE_DIFF_PERCENT -> "++"
            else -> "~~"
        }

        val diffText = if (crossPlatform) {
            "%.2f".format(if (avg1 != 0.0) avg2 / avg1 else 0.0)
        } else {
            "%+.2f%%".format(diff)
        }

        return ComparisonRow(
            benchmark = benchmark,
            mode = mode,
            value1 = avg1.format3(),
            value2 = avg2.format3(),
            diff = diffText,
            status = status,
        )
    }
}

data class ComparisonRow(
    val benchmark: String,
    val mode: String,
    val value1: String,
    val value2: String,
    val diff: String,
    val status: String,
)

fun parseJsonNumberValue(json: String, key: String): Double? {
    val match = Regex(""""$key"\s*:\s*(-?\d+(?:\.\d+)?)""").find(json) ?: return null
    return match.groupValues[1].toDoubleOrNull()
}

fun List<Double>?.averageOrNull(): Double? =
    if (this == null || isEmpty()) null else sum() / size

fun Double.format3(): String = String.format("%.3f", this)

fun Set<String>.toResultNames(modes: Set<CompareBenchmarkMode>): Set<String> =
    flatMap { benchmark ->
        modes.map { mode ->
            mode.resultSuffix?.let { "${benchmark}_$it" } ?: benchmark
        }
    }.toSet()

fun allBenchmarkNames(): Set<String> {
    val sourceDir = projectDir.resolve("src/commonMain/kotlin/org/jetbrains/skiko/benchmarks/cases")
    val benchmarkCaseRegex = Regex("""BenchmarkCase\("([^"]+)"""")
    val names = sourceDir
        .walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .flatMap { file ->
            benchmarkCaseRegex.findAll(file.readText()).map { it.groupValues[1] }
        }
        .toSet()

    check(names.isNotEmpty()) {
        "Could not discover benchmark names under ${sourceDir.absolutePath}"
    }

    return names
}

main(args)
