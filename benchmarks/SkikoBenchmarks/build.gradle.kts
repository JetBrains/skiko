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
import java.net.URLEncoder
import java.util.Base64

plugins {
    kotlin("multiplatform")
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

val unpackWasmRuntime = tasks.register("unpackWasmRuntime", Copy::class) {
    into(unpackedWasmRuntime)
    exclude("META-INF/**")
    outputs.upToDateWhen { false }
    from(providers.provider {
        val runtimeFiles = if (isCompositeBuild) {
            val skikoBuildDir = gradle.includedBuild("skiko").projectDir
            files(
                skikoBuildDir.resolve("build/libs/skiko-wasm-0.0.0-SNAPSHOT.jar"),
                skikoBuildDir.resolve("skiko-ganesh/build/libs/skiko-wasm-0.0.0-SNAPSHOT.jar"),
            )
        } else {
            resolvePublishedWasmRuntime()
        }

        runtimeFiles.map { zipTree(it) }
    })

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
