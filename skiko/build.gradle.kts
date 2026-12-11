@file:OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalWasmDsl::class)

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.kotlin.dsl.withType
import org.jetbrains.compose.internal.publishing.MavenCentralProperties
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinJsCompile
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin
import org.jetbrains.skiko.build.configuration.WasmImportsGeneratorCompilerPluginSupportPlugin
import org.jetbrains.skiko.build.configuration.WasmImportsGeneratorForTestCompilerPluginSupportPlugin
import org.jetbrains.skiko.build.configuration.configureGenerateSymbolsList
import org.jetbrains.skiko.build.configuration.configureIOSTestsWithMetal
import org.jetbrains.skiko.build.configuration.configureKotlinCompilerOptions
import org.jetbrains.skiko.build.configuration.configureNativeTarget
import org.jetbrains.skiko.build.configuration.configureSignAndPublishDependencies
import org.jetbrains.skiko.build.configuration.configureWasmMainModuleSideModuleInputs
import org.jetbrains.skiko.build.configuration.createSkikoJvmJarTask
import org.jetbrains.skiko.build.configuration.declareWasmTasks
import org.jetbrains.skiko.build.configuration.generateVersion
import org.jetbrains.skiko.build.configuration.jvmRequiredSymbolsFor
import org.jetbrains.skiko.build.configuration.provideWasmTestResources
import org.jetbrains.skiko.build.configuration.setupImportsGeneratorPlugin
import org.jetbrains.skiko.build.configuration.setupJvmTestTask
import org.jetbrains.skiko.build.configuration.wasmSideModulesFor
import org.jetbrains.skiko.build.context.SkikoModuleKind
import org.jetbrains.skiko.build.context.SkikoProjectContext
import org.jetbrains.skiko.build.context.androidMainSourceSet
import org.jetbrains.skiko.build.context.awtMainSourceSet
import org.jetbrains.skiko.build.context.awtTestSourceSet
import org.jetbrains.skiko.build.context.declareSkiaTasks
import org.jetbrains.skiko.build.context.jvmMainSourceSet
import org.jetbrains.skiko.build.context.jvmTestSourceSet
import org.jetbrains.skiko.build.context.registerOrGetSkiaDirProvider
import org.jetbrains.skiko.build.context.skikoSourceSetHierarchyTemplate
import org.jetbrains.skiko.build.context.supportAndroid
import org.jetbrains.skiko.build.context.supportAnyNative
import org.jetbrains.skiko.build.context.supportAwt
import org.jetbrains.skiko.build.context.supportNativeIosArm64
import org.jetbrains.skiko.build.context.supportNativeIosSimulatorArm64
import org.jetbrains.skiko.build.context.supportNativeIosX64
import org.jetbrains.skiko.build.context.supportNativeLinux
import org.jetbrains.skiko.build.context.supportNativeMac
import org.jetbrains.skiko.build.context.supportNativeTvosArm64
import org.jetbrains.skiko.build.context.supportNativeTvosSimulatorArm64
import org.jetbrains.skiko.build.context.supportNativeTvosX64
import org.jetbrains.skiko.build.context.supportWeb
import org.jetbrains.skiko.build.context.wasmJsTest
import org.jetbrains.skiko.build.context.webMainSourceSet
import org.jetbrains.skiko.build.context.webTestSourceSet
import org.jetbrains.skiko.build.cpp.BuildLocalSkiaTask
import org.jetbrains.skiko.build.cpp.CompileSkikoCppTask
import org.jetbrains.skiko.build.cpp.CompileSkikoObjCTask
import org.jetbrains.skiko.build.cpp.findWindowsSdkPaths
import org.jetbrains.skiko.build.dependencies.SkikoDependencyScope
import org.jetbrains.skiko.build.dependencies.registerAdditionalLibraries
import org.jetbrains.skiko.build.publishing.declarePublications
import org.jetbrains.skiko.build.utils.Arch
import org.jetbrains.skiko.build.utils.OS
import org.jetbrains.skiko.build.utils.SkikoArtifacts
import org.jetbrains.skiko.build.utils.SkikoProperties
import org.jetbrains.skiko.build.utils.hostOs
import org.jetbrains.skiko.build.utils.joinToTitleCamelCase
import org.jetbrains.skiko.build.utils.wasmImports

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library") apply false
    org.jetbrains.dokka
    `maven-publish`
    signing
    org.gradle.crypto.checksum
    org.jetbrains.kotlinx.benchmark
}

if (supportAndroid) {
    apply(plugin = "com.android.kotlin.multiplatform.library")
}

apply<WasmImportsGeneratorCompilerPluginSupportPlugin>()
apply<WasmImportsGeneratorForTestCompilerPluginSupportPlugin>()

val skiko = SkikoProperties(rootProject)
val buildType = skiko.buildType
val targetOs = hostOs
val targetArch = skiko.targetArch
val skikoArtifacts = SkikoArtifacts()

val coreDependencies: SkikoDependencyScope.() -> Unit = {
    targets {
        all {
            staticSkiaLibs(
                "skia",
                "svg",
                "skparagraph",
                "skshaper",
                "skunicode_core",
                "harfbuzz",
                "skresources",
                "png",
                "jpeg",
                "webp",
                "webp_sse41",
                "zlib",
                "expat",
            )
        }
        jvm {
            macos {
                // The Apple unicode backend replaces full ICU on Apple platforms; the small
                // ICU bidi subset it depends on is in icu_bidi.
                staticSkiaLibs("piex", "dng_sdk", "skunicode_apple", "icu_bidi")
                linkFlags("-lobjc")
                frameworks(
                    "AppKit",
                    "CoreFoundation",
                    "CoreGraphics",
                    "CoreServices",
                    "CoreText",
                    "Foundation",
                    "IOKit",
                    "QuartzCore",  // for CoreAnimation
                )
            }

            windows {
                staticSkiaLibs("skunicode_icu", "icu")
                    x64 {
                        // m151 SkSL adopted Chromium's raw_ptr<T> (BackupRefPtr/MiraclePtr), which is
                        // active on Windows x64 (no-op elsewhere). skia.lib now references partition_alloc
                        // and raw_ptr symbols that live in these split-out static libs, so link them.
                        // allocator_shim is intentionally omitted: it overrides global malloc and is not
                        // referenced by skia.
                        staticSkiaLibs("raw_ptr", "allocator_core", "allocator_base")
                    }
            }

            linux {
                staticSkiaLibs("skunicode_icu", "icu")
                // Hack to fix problem with linker not always finding certain declarations.
                directStaticSkiaLibs(
                    "skia",
                    "skunicode_core",
                    "skunicode_icu",
                    "skshaper",
                )
                dynamicSystemLibs("X11", "fontconfig")
            }

            android {
                staticSkiaLibs("skunicode_icu", "icu")
                // Hack to fix problem with linker not always finding certain declarations.
                directStaticSkiaLibs("skia")
            }
        }
        native {
            staticSkiaLibs(
                "piex",
                "dng_sdk",
            )

            linux {
                staticSkiaLibs("skunicode_icu", "icu")
                // Hack to fix problem with linker not always finding certain declarations.
                directStaticSkiaLibs(
                    "skshaper",
                    "skunicode_core",
                    "skunicode_icu",
                    "skia"
                )
                dynamicSystemLibs("fontconfig")
            }

            macos {
                staticSkiaLibs("skunicode_apple", "icu_bidi")
                frameworks(
                    "CoreGraphics",
                    "CoreText",
                    "CoreServices",
                    "CoreFoundation",
                )
            }

            ios {
                staticSkiaLibs("skunicode_apple", "icu_bidi")
                frameworks(
                    "CoreGraphics",
                    "CoreText",
                    "UIKit",
                    "CoreFoundation",
                )
            }

            tvos {
                staticSkiaLibs("skunicode_apple", "icu_bidi")
                frameworks(
                    "CoreGraphics",
                    "CoreText",
                    "UIKit",
                    "CoreFoundation",
                )
            }
        }
        wasm {
            staticSkiaLibs(
                "bentleyottmann",
                "freetype2",
                "jpeg12",
                "jpeg16",
                "wuffs",
                "skcms",
                "brotli",
                "skunicode_icu",
                "icu",
            )
            linkFlags(
                "-s", "MAIN_MODULE=2",
                "-s", "DYNAMIC_EXECUTION=0",
                "-s", "AUTOLOAD_DYLIBS=0",
                "-s", "MAX_WEBGL_VERSION=2",
                "-s", "MIN_WEBGL_VERSION=2",
                "-s", "MODULARIZE=1",
                "-s", "EXPORT_ES6=1",
                "-s", "EXPORT_NAME=loadSkikoWASM",
                "-s", "EXPORTED_RUNTIME_METHODS=\"[GL, wasmExports, loadWebAssemblyModule, preloadedWasm, loadDynamicLibrary, LDSO, HEAPU8]\"",
                "-s", "STACK_SIZE=1048576", // 1 MB
                "--bind",
            )
        }
    }
}

val skikoProjectContext = SkikoProjectContext(
    project = project,
    skiko = skiko,
    kotlin = kotlin,
    kind = SkikoModuleKind.CORE,
    artifacts = skikoArtifacts,
    windowsSdkPathProvider = {
        findWindowsSdkPaths(gradle, targetArch)
    },
    additionalRuntimeLibraries = emptyList(),
    configureDependencies = coreDependencies
)

allprojects {
    group = SkikoArtifacts.DEFAULT_GROUP_ID
    version = skiko.deployVersion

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
}

kotlin {
    applyHierarchyTemplate(skikoSourceSetHierarchyTemplate)
    skikoProjectContext.declareSkiaTasks()

    if (supportAwt) {
        jvm("awt") {
            generateVersion(targetOs, targetArch, skiko)
        }
    }

    if (supportAndroid) {
        targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
            namespace = "org.jetbrains.skiko"
            compileSdk = 35
            minSdk = 24
            withJava()
            withHostTest {}
        }
    }


    if (supportWeb) {
        skikoProjectContext.declareWasmTasks()

        js {
            outputModuleName.set("skiko-kjs") // override the name to avoid name collision with a different skiko.js file
            browser {
                testTask {
                    useKarma {
                        useChromeHeadless()
                        useConfigDirectory(project.projectDir.resolve("karma.config.d").resolve("js"))
                    }
                }
            }
            binaries.executable()
            generateVersion(OS.Wasm, Arch.Wasm, skiko)

            val test by compilations.getting

            project.tasks.named<Copy>(test.processResourcesTaskName) {
                dependsOn(test.compileTaskProvider, tasks["compileTestKotlinWasmJs"])
            }

            setupImportsGeneratorPlugin(
                skikoArtifacts.artifactIdPrefix,
                isSideModule = skikoProjectContext.kind == SkikoModuleKind.EXTENSION
            )
        }


        @OptIn(ExperimentalWasmDsl::class)
        wasmJs {
            outputModuleName.set("skiko-kjs-wasm") // override the name to avoid name collision with a different skiko.js file
            browser {
                testTask {
                    useKarma {
                        useChromeHeadless()
                        useConfigDirectory(project.projectDir.resolve("karma.config.d").resolve("wasm"))
                    }
                }
            }
            generateVersion(OS.Wasm, Arch.Wasm, skiko)

            val test by compilations.getting

            project.tasks.named<Copy>(test.processResourcesTaskName) {
                dependsOn(test.compileTaskProvider, tasks["compileTestKotlinJs"])
            }

            setupImportsGeneratorPlugin(
                skikoArtifacts.artifactIdPrefix,
                isSideModule = false
            )
        }
    }

    if (supportNativeMac) {
        skikoProjectContext.configureNativeTarget(OS.MacOS, Arch.X64, macosX64())
        skikoProjectContext.configureNativeTarget(OS.MacOS, Arch.Arm64, macosArm64())
    }
    if (supportNativeLinux) {
        skikoProjectContext.configureNativeTarget(OS.Linux, Arch.X64, linuxX64())
        skikoProjectContext.configureNativeTarget(OS.Linux, Arch.Arm64, linuxArm64())
    }
    if (supportNativeIosArm64) {
        skikoProjectContext.configureNativeTarget(OS.IOS, Arch.Arm64, iosArm64())
    }
    if (supportNativeIosSimulatorArm64) {
        skikoProjectContext.configureNativeTarget(OS.IOS, Arch.Arm64, iosSimulatorArm64())
    }
    if (supportNativeIosX64) {
        skikoProjectContext.configureNativeTarget(OS.IOS, Arch.X64, iosX64())
    }
    if (supportNativeTvosArm64) {
        skikoProjectContext.configureNativeTarget(OS.TVOS, Arch.Arm64, tvosArm64())
    }
    if (supportNativeTvosSimulatorArm64) {
        skikoProjectContext.configureNativeTarget(OS.TVOS, Arch.Arm64, tvosSimulatorArm64())
    }
    if (supportNativeTvosX64) {
        skikoProjectContext.configureNativeTarget(OS.TVOS, Arch.X64, tvosX64())
    }

    sourceSets.commonMain.dependencies {
        implementation(kotlin("stdlib"))
        implementation(libs.coroutines.core)
    }

    sourceSets.commonTest.dependencies {
        implementation(kotlin("test"))
        implementation(kotlin("test-annotations-common"))
        implementation(project(":test-utils"))
    }

    skikoProjectContext.jvmMainSourceSet?.dependencies {
        implementation(kotlin("stdlib"))
        implementation(libs.coroutines.core.jvm)
    }

    skikoProjectContext.webMainSourceSet?.dependencies {
        implementation(libs.kotlinx.browser)
    }

    skikoProjectContext.awtMainSourceSet?.dependencies {
        implementation(libs.jetbrainsRuntime.api)
    }

    skikoProjectContext.awtTestSourceSet?.dependencies {
        implementation(libs.kotlinx.benchmark.runtime)
    }

    skikoProjectContext.androidMainSourceSet?.dependencies {
        implementation(libs.coroutines.android)
    }

    if (supportAndroid && supportAwt) {
        sourceSets.named("androidMain") {
            dependsOn(sourceSets.getByName("jvmMain"))
        }
    }

    skikoProjectContext.jvmTestSourceSet?.dependencies {
        implementation(libs.coroutines.test)
        implementation(kotlin("test-junit"))
        implementation(kotlin("test"))
    }

    skikoProjectContext.webTestSourceSet?.apply {
        resources.srcDirs(
            tasks.named("optimizeWasm"), wasmImports
        )
    }

    skikoProjectContext.wasmJsTest?.dependencies {
        implementation(kotlin("test-wasm-js"))
    }

    if (supportAnyNative) {
        configureIOSTestsWithMetal(project)
    }
}

/**
 * Setup JVM benchmarks
 */
if (supportAwt) {
    benchmark {
        targets.register("awtTest")
    }

    /* Ensure that the benchmark task has the same classpath as the regular test task */
    tasks.withType<JavaExec>().named { it == "awtTestBenchmark" }.configureEach {
        classpath = project.files({ tasks.withType<Test>().named("awtTest").get().classpath })
    }
}


if (supportAndroid) {
    val os = OS.Android
    kotlin.targets.getByName("android").generateVersion(os, Arch.Arm64, skiko)
    val skikoAndroidArtifact by project.tasks.registering(Jar::class) {
        archiveBaseName.set("skiko-android")
        from(kotlin.targets.getByName("android").compilations.getByName("main").output.allOutputs)
    }
    for (arch in arrayOf(Arch.X64, Arch.Arm64)) {
        skikoProjectContext.createSkikoJvmJarTask(os, arch, skikoAndroidArtifact)
    }

    tasks.withType<JavaCompile>().configureEach {
        if (name.startsWith("compileAndroid") && name.endsWith("JavaWithJavac")) {
            sourceCompatibility = JavaVersion.VERSION_11.toString()
            targetCompatibility = JavaVersion.VERSION_11.toString()
        }
    }
}

if (supportAwt) {
    val skikoAwtJarForTests by project.tasks.registering(Jar::class) {
        archiveBaseName.set("skiko-awt-test")
        from(kotlin.jvm("awt").compilations["main"].output.allOutputs)
    }
    skikoProjectContext.setupJvmTestTask(skikoAwtJarForTests, targetOs, targetArch)
}

afterEvaluate {
    tasks.named("clean").configure {
        doLast {
            delete(skiko.dependenciesDir)
            delete(project.file("src/jvmMain/java"))
        }
    }
}

fun configureSymbolsFor(os: OS, arch: Arch) {
    val suffix = joinToTitleCamelCase(os.id, arch.id)
    val skiaBindingsDir = skikoProjectContext.registerOrGetSkiaDirProvider(os, arch)
    val coreCompile = tasks.named<CompileSkikoCppTask>("compileJvmBindings$suffix")
    val coreObjcCompile = if (os.isMacOs) tasks.named<CompileSkikoObjCTask>("objcCompile$suffix") else null
    val requiredSymbols = skikoProjectContext.jvmRequiredSymbolsFor(os, arch)
    dependencies.add(requiredSymbols.name, project(":skiko-skottie"))
    dependencies.add(requiredSymbols.name, project(":skiko-platform"))
    dependencies.add(requiredSymbols.name, project(":skiko-ganesh"))
    if (os != OS.Android && supportAwt) {
        dependencies.add(requiredSymbols.name, project(":skiko-graphite"))
    }
    val requiredSymbolFiles = files(requiredSymbols)

    skikoProjectContext.configureGenerateSymbolsList(
        os, arch, skiaBindingsDir, coreCompile, coreObjcCompile, requiredSymbolFiles
    )

    tasks.named("linkJvmBindings$suffix") {
        dependsOn("generateSymbolsList$suffix")
    }
}

if (supportAwt) {
    afterEvaluate {
        configureSymbolsFor(targetOs, targetArch)

        if (targetOs == OS.MacOS && targetArch == Arch.Arm64) {
            configureSymbolsFor(OS.MacOS, Arch.X64)
        }
    }
}

if (supportAndroid) {
    afterEvaluate {
        for (arch in arrayOf(Arch.X64, Arch.Arm64)) {
            configureSymbolsFor(OS.Android, arch)
        }
    }
}

if (supportWeb) {
    skikoProjectContext.provideWasmTestResources()

    val linkWasmSideModules = skikoProjectContext.wasmSideModulesFor("linkWasm").also {
        dependencies.add(it.name, project(":skiko-ganesh"))
        dependencies.add(it.name, project(":skiko-skottie"))
    }
    val linkWasmD8SideModules = skikoProjectContext.wasmSideModulesFor("linkWasmD8WithES6").also {
        dependencies.add(it.name, project(":skiko-ganesh"))
        dependencies.add(it.name, project(":skiko-skottie"))
    }
    skikoProjectContext.configureWasmMainModuleSideModuleInputs(
        linkWasmSideModules,
        linkWasmD8SideModules,
    )
}

skikoProjectContext.declarePublications()

val mavenCentral = MavenCentralProperties(project)
if (skiko.isTeamcityCIBuild || mavenCentral.signArtifacts) {
    signing {
        sign(publishing.publications)
        useInMemoryPgpKeys(mavenCentral.signArtifactsKey.get(), mavenCentral.signArtifactsPassword.get())
    }
    configureSignAndPublishDependencies()
}

tasks.withType<AbstractTestTask> {
    testLogging {
        events("FAILED", "SKIPPED")
        exceptionFormat = TestExceptionFormat.FULL
        showStandardStreams = true
        showStackTraces = true
    }
}

project.tasks.withType<KotlinJsCompile>().configureEach {
    compilerOptions.freeCompilerArgs.addAll(listOf(
        "-Xwasm-enable-array-range-checks", "-Xir-dce=true", "-Xskip-prerelease-check",
    ))
}

// Local Skia build tasks
tasks.register<BuildLocalSkiaTask>("prepareLocalSkiaBuild") {
    group = "skia"
    description = "Build Skia binaries locally (without publishing Skiko)"

    skiaVersion.set(provider { skiko.skiaVersionFromEnvOrProperties })
    skiaTarget.set(provider { skiko.skiaTarget })
    buildType.set(skiko.buildType)

    val skiaRepoDir = skiko.skiaRepoDir
    if (skiaRepoDir != null) {
        this.skiaRepoDir.set(skiaRepoDir)
    } else {
        this.skiaRepoDir.set(project.file("skia"))
    }

    skikoTargetFlags.set(provider {
        skiko.skiaTarget.getGradleFlags(skiko.targetArch)
    })
}

tasks.register("printSkiaVersion") {
    group = "skia"
    description = "Print resolved Skia version"
    doLast {
        println(skiko.skiaVersionFromEnvOrProperties)
    }
}

configureKotlinCompilerOptions()
