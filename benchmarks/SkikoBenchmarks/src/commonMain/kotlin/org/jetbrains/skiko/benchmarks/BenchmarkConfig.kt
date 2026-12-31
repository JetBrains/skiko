package org.jetbrains.skiko.benchmarks

/**
 * Specifies how benchmark cases are timed.
 */
enum class BenchmarkMode(val argumentName: String, val resultSuffix: String?) {
    /**
     * Measures warmed repeated operations and is the default mode.
     *
     * Warmup calls run before the measured iterations, so one-time setup such as lazy GPU provider
     * initialization happens outside the reported timing.
     */
    SIMPLE("simple", null),

    /**
     * Measures the first operation only, without warmups.
     *
     * This mode includes first-use costs, including lazy GPU provider initialization, when they are
     * needed by the benchmark operation.
     */
    STARTUP("startup", "startup");

    companion object {
        fun parseModes(value: String?): Set<BenchmarkMode> {
            if (value.isNullOrBlank()) return setOf(SIMPLE)

            return value
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { mode ->
                    entries.find { it.argumentName.equals(mode, ignoreCase = true) }
                        ?: throw IllegalArgumentException(
                            "Unsupported benchmark mode: $mode. Supported: ${entries.joinToString { it.argumentName }}"
                        )
                }
                .toSet()
                .ifEmpty { setOf(SIMPLE) }
        }
    }
}

data class BenchmarkConfig(
    val modes: Set<BenchmarkMode> = setOf(BenchmarkMode.SIMPLE),
    val benchmarks: Set<String>? = null,
    val versionInfo: String? = null,
    val warmupsOverride: Int? = null,
    val iterationsOverride: Int? = null,
) {
    companion object {
        fun fromArgs(args: Iterable<String>): BenchmarkConfig =
            BenchmarkConfig(
                modes = BenchmarkMode.parseModes(args.valueFor("modes")),
                benchmarks = args.valueFor("benchmarks")
                    ?.split(",")
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.toSet(),
                versionInfo = versionInfoFrom(args),
                warmupsOverride = args.valueFor("warmupCount")?.toInt(),
                iterationsOverride = args.valueFor("iterationCount")?.toInt()
                    ?: args.valueFor("frameCount")?.toInt(),
            )
    }
}

fun Iterable<String>.valueFor(key: String): String? =
    firstOrNull { it.startsWith("$key=", ignoreCase = true) }?.substringAfter("=")

// The report label: "<version>_run<N>" when driven by run_benchmarks.main.kts, plain "<version>"
// for manual runs without a run number. Nothing parses the label back; the archive directory
// name is computed from version and run separately by the scripts.
private fun versionInfoFrom(args: Iterable<String>): String? {
    val version = args.valueFor("version") ?: return null
    val run = args.valueFor("run") ?: return version
    return "${version}_run$run"
}
