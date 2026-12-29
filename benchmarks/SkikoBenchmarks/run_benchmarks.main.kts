#!/usr/bin/env kotlin

@file:Import("benchmark_project.main.kts")

import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.UUID

enum class Platform(val platformName: String) {
    WASM("wasm"),
    WASM_D8("wasmd8"),
    JS("js"),
    JVM("jvm"),
    MACOS("macos");

    companion object {
        fun fromString(name: String): Platform =
            entries.find { it.platformName.equals(name, ignoreCase = true) }
                ?: throw IllegalArgumentException("Unsupported platform: $name. Supported: ${entries.joinToString { it.platformName }}")
    }
}

enum class BenchmarkServerState {
    STARTING,
    RUNNING,
    STOPPED
}

val BENCHMARK_SERVER_PORT = 8090
val WEB_BENCHMARK_TIMEOUT_MS = 30 * 60 * 1000L
val projectDir = findBenchmarkProjectDir()
val repoRoot = projectDir.parentFile.parentFile
val gradlew = repoRoot.resolve("gradlew")

fun main(args: Array<String>) {
    if (args.isEmpty()) {
        println("Usage: ./run_benchmarks.main.kts <platform> version=<version> [runs=1] [startRun=<number>] [benchmarks=<name1,name2,...>] [modes=simple|startup] [any other gradle args]")
        println("Platforms: ${Platform.entries.joinToString { it.platformName }}")
        println("Arguments:")
        println("  runs=<number> (default: 1)")
        println("  startRun=<number> (default: 1; number of the first run, so results fill <version>_run<startRun> and onward)")
        println("  version=<skiko-version> (required)")
        println("  benchmarks=<name1,name2,...>")
        println("  modes=simple,startup (default: simple)")
        println("  any other gradle args")
        return
    }

    val platform = Platform.fromString(args[0])
    val argMap = args.drop(1).associate {
        val split = it.split("=", limit = 2)
        if (split.size == 2) split[0] to split[1] else it to ""
    }.toMutableMap()

    val runs = argMap.remove("runs")?.toIntOrNull() ?: 1
    val startRun = argMap.remove("startRun")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    val version = argMap.remove("version")
        ?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("Missing required argument: version=<skiko-version>")
    val benchmarkName = argMap["benchmarks"]
    val modes = argMap["modes"] ?: "simple"

    println("Running Skiko benchmarks for platform: ${platform.platformName}")
    println("Skiko version: $version")
    println("Number of runs: $runs")
    if (startRun > 1) {
        println("Starting at run number: $startRun")
    }
    println("Modes: $modes")
    if (usesCompositeBuild(version, argMap)) {
        println("Composite build: true")
    }
    println("Run server: ${platform == Platform.WASM || platform == Platform.JS}")
    benchmarkName?.let { println("Filtering by benchmark: $it") }

    if (runs <= 0) {
        println("Nothing to run (runs=$runs)")
        return
    }

    repeat(runs) { runIndex ->
        val runNumber = startRun + runIndex
        println("\nRun $runNumber/${startRun + runs - 1}...")
        cleanJsonReports()
        executeBenchmarks(version, runNumber, platform, argMap)
        collectResults(platform.platformName, version, runNumber)
        recordArtifactSize(platform.platformName, version, runNumber)
    }
}

fun executeBenchmarks(
    version: String,
    runIndex: Int,
    platform: Platform,
    extraArgs: Map<String, String>
) {
    val gradleArgs = gradleArgsFor(version, extraArgs, platform)
    val runArgs = mutableListOf(
        "version=$version",
        "run=$runIndex",
        "saveStatsToJSON=true"
    )

    if (platform == Platform.WASM || platform == Platform.JS) {
        runArgs.add("serverToken=${UUID.randomUUID()}")
    }

    extraArgs.forEach { (key, value) ->
        if (key == "composite" || key.startsWith("skiko.")) return@forEach
        if (value.isNotEmpty()) {
            runArgs.add("$key=$value")
        } else {
            runArgs.add(key)
        }
    }

    when (platform) {
        Platform.WASM, Platform.JS -> {
            println("Starting benchmark server in background...")
            val benchmarkServer = LocalBenchmarkServer(
                saveStatsToJSON = runArgs.valueFor("saveStatsToJSON")?.toBoolean() ?: true,
                serverToken = runArgs.valueFor("serverToken") ?: error("Missing server token"),
                extraGradleArgs = gradleArgs
            )
            benchmarkServer.start()
            try {
                val browserUrl = browserUrlFor(platform, runArgs)
                val browserIsOpenedByPlaywright = canOpenWithPlaywright()
                executeGradleBenchmark(
                    task = if (platform == Platform.JS) "jsBrowserProductionRun" else "wasmJsBrowserProductionRun",
                    runArgs = runArgs,
                    isServerStopped = benchmarkServer::isStopped,
                    extraGradleArgs = gradleArgs + "-Pskiko.benchmark.openBrowser=${!browserIsOpenedByPlaywright}",
                    browserUrl = browserUrl
                )
            } finally {
                println("Stopping benchmark server...")
                benchmarkServer.stop()
            }
        }
        Platform.JVM -> {
            executeGradleBenchmark(
                task = "jvmBenchmark",
                runArgs = runArgs,
                isServerStopped = null,
                extraGradleArgs = gradleArgs
            )
        }
        Platform.WASM_D8 -> {
            executeGradleBenchmark(
                task = "wasmJsD8BenchmarkRun",
                runArgs = runArgs,
                isServerStopped = null,
                extraGradleArgs = gradleArgs
            )
        }
        Platform.MACOS -> {
            executeGradleBenchmark(
                task = "macosBenchmark",
                runArgs = runArgs,
                isServerStopped = null,
                extraGradleArgs = gradleArgs
            )
        }
    }
}

fun gradleArgsFor(version: String, extraArgs: Map<String, String>, platform: Platform): List<String> {
    val useCompositeBuild = usesCompositeBuild(version, extraArgs)
    val args = if (useCompositeBuild) {
        mutableListOf("-Pskiko.composite.build=1")
    } else {
        mutableListOf("-Pskiko.version=$version")
    }

    when (platform) {
        Platform.WASM, Platform.WASM_D8, Platform.JS -> {
            args += "-Pskiko.wasm.enabled=true"
            args += "-Pskiko.native.enabled=false"
        }
        Platform.JVM -> {
            args += "-Pskiko.wasm.enabled=false"
            args += "-Pskiko.native.enabled=false"
        }
        Platform.MACOS -> {
            args += "-Pskiko.wasm.enabled=false"
            args += "-Pskiko.native.enabled=true"
        }
    }

    if (useCompositeBuild) {
        when (platform) {
            Platform.WASM, Platform.WASM_D8, Platform.JS, Platform.JVM -> args += "-Pskiko.awt.enabled=true"
            Platform.MACOS -> {
                args += "-Pskiko.awt.enabled=true"
                args += "-Pskiko.native.mac.enabled=true"
            }
        }
    }

    extraArgs.forEach { (key, value) ->
        if (key.startsWith("skiko.")) {
            args += if (value.isEmpty()) "-P$key" else "-P$key=$value"
        }
    }

    return args.distinct()
}

fun usesCompositeBuild(version: String, extraArgs: Map<String, String>): Boolean =
    extraArgs["composite"] == "true" || version == "current"

fun executeGradleBenchmark(
    task: String,
    runArgs: List<String>,
    isServerStopped: (() -> Boolean)?,
    extraGradleArgs: List<String> = emptyList(),
    browserUrl: String? = null
) {
    println("Running via Gradle task $task...")
    val gradleCommand = mutableListOf(
        gradlew.absolutePath,
        "-p", projectDir.absolutePath,
        task,
        "-PrunArguments=${runArgs.joinToString(" ")}",
    )
    // The page URL is built once by browserUrlFor and handed to Gradle, so the auto-opened
    // browser and the Playwright fallback load the same URL. Gradle builds a URL itself only
    // when a browser task is invoked directly with -PrunArguments and without this property.
    browserUrl?.let { gradleCommand.add("-Pskiko.benchmark.browserUrl=$it") }
    gradleCommand.addAll(extraGradleArgs)

    val processBuilder = ProcessBuilder(*gradleCommand.toTypedArray())
        .directory(projectDir).inheritIO()

    val process = processBuilder.start()

    val exitCode = if (isServerStopped != null) {
        browserUrl?.let { openWithPlaywrightIfAvailable(it) }

        println("Waiting for benchmarks to complete (timeout ${WEB_BENCHMARK_TIMEOUT_MS / 60_000}m)...")
        val startTime = System.currentTimeMillis()
        var completed = false
        var gradleExitCode: Int? = null

        while (System.currentTimeMillis() - startTime < WEB_BENCHMARK_TIMEOUT_MS) {
            if (isServerStopped()) {
                println("Server stopped signal received. Benchmarks should be finished.")
                completed = true
                break
            }

            if (gradleExitCode == null && process.waitFor(1, TimeUnit.SECONDS)) {
                gradleExitCode = process.exitValue()
                println("Gradle task $task exited with code $gradleExitCode; waiting for benchmark results from the browser...")
            } else {
                Thread.sleep(1_000)
            }
        }

        if (!completed) {
            println("Timeout reached. Stopping benchmark task...")
            gradleExitCode?.takeIf { it != 0 } ?: 1
        } else {
            println("Stopping benchmark task...")
            0
        }.also {
            if (process.isAlive) {
                process.destroy()
                process.destroyForcibly()
            }
        }
    } else {
        process.waitFor()
    }

    if (exitCode != 0) {
        throw RuntimeException("Benchmark task $task failed with exit code $exitCode")
    }
}

fun browserUrlFor(platform: Platform, runArgs: List<String>): String {
    val params = listOf("platform=${platform.platformName}") + runArgs.map { toQueryParam(it) }
    return "http://localhost:8080?${params.joinToString("&")}"
}

// Each benchmark argument becomes one query parameter: "modes=simple" becomes modes=simple.
// A bare-flag argument has no value, so it becomes a valueless parameter.
fun toQueryParam(arg: String): String {
    val separator = arg.indexOf('=')
    return if (separator == -1) {
        encodeUrlComponent(arg)
    } else {
        "${arg.substring(0, separator)}=${encodeUrlComponent(arg.substring(separator + 1))}"
    }
}

// URLEncoder produces form encoding, while the benchmark page decodes with decodeURIComponent,
// which does not treat '+' as a space.
fun encodeUrlComponent(value: String): String =
    URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

fun openWithPlaywrightIfAvailable(url: String) {
    if (!canOpenWithPlaywright()) {
        return
    }

    if (!waitForHttp(url, timeoutMs = WEB_BENCHMARK_TIMEOUT_MS)) {
        println("Warning: webpack dev server did not become reachable at $url")
        return
    }

    val script = projectDir.resolve("build/benchmarks/tmp/open-with-playwright.cjs")
    script.parentFile.mkdirs()
    script.writeText(
        """
        const { chromium } = require('playwright');

        (async () => {
            const url = process.argv[2];
            const browser = await chromium.launch({ headless: true });
            const page = await browser.newPage();
            page.on('console', message => console.log(message.text()));
            await page.goto(url);
            await page.waitForFunction(
                () => document.getElementById('status')?.textContent === 'Done',
                null,
                { timeout: $WEB_BENCHMARK_TIMEOUT_MS }
            );
            await browser.close();
        })();
        """.trimIndent()
    )

    println("Opening benchmark page with Playwright: $url")
    val process = ProcessBuilder("node", script.absolutePath, url)
        .directory(projectDir)
        .inheritIO()
        .start()
    val exitCode = process.waitFor()
    if (exitCode != 0) {
        throw RuntimeException("Playwright benchmark browser failed with exit code $exitCode")
    }
}

fun canOpenWithPlaywright(): Boolean =
    !System.getenv("NODE_PATH").isNullOrBlank() || !System.getenv("PLAYWRIGHT_BIN").isNullOrBlank()

fun waitForHttp(url: String, timeoutMs: Long): Boolean {
    val start = System.currentTimeMillis()
    while (System.currentTimeMillis() - start < timeoutMs) {
        if (isHttpReachable(url)) {
            return true
        } else {
            Thread.sleep(500)
        }
    }
    return false
}

fun isHttpReachable(url: String): Boolean =
    try {
        val connection = URI(url).toURL().openConnection()
        connection.connectTimeout = 1_000
        connection.readTimeout = 1_000
        connection.getInputStream().use { true }
    } catch (_: Throwable) {
        false
    }

class LocalBenchmarkServer(
    private val saveStatsToJSON: Boolean,
    private val serverToken: String,
    private val extraGradleArgs: List<String>,
    private val port: Int = BENCHMARK_SERVER_PORT
) {
    private val state = AtomicReference(BenchmarkServerState.STARTING)
    private val outputLines = Collections.synchronizedList(mutableListOf<String>())

    private var process: Process? = null
    private var outputThread: Thread? = null

    fun isStopped(): Boolean = state.get() == BenchmarkServerState.STOPPED

    fun start() {
        if (process != null) {
            println("Benchmark server is already running")
            return
        }

        val processStartTime = System.currentTimeMillis()
        process = ProcessBuilder(
            gradlew.absolutePath,
            "-p", projectDir.absolutePath,
            "--no-daemon",
            "--stacktrace",
            *extraGradleArgs.toTypedArray(),
            "runBenchmarkServer",
            "-PbenchmarkServer.saveStatsToJSON=$saveStatsToJSON",
            "-PbenchmarkServer.serverToken=$serverToken",
            "-PbenchmarkServer.port=$port"
        )
            .directory(projectDir)
            .redirectErrorStream(true)
            .start()

        outputThread = Thread {
            process?.inputStream?.bufferedReader()?.useLines { lines ->
                lines.forEach { line ->
                    outputLines.add(line)
                    println("[SERVER] $line")
                    if (line.contains("Benchmark server is available at")) {
                        state.set(BenchmarkServerState.RUNNING)
                    }
                    if (line.contains("Benchmark server stopped")) {
                        state.set(BenchmarkServerState.STOPPED)
                    }
                }
            }
        }.also {
            it.isDaemon = true
            it.start()
        }

        if (!waitForBenchmarkServerStart()) {
            outputThread?.join(5_000)
            val exitCode = process
                ?.takeIf { !it.isAlive }
                ?.exitValue()
                ?.let { " Server process exited with code $it." }
                .orEmpty()
            val outputTail = synchronized(outputLines) {
                outputLines.takeLast(40).joinToString(separator = "\n") { "[SERVER] $it" }
            }
            val outputMessage = if (outputTail.isBlank()) {
                ""
            } else {
                "\nLast benchmark server output:\n$outputTail"
            }
            val daemonOutput = recentGradleDaemonOutput(sinceMillis = processStartTime)
            val daemonMessage = if (daemonOutput.isBlank()) {
                ""
            } else {
                "\nRecent Gradle daemon output:\n$daemonOutput"
            }
            throw RuntimeException("Benchmark server did not become reachable at http://localhost:$port/.$exitCode$outputMessage$daemonMessage")
        }
    }

    fun stop() {
        val serverProcess = process ?: return
        if (state.getAndSet(BenchmarkServerState.STOPPED) != BenchmarkServerState.STOPPED) {
            serverProcess.destroy()
            serverProcess.destroyForcibly()
            println("Benchmark server stopped")
        }
        outputThread?.interrupt()
        process = null
        outputThread = null
    }

    private fun waitForBenchmarkServerStart(): Boolean {
        val url = "http://localhost:$port/"
        val startTime = System.currentTimeMillis()
        var observedStartingProcessAlive = false
        while (System.currentTimeMillis() - startTime < WEB_BENCHMARK_TIMEOUT_MS) {
            val currentState = state.get()
            when (currentState) {
                BenchmarkServerState.STOPPED -> return false
                BenchmarkServerState.RUNNING -> return true
                BenchmarkServerState.STARTING -> Unit
            }

            val processIsAlive = process?.isAlive == true
            if (currentState == BenchmarkServerState.STARTING && processIsAlive) {
                observedStartingProcessAlive = true
            }
            if (!processIsAlive && observedStartingProcessAlive) return false

            if (isHttpReachable(url)) {
                state.set(BenchmarkServerState.RUNNING)
                return true
            }

            Thread.sleep(500)
        }
        return false
    }
}

fun recentGradleDaemonOutput(sinceMillis: Long): String {
    val gradleUserHome = System.getenv("GRADLE_USER_HOME")
        ?.takeIf { it.isNotBlank() }
        ?.let(::File)
        ?: File(System.getProperty("user.home"), ".gradle")
    val daemonDir = gradleUserHome.resolve("daemon")
    if (!daemonDir.isDirectory) return ""

    return daemonDir
        .walkTopDown()
        .filter { it.isFile && it.name.endsWith(".out.log") && it.lastModified() >= sinceMillis - 60_000 }
        .sortedByDescending { it.lastModified() }
        .take(3)
        .mapNotNull { file ->
            runCatching {
                val lines = file.readLines().takeLast(80)
                buildString {
                    append("[GRADLE_DAEMON] ").append(file.absolutePath).append("\n")
                    lines.forEach { line ->
                        append("[GRADLE_DAEMON] ").append(line).append("\n")
                    }
                }.trimEnd()
            }.getOrNull()
        }
        .joinToString("\n")
}

fun collectResults(platform: String, version: String, runIndex: Int) {
    val resultsDir = projectDir.resolve("build/benchmarks/json-reports")
    if (!resultsDir.exists()) return

    resultsDir.listFiles { file -> file.extension == "json" }?.forEach { file ->
        val archiveDir = projectDir.resolve("build/benchmarks/archive/$platform/${version}_run$runIndex")
        archiveDir.mkdirs()
        val targetFile = archiveDir.resolve(file.name)
        if (file.renameTo(targetFile)) {
            println("Archived ${file.name} to ${targetFile.path}")
        }
    }
}

/**
 * Records the built artifact's size next to the run's archived results.
 *
 * The size must be captured at run time: for the web targets `build/resources` is shared
 * and overwritten by whichever target built last, so a later lookup could report the other
 * target's size.
 */
fun recordArtifactSize(platform: String, version: String, runIndex: Int) {
    val archiveDir = projectDir.resolve("build/benchmarks/archive/$platform/${version}_run$runIndex")
    if (!archiveDir.exists()) return

    val artifactSize = findArtifactSize(platform) ?: return
    archiveDir.resolve("artifact-size.txt").writeText(artifactSize)
    println("Recorded $platform artifact size: $artifactSize")
}

fun findArtifactSize(platform: String): String? {
    val artifactFile = when (platform) {
        "wasm", "js" -> projectDir.resolve("build/resources/skiko.wasm")
        "wasmd8" -> projectDir.resolve("build/d8/production/skiko.wasm")
        "jvm" -> {
            val libsDir = projectDir.resolve("build/libs")
            libsDir.listFiles { f -> f.name.startsWith("skiko") && f.extension == "jar" }
                ?.maxByOrNull { it.lastModified() }
        }
        "macos" -> {
            val executablesDir = projectDir.resolve("build/bin/macosArm64/releaseExecutable")
            executablesDir.listFiles { f -> f.isFile && f.extension == "kexe" }
                ?.maxByOrNull { it.lastModified() }
        }
        else -> null
    }
    if (artifactFile == null || !artifactFile.exists()) return null
    return formatFileSize(artifactFile.length())
}

fun cleanJsonReports() {
    val resultsDir = projectDir.resolve("build/benchmarks/json-reports")
    if (resultsDir.exists()) {
        resultsDir.listFiles { file -> file.extension == "json" }?.forEach { it.delete() }
    }
}

fun List<String>.valueFor(key: String): String? =
    firstOrNull { it.startsWith("$key=") }?.substringAfter("=")

main(args)
