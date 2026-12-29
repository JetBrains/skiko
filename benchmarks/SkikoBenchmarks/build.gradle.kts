@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin
import org.gradle.api.attributes.Usage
import org.gradle.nativeplatform.MachineArchitecture
import org.gradle.nativeplatform.OperatingSystemFamily
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.targets.wasm.d8.D8EnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.d8.D8Plugin
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.TimeUnit
import java.net.URLEncoder
import java.util.Base64

plugins {
    kotlin("multiplatform")
}

@DisableCachingByDefault(because = "Each invocation must perform fresh D8 benchmark measurements")
abstract class WasmJsD8BenchmarkRun : DefaultTask() {
    @get:Input
    abstract val d8Executable: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val launcherFile: RegularFileProperty

    @get:Input
    abstract val benchmarkArguments: ListProperty<String>

    @get:Input
    abstract val timeoutSeconds: Property<Long>

    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val diagnosticDirectory: DirectoryProperty

    private data class ReportFile(val name: String, val json: String)

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun runBenchmarks() {
        val arguments = benchmarkArguments.get()
        val version = arguments.valueFor("version")
            ?.takeIf { it.isNotBlank() }
            ?: throw GradleException("wasmJsD8BenchmarkRun requires version=<version> in runArguments.")
        val run = arguments.valueFor("run")
        val versionInfo = run?.let { "${version}_run$it" } ?: version
        val modes = requestedModes(arguments)
        val cases = discoverCases(versionInfo, arguments)
        val reports = mutableListOf<ReportFile>()

        cases.forEach { benchmarkName ->
            val caseArguments = arguments
                .filterNot { it.substringBefore('=').equals("benchmarks", ignoreCase = true) } +
                "benchmarks=$benchmarkName"
            val stdout = executeD8(versionInfo, benchmarkName, caseArguments)
            reports += validateCaseReports(stdout, benchmarkName, modes, versionInfo)
        }

        publishReports(reports)
    }

    private fun discoverCases(versionInfo: String, arguments: List<String>): List<String> {
        val stdout = executeD8(versionInfo, "discover", listOf("--discover") + arguments)
        val lines = stdout.lineSequence().toList()
        requireD8(lines.count { it == "BENCHMARK_COMPLETE" } == 1) {
            "D8 discovery did not emit exactly one BENCHMARK_COMPLETE marker."
        }
        requireD8(lines.none { it.startsWith("BENCHMARK_REPORT:") }) {
            "D8 discovery unexpectedly emitted benchmark reports."
        }
        val caseMarkers = lines.filter { it.startsWith("BENCHMARK_CASES:") }
        requireD8(caseMarkers.size == 1) {
            "D8 discovery must emit exactly one BENCHMARK_CASES marker."
        }
        val discovered = try {
            JsonSlurper().parseText(caseMarkers.single().removePrefix("BENCHMARK_CASES:")) as? List<*>
        } catch (error: Exception) {
            throw GradleException("D8 discovery emitted invalid benchmark case JSON.", error)
        } ?: throw GradleException("D8 discovery did not emit a JSON array of benchmark cases.")
        val cases = discovered.map { value ->
            value as? String ?: throw GradleException("D8 discovery emitted a non-string benchmark case.")
        }
        requireD8(cases.isNotEmpty()) { "No supported benchmark cases can run in d8." }
        requireD8(cases.none { it.isBlank() } && cases.distinct().size == cases.size) {
            "D8 discovery emitted blank or duplicate benchmark case names."
        }
        logger.lifecycle("D8 discovered ${cases.size} supported benchmark case(s).")
        return cases
    }

    private fun requestedModes(arguments: List<String>): List<String> {
        val configured = arguments.valueFor("modes")
        val modes = configured
            ?.split(",")
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?.ifEmpty { setOf("simple") }
            ?: setOf("simple")
        requireD8(modes.all { it == "startup" || it == "simple" }) {
            "Unsupported d8 benchmark mode in modes=$configured. Supported: startup,simple."
        }
        return listOf("startup", "simple").filter { it in modes }
    }

    private fun executeD8(versionInfo: String, processName: String, arguments: List<String>): String {
        val processLogs = diagnosticDirectory.get().asFile.resolve(versionInfo.sanitizePathSegment())
        processLogs.mkdirs()
        val safeName = processName.sanitizePathSegment()
        val stdoutFile = processLogs.resolve("$safeName.stdout.log")
        val stderrFile = processLogs.resolve("$safeName.stderr.log")
        val command = listOf(
            d8Executable.get(),
            "--module",
            launcherFile.get().asFile.absolutePath,
            "--",
        ) + arguments
        logger.lifecycle("Running d8 ${if (processName == "discover") "discovery" else "case $processName"}...")
        val timeout = timeoutSeconds.get()
        requireD8(timeout > 0) { "D8 timeout must be greater than zero seconds, got $timeout." }

        val process = try {
            ProcessBuilder(command)
                .directory(launcherFile.get().asFile.parentFile)
                .redirectOutput(stdoutFile)
                .redirectError(stderrFile)
                .start()
        } catch (error: Exception) {
            throw GradleException("Could not start D8 process $processName; diagnostics: $processLogs", error)
        }

        try {
            if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
                process.destroy()
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    process.waitFor()
                }
                throw GradleException(
                    "D8 process $processName timed out after $timeout seconds; " +
                        "stdout: $stdoutFile; stderr: $stderrFile"
                )
            }
        } finally {
            if (process.isAlive) {
                process.destroyForcibly()
                process.waitFor()
            }
        }

        val stdout = stdoutFile.takeIf { it.isFile }?.readText().orEmpty()
        if (process.exitValue() != 0) {
            throw GradleException(
                "D8 process $processName exited with code ${process.exitValue()}; " +
                    "stdout: $stdoutFile; stderr: $stderrFile"
            )
        }
        return stdout
    }

    private fun validateCaseReports(
        stdout: String,
        benchmarkName: String,
        expectedModes: List<String>,
        versionInfo: String,
    ): List<ReportFile> {
        val lines = stdout.lineSequence().toList()
        requireD8(lines.count { it == "BENCHMARK_COMPLETE" } == 1) {
            "D8 case $benchmarkName did not emit exactly one BENCHMARK_COMPLETE marker."
        }
        requireD8(lines.none { it.startsWith("BENCHMARK_CASES:") }) {
            "D8 case $benchmarkName unexpectedly emitted a case discovery marker."
        }
        val reportLines = lines.filter { it.startsWith("BENCHMARK_REPORT:") }
        requireD8(reportLines.size == expectedModes.size) {
            "D8 case $benchmarkName emitted ${reportLines.size} reports; expected ${expectedModes.size}."
        }

        val reports = reportLines.map { line ->
            val json = line.removePrefix("BENCHMARK_REPORT:")
            val report = try {
                JsonSlurper().parseText(json) as? Map<*, *>
            } catch (error: Exception) {
                throw GradleException("D8 case $benchmarkName emitted invalid report JSON.", error)
            } ?: throw GradleException("D8 case $benchmarkName emitted a non-object report.")
            requireD8(report["platform"] == "wasmd8") {
                "D8 case $benchmarkName emitted platform ${report["platform"]}, expected wasmd8."
            }
            requireD8(report["versionInfo"] == versionInfo) {
                "D8 case $benchmarkName emitted versionInfo ${report["versionInfo"]}, expected $versionInfo."
            }
            val results = report["results"] as? List<*>
                ?: throw GradleException("D8 case $benchmarkName report has no results array.")
            requireD8(results.size == 1) {
                "D8 case $benchmarkName report must contain exactly one result, found ${results.size}."
            }
            val result = results.single() as? Map<*, *>
                ?: throw GradleException("D8 case $benchmarkName report contains a non-object result.")
            val mode = result["mode"] as? String
                ?: throw GradleException("D8 case $benchmarkName report is missing its mode.")
            val expectedName = if (mode == "startup") "${benchmarkName}_startup" else benchmarkName
            requireD8(mode in expectedModes && result["name"] == expectedName) {
                "Unexpected d8 result for $benchmarkName: name=${result["name"]}, mode=$mode."
            }
            ReportFile("${result["name"]}.json", json)
        }

        val actualModes = reports.map { report ->
            val reportObject = JsonSlurper().parseText(report.json) as Map<*, *>
            val result = (reportObject["results"] as List<*>).single() as Map<*, *>
            result["mode"] as String
        }
        requireD8(actualModes == expectedModes) {
            "D8 case $benchmarkName emitted modes $actualModes; expected startup-before-simple order $expectedModes."
        }
        return reports
    }

    private fun publishReports(reports: List<ReportFile>) {
        val staging = temporaryDir.resolve("validated-d8-reports")
        if (staging.exists()) staging.deleteRecursively()
        staging.mkdirs()
        requireD8(reports.map { it.name }.distinct().size == reports.size) {
            "D8 generated duplicate report filenames."
        }
        reports.forEach { report -> staging.resolve(report.name).writeText(report.json) }

        val destination = reportDirectory.get().asFile
        destination.mkdirs()
        destination.listFiles { file -> file.extension == "json" }.orEmpty().forEach { file ->
            requireD8(file.delete()) { "Could not replace prior benchmark report ${file.path}." }
        }
        staging.listFiles().orEmpty().forEach { file ->
            Files.move(file.toPath(), destination.resolve(file.name).toPath(), REPLACE_EXISTING)
        }
        logger.lifecycle("Published ${reports.size} validated d8 report(s) to ${destination.path}.")
    }

    private fun List<String>.valueFor(key: String): String? =
        firstOrNull { it.substringBefore('=').equals(key, ignoreCase = true) }
            ?.substringAfter('=', missingDelimiterValue = "")

    private fun String.sanitizePathSegment(): String = replace(Regex("[^A-Za-z0-9_.-]"), "_")

    private fun requireD8(value: Boolean, lazyMessage: () -> String) {
        if (!value) throw GradleException(lazyMessage())
    }
}

allprojects {
    // TODO https://youtrack.jetbrains.com/issue/CMP-11110 Remove compromised root certificate workaround after updating to Kotlin 2.5.0
    // Override the node version to fix https://youtrack.jetbrains.com/issue/CMP-11011
    // Workaround is from https://youtrack.jetbrains.com/issue/KT-90732
    val subproject = this
    subproject.plugins.withType<NodeJsPlugin>().configureEach {
        subproject.extensions.getByType(NodeJsEnvSpec::class.java).version.set("26.12.1")
    }
    subproject.plugins.withType<WasmNodeJsPlugin>().configureEach {
        subproject.extensions.getByType(WasmNodeJsEnvSpec::class.java).version.set("26.12.1")
    }
}

repositories {
    mavenCentral {
        url = uri("https://cache-redirector.jetbrains.com/maven-central")
    }
    google()
    mavenLocal()
    maven("https://redirector.kotlinlang.org/maven/compose-dev")
}

val isExplicitCompositeBuild = extra.properties.getOrDefault("skiko.composite.build", "") == "1"
val skikoVersion = providers.gradleProperty("skiko.version")
val skikoVersionOrUnspecified = skikoVersion.orElse("unspecified")
val isCompositeBuild = isExplicitCompositeBuild || !skikoVersion.isPresent
val isWebTargetEnabled = providers.gradleProperty("skiko.wasm.enabled").orNull != "false"
val isMacosTargetEnabled = providers.gradleProperty("skiko.native.enabled").orNull != "false"
val runArguments: String? by project

val d8EnvSpec = if (isWebTargetEnabled) {
    plugins.apply(D8Plugin::class.java)
    extensions.getByType<D8EnvSpec>()
} else {
    null
}

val hostOs = when {
    System.getProperty("os.name") == "Mac OS X" -> "macos"
    System.getProperty("os.name").startsWith("Win") -> "windows"
    System.getProperty("os.name").startsWith("Linux") -> "linux"
    else -> error("Unsupported OS: ${System.getProperty("os.name")}")
}

val hostArch = when (System.getProperty("os.arch")) {
    "x86_64", "amd64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> error("Unsupported arch: ${System.getProperty("os.arch")}")
}

val hostAwtRuntimeArtifact = "org.jetbrains.skiko:skiko-awt-runtime-$hostOs-$hostArch:${skikoVersionOrUnspecified.get()}"
val hostPlatformAwtRuntimeArtifact = "org.jetbrains.skiko:skiko-platform-awt-runtime-$hostOs-$hostArch:${skikoVersionOrUnspecified.get()}"
val localAwtRuntimeJar = if (isCompositeBuild) {
    gradle.includedBuild("skiko").projectDir.resolve("skiko-platform/build/libs/skiko-runtime-for-tests.jar")
} else {
    null
}

val hostOperatingSystemFamily = when (hostOs) {
    "macos" -> OperatingSystemFamily.MACOS
    "windows" -> OperatingSystemFamily.WINDOWS
    "linux" -> OperatingSystemFamily.LINUX
    else -> error("Unsupported OS: $hostOs")
}

val hostMachineArchitecture = when (hostArch) {
    "x64" -> MachineArchitecture.X86_64
    "arm64" -> MachineArchitecture.ARM64
    else -> error("Unsupported arch: $hostArch")
}

if (project.hasProperty("skiko.version") && isExplicitCompositeBuild) {
    project.logger.warn("skiko.version property has no effect when skiko.composite.build is set")
}

fun requireSkikoVersionForPublishedArtifacts() {
    if (!isExplicitCompositeBuild && !skikoVersion.isPresent) {
        throw GradleException(
            "Missing required Gradle property: skiko.version. " +
                "Pass -Pskiko.version=<skiko-version> or use run_benchmarks.main.kts version=<skiko-version>."
        )
    }
}

if (gradle.startParameter.taskNames.any { it.referencesSkikoBenchmarkTask }) {
    requireSkikoVersionForPublishedArtifacts()
}

val skikoWasmRuntimeVariant by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, "skiko-runtime"))
    }
}

val skikoWasmRuntimeLegacy by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    if (!isCompositeBuild) {
        skikoWasmRuntimeVariant(libs.skiko.wasm.js)
        skikoWasmRuntimeVariant(libs.skiko.ganesh.wasm.js)
        skikoWasmRuntimeLegacy(libs.skiko.js.wasm.runtime)
    }
}

val unpackedWasmRuntime = layout.buildDirectory.dir("resources")

val selectedWasmRuntimeJars = providers.provider {
    if (isCompositeBuild) {
        val skikoBuildDir = gradle.includedBuild("skiko").projectDir
        setOf(
            skikoBuildDir.resolve("build/libs/skiko-wasm-0.0.0-SNAPSHOT.jar"),
            skikoBuildDir.resolve("skiko-ganesh/build/libs/skiko-wasm-0.0.0-SNAPSHOT.jar"),
        )
    } else {
        resolvePublishedWasmRuntime()
    }
}

val unpackWasmRuntime = tasks.register("unpackWasmRuntime", Copy::class) {
    into(unpackedWasmRuntime)
    exclude("META-INF/**")
    outputs.upToDateWhen { false }
    from(selectedWasmRuntimeJars.map { runtimeFiles -> runtimeFiles.map { zipTree(it) } })

    if (isCompositeBuild) {
        dependsOn(gradle.includedBuild("skiko").task(":skikoWasmJar"))
        dependsOn(gradle.includedBuild("skiko").task(":skiko-ganesh:skikoWasmJar"))
    }
}

fun resolvePublishedWasmRuntime(): Set<File> {
    val variantResult = runCatching { skikoWasmRuntimeVariant.resolve() }
    if (variantResult.isSuccess) {
        return variantResult.getOrThrow()
    }

    val legacyResult = runCatching { skikoWasmRuntimeLegacy.resolve() }
    if (legacyResult.isSuccess) {
        return legacyResult.getOrThrow()
    }

    throw GradleException(
        "Could not resolve Skiko wasm runtime for ${skikoVersion.get()}.\n" +
            "Tried skiko-runtime variant from org.jetbrains.skiko:skiko-wasm-js:${skikoVersion.get()}:\n" +
            "${variantResult.exceptionOrNull()?.message}\n" +
            "Tried legacy org.jetbrains.skiko:skiko-js-wasm-runtime:${skikoVersion.get()}:\n" +
            "${legacyResult.exceptionOrNull()?.message}"
    )
}

if (isWebTargetEnabled) {
    tasks.register<Sync>("prepareWasmJsD8Runtime") {
        group = "benchmark"
        description = "Stages the optimized Wasm executable and Skiko shell runtime for d8."
        dependsOn("wasmJsProductionExecutableCompileSync", unpackWasmRuntime)
        from(layout.buildDirectory.dir("compileSync/wasmJs/main/productionExecutable/optimized"))
        from(selectedWasmRuntimeJars.map { runtimeFiles -> runtimeFiles.map { zipTree(it) } }) {
            exclude("META-INF/**")
        }
        from("src/d8/launcher.mjs")
        from("src/d8/skiko-loader.mjs")
        into(layout.buildDirectory.dir("d8/production"))

        doLast {
            val runtimeVersion = if (isCompositeBuild) "current checkout" else skikoVersion.get()
            val runtimeDirectory = destinationDir
            val shellLoader = runtimeDirectory.resolve("skikod8.mjs")
            if (!shellLoader.isFile) {
                throw GradleException(
                    "Skiko Wasm runtime for $runtimeVersion is missing required shell loader skikod8.mjs."
                )
            }
            val coreWasm = runtimeDirectory.resolve("skiko.wasm")
            if (!coreWasm.isFile) {
                throw GradleException(
                    "Skiko Wasm runtime for $runtimeVersion is missing required core binary skiko.wasm."
                )
            }
            val ganeshWasm = runtimeDirectory.resolve("skiko-ganesh.wasm")
            if (!ganeshWasm.isFile) {
                throw GradleException(
                    "Skiko Ganesh runtime for $runtimeVersion is missing required side module skiko-ganesh.wasm."
                )
            }

            val loaderText = shellLoader.readText()
            val loaderInvocation = "loadSkikoWASM().then"
            if (!loaderText.contains(loaderInvocation)) {
                throw GradleException(
                    "Skiko shell loader for $runtimeVersion is incompatible: expected $loaderInvocation."
                )
            }
            shellLoader.writeText(
                "import { d8SkikoOptions } from './skiko-loader.mjs';\n" +
                    loaderText.replace(loaderInvocation, "loadSkikoWASM(d8SkikoOptions).then")
            )
            shellLoader.copyTo(runtimeDirectory.resolve("skiko.mjs"), overwrite = true)

            val ganesh = runtimeDirectory.resolve("skiko-ganesh.mjs")
            val extensionUrl = Regex("""new URL\(["']\./skiko-ganesh\.wasm["'],\s*import\.meta\.url\)\.href""")
            check(ganesh.isFile && extensionUrl.containsMatchIn(ganesh.readText())) {
                "Missing or incompatible skiko-ganesh.mjs for $runtimeVersion"
            }
            ganesh.writeText(
                "import { resolveSkikoPath } from './skiko-loader.mjs';\n" +
                    extensionUrl.replace(ganesh.readText()) { "resolveSkikoPath('./skiko-ganesh.wasm')" }
            )
        }
    }
}

if (isWebTargetEnabled) {
    tasks.register<WasmJsD8BenchmarkRun>("wasmJsD8BenchmarkRun") {
        group = "benchmark"
        description = "Runs supported Wasm benchmark cases sequentially in isolated d8 processes."
        dependsOn("prepareWasmJsD8Runtime", "kotlinWasmD8Setup")
        d8Executable.set(d8EnvSpec!!.executable)
        launcherFile.set(layout.buildDirectory.file("d8/production/launcher.mjs"))
        benchmarkArguments.set(
            runArguments?.split(Regex("\\s+"))?.filter { it.isNotBlank() }.orEmpty()
        )
        timeoutSeconds.set(
            providers.gradleProperty("skiko.benchmark.d8.timeoutSeconds")
                .map { it.toLong() }
                .orElse(30L * 60L)
        )
        reportDirectory.set(layout.buildDirectory.dir("benchmarks/json-reports"))
        diagnosticDirectory.set(layout.buildDirectory.dir("benchmarks/d8-logs"))
    }
}

val generateBenchmarkFontData = tasks.register("generateBenchmarkFontData") {
    group = "benchmark"
    description = "Embeds the bundled benchmark font into generated common Kotlin source."

    val fontFile = layout.projectDirectory.file("fonts/JetBrainsMono-Regular.ttf")
    val outputDir = layout.buildDirectory.dir("generated/benchmarkFont/commonMain/kotlin")
    inputs.file(fontFile).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(outputDir)

    doLast {
        val encoded = Base64.getEncoder().encodeToString(fontFile.asFile.readBytes())
        // Keep each literal well below the JVM 64 KB constant string limit.
        val chunks = encoded.chunked(32_000)
        val source = buildString {
            appendLine("// Generated by the generateBenchmarkFontData Gradle task from fonts/${fontFile.asFile.name}. Do not edit.")
            appendLine("package org.jetbrains.skiko.benchmarks")
            appendLine()
            appendLine("import kotlin.io.encoding.Base64")
            appendLine()
            appendLine("internal object BenchmarkFontData {")
            appendLine("    fun bytes(): ByteArray = Base64.decode(buildString(${encoded.length}) {")
            chunks.forEach { appendLine("        append(\"$it\")") }
            appendLine("    })")
            appendLine("}")
        }
        val targetDir = outputDir.get().asFile.resolve("org/jetbrains/skiko/benchmarks")
        targetDir.mkdirs()
        targetDir.resolve("BenchmarkFontData.kt").writeText(source)
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.dsl.KotlinJsCompile>().configureEach {
    dependsOn(unpackWasmRuntime)
}

tasks.matching { it.name == "jsProcessResources" || it.name == "wasmJsProcessResources" }.configureEach {
    dependsOn(unpackWasmRuntime)
}

configurations.matching { it.name == "jvmRuntimeClasspath" }.configureEach {
    attributes {
        attribute(
            OperatingSystemFamily.OPERATING_SYSTEM_ATTRIBUTE,
            objects.named(OperatingSystemFamily::class.java, hostOperatingSystemFamily)
        )
        attribute(
            MachineArchitecture.ARCHITECTURE_ATTRIBUTE,
            objects.named(MachineArchitecture::class.java, hostMachineArchitecture)
        )
    }
}

gradle.taskGraph.whenReady {
    if (allTasks.any { it.requiresSkikoVersion }) {
        requireSkikoVersionForPublishedArtifacts()
    }

    val appArgs = runArguments
        ?.split(" ")
        ?.filter { it.isNotBlank() }
        .orEmpty()
    val openBrowser = providers.gradleProperty("skiko.benchmark.openBrowser")
        .orElse("true")
        .get()
        .toBoolean()

    if (isWebTargetEnabled) {
        // run_benchmarks.main.kts passes the page URL via skiko.benchmark.browserUrl; Gradle
        // builds one itself only when a browser task is invoked directly with -PrunArguments.
        val urlFromScript = providers.gradleProperty("skiko.benchmark.browserUrl").orNull
        mapOf("wasmJsBrowserProductionRun" to "wasm", "jsBrowserProductionRun" to "js").forEach { (taskName, platform) ->
            tasks.named<KotlinWebpack>(taskName) {
                val url = urlFromScript ?: fallbackBrowserUrl(platform, appArgs)
                devServerProperty = devServerProperty.get().copy(open = if (openBrowser) url else false)
            }
        }
    }
}

// URLEncoder produces form encoding, while the benchmark page decodes with decodeURIComponent,
// which does not treat '+' as a space.
fun encodeUrlComponent(value: String): String =
    URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

// Mirrors browserUrlFor in run_benchmarks.main.kts. The platform parameter only labels the
// page URL; the benchmark app reads its arguments from the remaining query parameters.
fun fallbackBrowserUrl(platform: String, appArgs: List<String>): String =
    (listOf("platform=$platform") + appArgs.map { toQueryParam(it) })
        .joinToString("&", prefix = "http://localhost:8080?")

fun toQueryParam(arg: String): String {
    val separator = arg.indexOf('=')
    return if (separator == -1) {
        encodeUrlComponent(arg)
    } else {
        "${arg.substring(0, separator)}=${encodeUrlComponent(arg.substring(separator + 1))}"
    }
}

val Task.requiresSkikoVersion: Boolean
    get() = name in setOf(
        "jvmBenchmark",
        "macosBenchmark",
        "jsBrowserProductionRun",
        "jsBrowserDevelopmentRun",
        "wasmJsBrowserProductionRun",
        "wasmJsBrowserDevelopmentRun",
        "runJsBrowserAndSaveStats",
        "runWasmBrowserAndSaveStats",
        "wasmJsD8BenchmarkRun",
    )

val String.referencesSkikoBenchmarkTask: Boolean
    get() {
        val taskName = substringAfterLast(":")
        return taskName in setOf(
            "jvmBenchmark",
            "macosBenchmark",
            "jsBrowserProductionRun",
            "jsBrowserDevelopmentRun",
            "wasmJsBrowserProductionRun",
            "wasmJsBrowserDevelopmentRun",
            "runJsBrowserAndSaveStats",
            "runWasmBrowserAndSaveStats",
            "wasmJsD8BenchmarkRun",
        )
    }

kotlin {
    jvm {
        compilations.all {
            compileTaskProvider.configure {
                compilerOptions.jvmTarget.set(JvmTarget.JVM_11)
            }
        }
    }

    if (isWebTargetEnabled) {
        js {
            browser {
                commonWebpackConfig {
                    outputFileName = "skiko-benchmarks.js"
                }
            }
            binaries.executable()
        }

        wasmJs {
            browser {
                commonWebpackConfig {
                    outputFileName = "skiko-benchmarks.js"
                }
            }
            binaries.executable()
        }
    }

    if (isMacosTargetEnabled) {
        macosArm64 {
            binaries.executable {
                entryPoint = "org.jetbrains.skiko.benchmarks.main"
            }
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateBenchmarkFontData)
            dependencies {
                implementation(libs.skiko)
                implementation(libs.skiko.ganesh)
            }
        }

        val jvmMain by getting {
            dependencies {
                implementation(libs.skiko.platform)
                if (isCompositeBuild) {
                    runtimeOnly(files(localAwtRuntimeJar!!))
                } else {
                    implementation(hostAwtRuntimeArtifact)
                    implementation(hostPlatformAwtRuntimeArtifact)
                }
            }
        }

        if (isWebTargetEnabled) {
            val webMain by creating {
                dependsOn(commonMain.get())
                dependencies {
                    implementation(libs.browser)
                }
                resources.srcDirs(unpackedWasmRuntime)
            }

            jsMain {
                dependsOn(webMain)
            }

            wasmJsMain {
                dependsOn(webMain)
            }
        }
    }
}

val benchmarkServerCompilation = kotlin.targets.getByName("jvm").compilations.create("benchmarkServer") {
    defaultSourceSet {
        kotlin.srcDir("src/benchmarkServerMain/kotlin")
        dependencies {
            implementation("io.ktor:ktor-server-core-jvm:3.3.3")
            implementation("io.ktor:ktor-server-netty-jvm:3.3.3")
            implementation("io.ktor:ktor-server-cors-jvm:3.3.3")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.9.0")
        }
    }
}

tasks.register<JavaExec>("jvmBenchmark") {
    group = "benchmark"
    description = "Runs Skiko API benchmarks on the JVM target."

    val mainCompilation = kotlin.targets.getByName("jvm").compilations.getByName("main")
    dependsOn(mainCompilation.compileTaskProvider)
    if (isCompositeBuild) {
        dependsOn(gradle.includedBuild("skiko").task(":skiko-platform:skikoJvmJarForTests"))
        systemProperty(
            "skiko.library.path",
            gradle.includedBuild("skiko").projectDir.resolve("skiko-platform/build/skiko-runtime-for-tests").absolutePath
        )
    }
    classpath = files(mainCompilation.output.allOutputs, mainCompilation.runtimeDependencyFiles)
    mainClass.set("org.jetbrains.skiko.benchmarks.JvmMainKt")
    args(runArguments?.split(" ")?.filter { it.isNotBlank() }.orEmpty())
}

if (isMacosTargetEnabled) {
    tasks.register<Exec>("macosBenchmark") {
        group = "benchmark"
        description = "Runs Skiko API benchmarks on the macOS Native target."

        val macosTarget = kotlin.targets.getByName("macosArm64") as KotlinNativeTarget
        val releaseExecutable = macosTarget.binaries.getExecutable(NativeBuildType.RELEASE)
        dependsOn("linkReleaseExecutableMacosArm64")
        workingDir = projectDir
        commandLine(releaseExecutable.outputFile.absolutePath)
        args(runArguments?.split(" ")?.filter { it.isNotBlank() }.orEmpty())
    }
}

tasks.register<JavaExec>("runBenchmarkServer") {
    group = "benchmark"
    description = "Runs the local Ktor server that receives browser benchmark reports."

    val saveStatsToJSON = providers.gradleProperty("benchmarkServer.saveStatsToJSON").orElse("true")
    val serverToken = providers.gradleProperty("benchmarkServer.serverToken")
    val port = providers.gradleProperty("benchmarkServer.port").orElse("8090")
    dependsOn(benchmarkServerCompilation.compileTaskProvider)
    classpath = files(benchmarkServerCompilation.output.allOutputs, benchmarkServerCompilation.runtimeDependencyFiles)
    mainClass.set("org.jetbrains.skiko.benchmarks.BenchmarkServerMainKt")

    doFirst {
        args(
            "saveStatsToJSON=${saveStatsToJSON.get()}",
            "serverToken=${serverToken.get()}",
            "port=${port.get()}"
        )
    }
}

fun registerBrowserAndSaveStatsTask(taskName: String, platform: String) {
    tasks.register(taskName) {
        group = "benchmark"
        description = "Runs $platform browser benchmarks through run_benchmarks.main.kts."

        doLast {
            val script = projectDir.resolve("run_benchmarks.main.kts")
            val scriptArgs = mutableListOf(
                script.absolutePath,
                platform,
                "version=${skikoVersion.get()}"
            )
            if (isCompositeBuild) {
                scriptArgs += "skiko.composite.build=1"
                scriptArgs += "skiko.wasm.enabled=true"
                scriptArgs += "skiko.awt.enabled=true"
            }
            scriptArgs += runArguments?.split(" ")?.filter { it.isNotBlank() }.orEmpty()

            val process = ProcessBuilder(scriptArgs).directory(projectDir).inheritIO().start()

            val exitCode = process.waitFor()
            if (exitCode != 0) {
                throw GradleException("run_benchmarks.main.kts failed with exit code $exitCode")
            }
        }
    }
}

registerBrowserAndSaveStatsTask("runWasmBrowserAndSaveStats", "wasm")
registerBrowserAndSaveStatsTask("runJsBrowserAndSaveStats", "js")
