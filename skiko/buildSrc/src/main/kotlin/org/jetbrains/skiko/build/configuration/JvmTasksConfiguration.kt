package org.jetbrains.skiko.build.configuration

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.Usage
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.testing.Test
import org.gradle.crypto.checksum.Checksum
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.project
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.jetbrains.skiko.build.context.SkikoModuleKind
import org.jetbrains.skiko.build.context.SkikoProjectContext
import org.jetbrains.skiko.build.context.jvmTestSourceSet
import org.jetbrains.skiko.build.context.registerOrGetSkiaDirProvider
import org.jetbrains.skiko.build.cpp.CompileSkikoCppTask
import org.jetbrains.skiko.build.cpp.CompileSkikoObjCTask
import org.jetbrains.skiko.build.cpp.LinkSkikoTask
import org.jetbrains.skiko.build.cpp.runPkgConfig
import org.jetbrains.skiko.build.dependencies.AdditionalRuntimeLibrary
import org.jetbrains.skiko.build.dependencies.TargetEnv
import org.jetbrains.skiko.build.signing.SealAndSignSharedLibraryTask
import org.jetbrains.skiko.build.symbols.GenerateRequiredSymbolsTask
import org.jetbrains.skiko.build.symbols.GenerateSymbolsListTask
import org.jetbrains.skiko.build.utils.Arch
import org.jetbrains.skiko.build.utils.OS
import org.jetbrains.skiko.build.utils.SkiaBuildType
import org.jetbrains.skiko.build.utils.compilerForTarget
import org.jetbrains.skiko.build.utils.dynamicLibExt
import org.jetbrains.skiko.build.utils.hostArch
import org.jetbrains.skiko.build.utils.hostOs
import org.jetbrains.skiko.build.utils.joinToTitleCamelCase
import org.jetbrains.skiko.build.utils.linkerForTarget
import org.jetbrains.skiko.build.utils.projectDirs
import org.jetbrains.skiko.build.utils.registerSkikoTask
import org.jetbrains.skiko.build.utils.targetId

private val jvmTargetOsAttribute =
    Attribute.of("org.jetbrains.skiko.jvm.target-os", String::class.java)

private val jvmTargetArchAttribute =
    Attribute.of("org.jetbrains.skiko.jvm.target-arch", String::class.java)

private const val REQUIRED_SYMBOLS_USAGE = "skiko-required-symbols"
private const val JVM_LINKED_LIBRARY_USAGE = "skiko-jvm-linked-library"
private const val JVM_RUNTIME_JAR_USAGE = "skiko-jvm-runtime-jar"

fun SkikoProjectContext.createChecksumsTask(
    targetOs: OS,
    targetArch: Arch,
    fileToChecksum: Provider<File>,
) = project.registerSkikoTask<Checksum>("createChecksums", targetOs, targetArch) {
    inputFiles.setFrom(project.files(fileToChecksum))
    checksumAlgorithm.set(Checksum.Algorithm.SHA256)
    outputDirectory.set(project.layout.buildDirectory.dir("checksums-${targetId(targetOs, targetArch)}"))
}

private fun Project.configureTargetJvmAttributes(
    configuration: Configuration,
    targetOs: OS,
    targetArch: Arch,
    usage: String,
) {
    configuration.attributes {
        attribute(jvmTargetOsAttribute, targetOs.name)
        attribute(jvmTargetArchAttribute, targetArch.name)
        attribute(
            Usage.USAGE_ATTRIBUTE,
            objects.named(Usage::class.java, usage)
        )
    }
}

fun SkikoProjectContext.jvmLinkedLibraryFor(
    targetOs: OS,
    targetArch: Arch,
    configurationNamePrefix: String = "jvmLinkedLibrary",
): Configuration = with(project) {
    configurations.create("$configurationNamePrefix${joinToTitleCamelCase(targetOs.id, targetArch.id)}") {
        isCanBeConsumed = false
        isCanBeResolved = true

        configureTargetJvmAttributes(this, targetOs, targetArch, JVM_LINKED_LIBRARY_USAGE)
    }
}

fun SkikoProjectContext.jvmRequiredSymbolsFor(
    targetOs: OS,
    targetArch: Arch,
): Configuration = with(project) {
    configurations.create("jvmRequiredSymbols${joinToTitleCamelCase(targetOs.id, targetArch.id)}") {
        isCanBeConsumed = false
        isCanBeResolved = true

        configureTargetJvmAttributes(this, targetOs, targetArch, REQUIRED_SYMBOLS_USAGE)
    }
}

private fun SkikoProjectContext.configureRequiredSymbolsElements(
    targetOs: OS,
    targetArch: Arch,
    generateRequiredSymbols: TaskProvider<GenerateRequiredSymbolsTask>
) = with(project) {
    configurations.create("jvmRequiredSymbolsElements${joinToTitleCamelCase(targetOs.id, targetArch.id)}") {
        isCanBeConsumed = true
        isCanBeResolved = false

        configureTargetJvmAttributes(this, targetOs, targetArch, REQUIRED_SYMBOLS_USAGE)

        outgoing.artifact(generateRequiredSymbols.flatMap { it.outputFile })
    }
}

private fun SkikoProjectContext.configureJvmLinkedLibraryElements(
    targetOs: OS,
    targetArch: Arch,
    linkTask: TaskProvider<LinkSkikoTask>,
) = with(project) {
    configurations.create("jvmLinkedLibraryElements${joinToTitleCamelCase(targetOs.id, targetArch.id)}") {
        isCanBeConsumed = true
        isCanBeResolved = false

        configureTargetJvmAttributes(this, targetOs, targetArch, JVM_LINKED_LIBRARY_USAGE)
        outgoing.artifact(linkTask.flatMap { it.outDir })
    }
}

fun SkikoProjectContext.jvmRuntimeJarFor(
    targetOs: OS,
    targetArch: Arch,
): Configuration = with(project) {
    configurations.create("jvmRuntimeJar${joinToTitleCamelCase(targetOs.id, targetArch.id)}") {
        isCanBeConsumed = false
        isCanBeResolved = true

        configureTargetJvmAttributes(this, targetOs, targetArch, JVM_RUNTIME_JAR_USAGE)
    }
}

private fun SkikoProjectContext.configureJvmRuntimeJarElements(
    targetOs: OS,
    targetArch: Arch,
    runtimeJar: TaskProvider<Jar>,
) = with(project) {
    configurations.create("jvmRuntimeJarElements${joinToTitleCamelCase(targetOs.id, targetArch.id)}") {
        isCanBeConsumed = true
        isCanBeResolved = false

        configureTargetJvmAttributes(this, targetOs, targetArch, JVM_RUNTIME_JAR_USAGE)
        outgoing.artifact(runtimeJar.flatMap { it.archiveFile })
    }
}

private fun SkikoProjectContext.createGenerateRequiredSymbolsTask(
    targetOs: OS,
    targetArch: Arch,
    skiaJvmBindingsDir: Provider<File>,
    compileTask: TaskProvider<CompileSkikoCppTask>
) = project.registerSkikoTask<GenerateRequiredSymbolsTask>("generateRequiredJvmSymbols", targetOs, targetArch) {
    this.targetOs.set(targetOs)
    this.symbolExtractorCommand.set(
        when (targetOs) {
            OS.Android -> project.androidLlvmNm().map { listOf(it) }
            OS.Windows -> project.provider { listOf(windowsSdkPaths.dumpbin.absolutePath) }
            else -> project.provider { listOf("nm") }
        }
    )

    dependsOn(compileTask)
    objectFiles.from(compileTask.map {
        it.outDir.get().asFile.walk()
            .filter { file -> file.name.endsWith(".o") || file.name.endsWith(".obj") }
            .toList()
    })

    val target = targetId(targetOs, targetArch)
    val skiaBinSubdir = "out/${buildType.id}-$target"
    val skiaBinDir = skiaJvmBindingsDir.map { it.resolve(skiaBinSubdir).absolutePath }
    val binaryInputs = skiaBinDir.map {
        resolveBinaryInputs(targetOs, targetArch, TargetEnv.JVM, it)
    }
    libs.from(project.files(binaryInputs.map { it.staticArchivePaths + it.directStaticArchivePaths }))
    outputFile.set(project.layout.buildDirectory.file("jvm-required-symbols/$target/required-symbols.txt"))
}

fun SkikoProjectContext.provideJvmRequiredSymbols(
    targetOs: OS,
    targetArch: Arch,
) {
    val suffix = joinToTitleCamelCase(targetOs.id, targetArch.id)
    val skiaJvmBindingsDir = registerOrGetSkiaDirProvider(targetOs, targetArch)
    val compileTask = project.tasks.named<CompileSkikoCppTask>("compileJvmBindings$suffix")
    val requiredSymbols = createGenerateRequiredSymbolsTask(targetOs, targetArch, skiaJvmBindingsDir, compileTask)
    configureRequiredSymbolsElements(targetOs, targetArch, requiredSymbols)
}

fun SkikoProjectContext.createCompileJvmBindingsTask(
    targetOs: OS,
    targetArch: Arch,
    skiaJvmBindingsDir: Provider<File>
) = project.registerSkikoTask<CompileSkikoCppTask>("compileJvmBindings", targetOs, targetArch) {
    // Prefer 'java.home' system property to simplify overriding from Intellij.
    // When used from command-line, it is effectively equal to JAVA_HOME.
    if (JavaVersion.current() < JavaVersion.VERSION_17) {
        error("JDK 17+ is required, but Gradle JVM is ${JavaVersion.current()}. " +
                "Check JAVA_HOME (CLI) or Gradle settings (Intellij).")
    }
    val jdkHome = File(System.getProperty("java.home") ?: error("'java.home' is null"))
    dependsOn(skiaJvmBindingsDir)
    buildTargetOS.set(targetOs)
    buildTargetArch.set(targetArch)
    buildSuffix.set("jvm")
    buildVariant.set(buildType)

    val srcDirs = projectDirs(
        "src/commonMain/cpp/common",
        "src/jvmMain/cpp/common",
        "src/awtMain/cpp/common",
        "src/awtMain/cpp/${targetOs.id}",
    ) + if (skiko.includeTestHelpers) projectDirs("src/jvmTest/cpp") else emptyList()
    sourceRoots.set(srcDirs)
    if (kind == SkikoModuleKind.EXTENSION) {
        // Sources that exist only for extension modules (everything that links against the core library),
        // kept in the core module's `cpp/extension/<os>` so they are not compiled into core itself.
        // Windows: the delay-load hook that makes an extension resolve core from its own directory.
        val extensionSources = project.rootProject.layout.projectDirectory.dir("src/jvmMain/cpp/extension/${targetOs.id}")
        if (extensionSources.asFile.isDirectory) sourceRoots.add(extensionSources)
    }
    if (targetOs != OS.Android) includeHeadersNonRecursive(jdkHome.resolve("include"))
    val skiaDir = skiaJvmBindingsDir.get()
    includeHeadersNonRecursive(skiaHeadersDirs(skiaDir))
    val projectDir = project.projectDir
    includeHeadersNonRecursive(projectDir.resolve("src/awtMain/cpp/include"))
    includeHeadersNonRecursive(projectDir.resolve("src/jvmMain/cpp/common"))
    includeHeadersNonRecursive(projectDir.resolve("src/jvmMain/cpp/include"))
    includeHeadersNonRecursive(projectDir.resolve("src/commonMain/cpp/common/include"))
    if (kind == SkikoModuleKind.EXTENSION) {
        val coreProjectDir = project.rootProject.projectDir
        includeHeadersNonRecursive(coreProjectDir.resolve("src/awtMain/cpp/include"))
        includeHeadersNonRecursive(coreProjectDir.resolve("src/jvmMain/cpp/common"))
        includeHeadersNonRecursive(coreProjectDir.resolve("src/jvmMain/cpp/include"))
        includeHeadersNonRecursive(coreProjectDir.resolve("src/commonMain/cpp/common/include"))
    }

    compiler.set(compilerForTarget(targetOs, targetArch))

    val osFlags: Array<String>
    when (targetOs) {
        OS.MacOS -> {
            compiler.set(project.appleToolchainExecutableOrDefault("clang++", compiler.get()))
            includeHeadersNonRecursive(jdkHome.resolve("include/darwin"))
            osFlags = arrayOf(
                *project.appleMacOsSdkFlags().toTypedArray(),
                *targetOs.clangFlags,
                *buildType.clangFlags,
                "-arch", if (targetArch == Arch.Arm64) "arm64" else "x86_64",
                "-fPIC",
                "-stdlib=libc++",
                "-fvisibility=hidden",
                "-fvisibility-inlines-hidden"
            )
        }
        OS.Linux -> {
            includeHeadersNonRecursive(jdkHome.resolve("include/linux"))
            includeHeadersNonRecursive(runPkgConfig("dbus-1"))
            val archFlags = when (targetArch) {
                Arch.X86 -> arrayOf("-m32")
                Arch.Arm64 -> arrayOf(
                    // Always inline atomics for ARM64 to prevent linking incompatibility issues after updating GCC to 10
                    "-mno-outline-atomics",
                )
                else -> emptyArray()
            }
            osFlags = arrayOf(
                *buildType.clangFlags,
                "-DGL_GLEXT_PROTOTYPES",
                "-fPIC",
                "-fno-rtti",
                "-fno-exceptions",
                "-fvisibility=hidden",
                "-fvisibility-inlines-hidden",
                "-fdata-sections",
                "-ffunction-sections",
                *archFlags,
            )
        }
        OS.Windows -> {
            includeHeadersNonRecursive(windowsSdkPaths.includeDirs)
            includeHeadersNonRecursive(jdkHome.resolve("include/win32"))
            includeHeadersNonRecursive(skiaDir.resolve("third_party/externals/angle2/include"))
            includeHeadersNonRecursive(skiaDir.resolve("include/gpu"))
            includeHeadersNonRecursive(skiaDir.resolve("src/gpu"))
            val targetArgs = when (targetArch) {
                Arch.X86 -> arrayOf("/clang:--target=i686-pc-windows-msvc")
                Arch.Arm64 -> arrayOf("/clang:--target=arm64-windows")
                else -> emptyArray()
            }
            osFlags = arrayOf(
                "/nologo",
                *buildType.winCompilerFlags,
                "/utf-8",
                "/GR-", // no-RTTI.
                "/FS", // Due to an error when building in Teamcity. https://docs.microsoft.com/en-us/cpp/build/reference/fs-force-synchronous-pdb-writes
                *targetArgs,
            )
        }
        OS.Android -> {
            compiler.set(project.androidClangFor(targetArch))
            osFlags = arrayOf(
                *buildType.clangFlags,
                "-fno-rtti",
                "-fno-exceptions",
                "-fvisibility=hidden",
                "-fdata-sections",
                "-ffunction-sections",
                "-fPIC"
            )
        }
        OS.Wasm, OS.IOS, OS.TVOS -> error("Should not reach here")
    }

    flags.set(
        listOf(
            *skiaPreprocessorFlags(targetOs, buildType),
            *osFlags,
            *compilerFlags(targetOs, targetArch, TargetEnv.JVM).toTypedArray(),
        )
    )
}

fun Provider<String>.orEmpty(): Provider<String> =
    orElse("")

fun Project.androidNdkPath(): Provider<String> {
    val ndkPathProvider = project.providers
        .environmentVariable("ANDROID_NDK_HOME")
        .orEmpty()
        .map { ndkHomeEnv ->
            ndkHomeEnv.ifEmpty {
                val androidHome = androidHomePath().get()
                val ndkDir1 = file("$androidHome/ndk")
                val candidates1 = if (ndkDir1.exists()) ndkDir1.list() else emptyArray()
                val ndkVersion =
                    arrayOf(*(candidates1.map { "ndk/$it" }.sortedDescending()).toTypedArray(), "ndk-bundle").find {
                        File(androidHome).resolve(it).exists()
                    } ?: throw GradleException("Cannot find NDK, is it installed (Tools/SDK Manager)?")
                "$androidHome/$ndkVersion"
            }
        }
    return ndkPathProvider
}

fun Project.androidLlvmBinPath(): Provider<String> {
    val hostOsArch = when (hostOs) {
        OS.MacOS -> "darwin-x86_64"
        OS.Linux -> "linux-x86_64"
        OS.Windows -> "windows-x86_64"
        else -> throw GradleException("unsupported $hostOs")
    }
    return androidNdkPath().map { ndkPath ->
        "$ndkPath/toolchains/llvm/prebuilt/$hostOsArch/bin"
    }
}

fun Project.androidClangFor(targetArch: Arch, version: String = "30"): Provider<String> {
    val androidArch = when (targetArch) {
        Arch.Arm64 -> "aarch64"
        Arch.X64 -> "x86_64"
        else -> throw GradleException("unsupported $targetArch")
    }
    return androidLlvmBinPath().map { llvmBinPath ->
        var clangBinaryName = "$androidArch-linux-android$version-clang++"
        if (hostOs.isWindows) {
            clangBinaryName += ".cmd"
        }
        "$llvmBinPath/$clangBinaryName"
    }
}

fun Project.androidLlvmNm(): Provider<String> {
    return androidLlvmBinPath().map { llvmBinPath ->
        var nmBinaryName = "llvm-nm"
        if (hostOs.isWindows) {
            nmBinaryName += ".exe"
        }
        "$llvmBinPath/$nmBinaryName"
    }
}

fun SkikoProjectContext.createObjcCompileTask(
    os: OS,
    arch: Arch,
    skiaJvmBindingsDir: Provider<File>
) = project.registerSkikoTask<CompileSkikoObjCTask>("objcCompile", os, arch) {
    dependsOn(skiaJvmBindingsDir)

    val srcDirs = projectDirs(
        "src/awtMain/objectiveC/${os.id}"
    ) + if (skiko.includeTestHelpers) {
        projectDirs("src/jvmTest/objectiveC")
    } else {
        emptyList()
    }
    sourceRoots.set(srcDirs)
    val jdkHome = File(System.getProperty("java.home") ?: error("'java.home' is null"))

    includeHeadersNonRecursive(jdkHome.resolve("include"))
    includeHeadersNonRecursive(jdkHome.resolve("include/darwin"))
    includeHeadersNonRecursive(skiaHeadersDirs(skiaJvmBindingsDir.get()))
    val projectDir = project.projectDir
    includeHeadersNonRecursive(projectDir.resolve("src/awtMain/cpp/include"))
    includeHeadersNonRecursive(projectDir.resolve("src/commonMain/cpp/common/include"))
    includeHeadersNonRecursive(projectDir.resolve("src/jvmMain/cpp"))
    if (kind == SkikoModuleKind.EXTENSION) {
        val coreProjectDir = project.rootProject.projectDir
        includeHeadersNonRecursive(coreProjectDir.resolve("src/jvmMain/cpp"))
        includeHeadersNonRecursive(coreProjectDir.resolve("src/commonMain/cpp/common/include"))
    }

    compiler.set(project.appleToolchainExecutableOrDefault("clang", "clang"))
    buildVariant.set(buildType)
    buildTargetOS.set(os)
    buildTargetArch.set(arch)
    flags.set(
        listOf(
            "-fobjc-arc",
            "-arch", if (arch == Arch.Arm64) "arm64" else "x86_64",
            *project.appleMacOsSdkFlags().toTypedArray(),
            *os.clangFlags,
            *buildType.clangFlags,
            *skiaPreprocessorFlags(os, buildType),
            *compilerFlags(os, arch, TargetEnv.JVM).toTypedArray(),
            "-fPIC"
        )
    )
}

fun SkikoProjectContext.configureGenerateSymbolsList(
    targetOs: OS,
    targetArch: Arch,
    skiaJvmBindingsDir: Provider<File>,
    coreCompile: TaskProvider<CompileSkikoCppTask>,
    coreObjcCompile: TaskProvider<CompileSkikoObjCTask>?,
    requiredSymbolFiles: ConfigurableFileCollection
) {
    val suffix = joinToTitleCamelCase(targetOs.id, targetArch.id)
    project.tasks.register<GenerateSymbolsListTask>("generateSymbolsList$suffix") {
        this.targetOs.set(targetOs)
        this.targetArch.set(targetArch)
        this.symbolExtractorCommand.set(
            when (targetOs) {
                OS.Android -> project.androidLlvmNm().map { listOf(it) }
                OS.Windows -> project.provider { listOf(windowsSdkPaths.dumpbin.absolutePath) }
                else -> project.provider { listOf("nm") }
            }
        )
        val target = targetId(targetOs, targetArch)
        val maybeSignedDir = project.layout.buildDirectory.dir("maybe-signed-$target")
        outputDir.set(maybeSignedDir)

        dependsOn(coreCompile)
        coreObjectFiles.from(coreCompile.map {
            it.outDir.get().asFile.walk().filter { it.name.endsWith(".o") || it.name.endsWith(".obj") }.toList()
        })
        if (coreObjcCompile != null) {
            dependsOn(coreObjcCompile)
            coreObjectFiles.from(coreObjcCompile.map {
                it.outDir.get().asFile.walk().filter { it.name.endsWith(".o") }.toList()
            })
        }

        val skiaBinSubdir = "out/${buildType.id}-$target"
        val skiaBinDirProvider = skiaJvmBindingsDir.map { it.resolve(skiaBinSubdir) }
        val skiaBinDir = skiaBinDirProvider.get().absolutePath
        val coreBinaryInputs = resolveBinaryInputs(targetOs, targetArch, TargetEnv.JVM, skiaBinDir)

        skiaLibs.from(project.files(coreBinaryInputs.staticArchivePaths + coreBinaryInputs.directStaticArchivePaths))
        this.requiredSymbolFiles.from(requiredSymbolFiles)
    }
}

fun SkikoProjectContext.createLinkJvmBindings(
    targetOs: OS,
    targetArch: Arch,
    skiaJvmBindingsDir: Provider<File>,
    compileTask: TaskProvider<CompileSkikoCppTask>,
    objcCompileTask: TaskProvider<CompileSkikoObjCTask>?,
    coreLinkedLibraryDirs: FileCollection? = null,
) = project.registerSkikoTask<LinkSkikoTask>("linkJvmBindings", targetOs, targetArch) {
    val target = targetId(targetOs, targetArch)
    val skiaBinSubdir = "out/${buildType.id}-$target"
    val skiaBinDir = skiaJvmBindingsDir.get().absolutePath + "/" + skiaBinSubdir
    val resolvedBinaryInputs = resolveBinaryInputs(targetOs, targetArch, TargetEnv.JVM, skiaBinDir)
    val linksCore = kind == SkikoModuleKind.EXTENSION && dependsOnCore
    val resolvedCoreLinkedLibraryDirs = if (linksCore) {
        coreLinkedLibraryDirs ?: error("Core JVM linked library must be configured for $targetOs $targetArch")
    } else {
        null
    }
    val osFlags: Array<String>

    libFiles = project.files((resolvedBinaryInputs.staticArchivePaths).distinct())

    dependsOn(compileTask)
    if (resolvedCoreLinkedLibraryDirs != null) {
        dependsOn(resolvedCoreLinkedLibraryDirs.buildDependencies)
    }
    objectFiles = project.fileTree(compileTask.map { it.outDir.get() }) {
        include("**/*.o")
    }
    val libNamePrefix = if (targetOs.isWindows) libBaseName else "lib$libBaseName"
    libOutputFileName.set("$libNamePrefix-${targetOs.id}-${targetArch.id}${targetOs.dynamicLibExt}")
    buildTargetOS.set(targetOs)
    buildSuffix.set("jvm")
    buildTargetArch.set(targetArch)
    buildVariant.set(buildType)
    linker.set(linkerForTarget(targetOs, targetArch))
    val maybeSignedDir = project.layout.buildDirectory.dir("maybe-signed-$target").get().asFile
    when (targetOs) {
        OS.MacOS -> {
            dependsOn(objcCompileTask!!)
            objectFiles += project.fileTree(objcCompileTask.map { it.outDir.get() }) {
                include("**/*.o")
            }
            osFlags = arrayOf(
                *targetOs.clangFlags,
                "-arch", if (targetArch == Arch.Arm64) "arm64" else "x86_64",
                "-shared",
                "-dead_strip",
                "-install_name", "@loader_path/${libOutputFileName.get()}",
                "-current_version", skiko.baseDeployVersion,
                *resolvedBinaryInputs.linkFlags.toTypedArray(),
                *resolvedBinaryInputs.frameworks.toTypedArray(),
                *if (resolvedCoreLinkedLibraryDirs != null) arrayOf(
                    "-L${resolvedCoreLinkedLibraryDirs.singleFile.absolutePath}",
                    "-lskiko-${targetOs.id}-${targetArch.id}",
                ) else emptyArray()
            )
        }
        OS.Linux -> {
            osFlags = mutableListOf<String>().apply {
                addAll(
                    arrayOf(
                        "-shared",
                        *if (targetArch == Arch.X86) arrayOf("-m32") else emptyArray(),
                        "-Wl,-soname,\$ORIGIN/${libOutputFileName.get()}",
                        // `libstdc++.so.6.*` binaries are forward-compatible and used from GCC 3.4 to 16+,
                        // so do not use `-static-libstdc++` to avoid issues with complex setup.
                        "-static-libgcc",
                        // Enforce immediate symbol resolution at library load time to prevent
                        // lazy-binding issues and make GOT read-only afterwards.
                        "-Wl,-z,relro,-z,now",
                        "-Wl,--gc-sections",
                    )
                )
                addAll(resolvedBinaryInputs.dynamicLibNames.map { "-l$it" })
                addAll(resolvedBinaryInputs.directStaticArchivePaths)
                addAll(resolvedBinaryInputs.linkFlags)
                if (resolvedCoreLinkedLibraryDirs != null) {
                    add("-L${resolvedCoreLinkedLibraryDirs.singleFile.absolutePath}")
                    add("-lskiko-${targetOs.id}-${targetArch.id}")
                }
            }.toTypedArray()
        }
        OS.Windows -> {
            libDirs.set(windowsSdkPaths.libDirs)
            osFlags = mutableListOf<String>().apply {
                addAll(buildType.winLinkerFlags)
                addAll(
                    arrayOf(
                        // ignore https://learn.microsoft.com/en-us/cpp/error-messages/tool-errors/linker-tools-warning-lnk4217
                        // because we link OpenGl dynamically, defining functions in our own file in OpenGLLibrary.cc
                        "/ignore:4217"
                    )
                )
                addAll(
                    arrayOf(
                        "/NOLOGO",
                        "/DLL",
                        *if (targetArch == Arch.X86) arrayOf("/MACHINE:X86") else emptyArray(),
                        "Advapi32.lib",
                        "gdi32.lib",
                        "Dwmapi.lib",
                        "ole32.lib",
                        "Propsys.lib",
                        "shcore.lib",
                        "Shlwapi.lib",
                        "user32.lib",
                        // partition_alloc (allocator_base.time_win.obj, linked since m151 for
                        // raw_ptr/BackupRefPtr) calls timeGetTime, which lives in winmm.
                        "winmm.lib",
                    )
                )
                if (buildType == SkiaBuildType.DEBUG) add("dxgi.lib")
                addAll(resolvedBinaryInputs.dynamicLibNames.map { "$it.lib" })
                addAll(resolvedBinaryInputs.linkFlags)
                if (resolvedCoreLinkedLibraryDirs != null) {
                    add("/LIBPATH:${resolvedCoreLinkedLibraryDirs.singleFile.absolutePath}")
                    add("skiko-${targetOs.id}-${targetArch.id}.lib")
                    // Delay-load core and resolve it from our own directory, see DelayLoad.cc.
                    // delayimp.lib: the delay-load helper that calls the hook.
                    // /DELAY:NOBIND: skip the optional table for pre-binding function addresses (bind.exe), unused.
                    addAll(arrayOf("delayimp.lib", "/DELAY:NOBIND"))
                    add("/DELAYLOAD:skiko-${targetOs.id}-${targetArch.id}.dll")
                }
            }.toTypedArray()
        }
        OS.Android -> {
            val androidFlags = mutableListOf(
                "-shared",
                "-static-libstdc++",
                "-llog",
                "-landroid",
                "-latomic",
                "-Wl,--gc-sections",
                "-Wl,--no-undefined",
            )
            androidFlags.addAll(resolvedBinaryInputs.dynamicLibNames.map { "-l$it" })
            androidFlags.addAll(resolvedBinaryInputs.directStaticArchivePaths)
            androidFlags.addAll(resolvedBinaryInputs.linkFlags)
            if (resolvedCoreLinkedLibraryDirs != null) {
                androidFlags.add("-L${resolvedCoreLinkedLibraryDirs.singleFile.absolutePath}")
                androidFlags.add("-lskiko-${targetOs.id}-${targetArch.id}")
            }
            osFlags = androidFlags.toTypedArray()
            linker.set(project.androidClangFor(targetArch))
        }
        OS.Wasm, OS.IOS, OS.TVOS -> {
            throw GradleException("This task shalln't be used with $targetOs")
        }
    }
    flags.set(listOf(*osFlags))

    flags.addAll(project.provider {
        val result = mutableListOf<String>()
        val unexportedSymbols = maybeSignedDir.resolve("symbols_unexported.txt")
        val exportedSymbols = maybeSignedDir.resolve("symbols_filtered.txt")
        if (unexportedSymbols.exists()) {
            when (targetOs) {
                OS.MacOS -> {
                    result.add("-Wl,-exported_symbols_list,${exportedSymbols.absolutePath}")
                }

                OS.Linux, OS.Android -> {
                    val versionScript = maybeSignedDir.resolve("symbols.map")
                    if (versionScript.exists()) {
                        result.add("-Wl,--version-script=${versionScript.absolutePath}")
                    }
                    // The version script controls symbol visibility, but it does not make
                    // static archive members live. Add the kept symbols as undefined roots
                    // before the explicitly ordered Skia archives so Linux pulls members
                    // needed by extension modules, without resorting to --whole-archive.
                    if (exportedSymbols.exists()) {
                        exportedSymbols.readLines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { result.add("-Wl,-u,$it") }
                    }
                }

                OS.Windows -> {
                    val defFile = maybeSignedDir.resolve("symbols.def")
                    if (defFile.exists()) {
                        result.add("/DEF:${defFile.absolutePath}")
                    }
                }

                else -> {}
            }
        }
        result
    })
}

private val Arch.darwinSignClientName: String
    get() = when (this) {
        Arch.X64 -> "codesign-client-darwin-amd64"
        Arch.Arm64 -> "codesign-client-darwin-arm64"
        else -> error("Unexpected Arch = $this for codesign-client")
    }

fun SkikoProjectContext.createDownloadCodeSignClientDarwinTask(
    targetOs: OS,
    hostArch: Arch
) = project.registerSkikoTask<de.undercouch.gradle.tasks.download.Download>("downloadCodeSignClient", targetOs, hostArch) {
    val fileUrl = "https://codesign-distribution.labs.jb.gg/${hostArch.darwinSignClientName}"

    src(fileUrl)
    dest(project.layout.buildDirectory)
    overwrite(false)

    // only Teamcity agents have access to download the codesign-client executable file
    enabled = this@createDownloadCodeSignClientDarwinTask.skiko.isTeamcityCIBuild

    doLast {
        val downloadedFile = project.layout.buildDirectory.get().asFile.resolve(hostArch.darwinSignClientName)
         downloadedFile.setExecutable(true)
    }
}

fun SkikoProjectContext.maybeSignOrSealTask(
    targetOs: OS,
    targetArch: Arch,
    linkJvmBindings: Provider<LinkSkikoTask>
) = project.registerSkikoTask<SealAndSignSharedLibraryTask>("maybeSign", targetOs, targetArch) {
    dependsOn(linkJvmBindings)

    if (targetOs.isMacOs) {
        val downloadCodesignClientTask = "downloadCodeSignClient" + joinToTitleCamelCase(targetOs.id, hostArch.id)
        dependsOn(project.tasks.getByName(downloadCodesignClientTask))
    }

    val linkOutputFile = linkJvmBindings.map { task ->
        task.outDir.get().asFile.walk().single { it.name.endsWith(targetOs.dynamicLibExt) }.absoluteFile
    }
    libFile.set(project.layout.file(linkOutputFile))
    val target = targetId(targetOs, targetArch)
    outDir.set(project.layout.buildDirectory.dir("maybe-signed-$target"))

    val toolsDir = project.rootProject.layout.projectDirectory.dir("tools")
    if (targetOs == OS.Linux) {
        // Linux requires additional sealing to run on wider set of platforms.
        // See https://github.com/olonho/sealer.
        when (targetArch) {
            Arch.X64 -> sealer.set(toolsDir.file("sealer-x64"))
            Arch.Arm64 -> sealer.set(toolsDir.file("sealer-arm64"))
            // No 32-bit sealer is shipped; keep x86 builds unsealed.
            Arch.X86 -> Unit
            else -> error("Unexpected combination of '$targetArch' and '$targetOs'")
        }
    }

    if (hostOs == OS.MacOS && this@maybeSignOrSealTask.skiko.isTeamcityCIBuild) {
        codesignClient.set(project.layout.buildDirectory.file(hostArch.darwinSignClientName))
    }
    signHost.set(skiko.signHost)
    signUser.set(skiko.signUser)
    signToken.set(skiko.signToken)
}

fun SkikoProjectContext.skikoJvmRuntimeJarTask(
    targetOs: OS,
    targetArch: Arch,
    awtJar: TaskProvider<Jar>,
    nativeFiles: List<Provider<File>>
): TaskProvider<Jar> {
    val runtimeJar = project.registerSkikoTask<Jar>("skikoJvmRuntimeJar", targetOs, targetArch) {
        dependsOn(awtJar)
        val target = targetId(targetOs, targetArch)
        archiveBaseName.set(libBaseName)
        archiveClassifier.set(target)
        nativeFiles.forEach { provider -> from(provider) }
    }
    configureJvmRuntimeJarElements(targetOs, targetArch, runtimeJar)
    return runtimeJar
}

fun SkikoProjectContext.createSkikoJvmJarTask(
    os: OS,
    arch: Arch,
    commonJar: TaskProvider<Jar>,
    coreLinkedLibraryDirs: FileCollection? = null,
    macosX64CoreLinkedLibraryDirs: FileCollection? = null,
): TaskProvider<Jar> = with(this.project) {
    val skiaBindingsDir = registerOrGetSkiaDirProvider(os, arch)
    val compileBindings = createCompileJvmBindingsTask(os, arch, skiaBindingsDir)
    val objcCompile = if (os == OS.MacOS) createObjcCompileTask(os, arch, skiaBindingsDir) else null
    val linkBindings =
        createLinkJvmBindings(os, arch, skiaBindingsDir, compileBindings, objcCompile, coreLinkedLibraryDirs)
    configureJvmLinkedLibraryElements(os, arch, linkBindings)
    if (os.isMacOs) {
        createDownloadCodeSignClientDarwinTask(os, hostArch)
    }
    val maybeSign = maybeSignOrSealTask(os, arch, linkBindings)
    val nativeLib = maybeSign.map { it -> it.outputFiles.get().single { it.name.endsWith(os.dynamicLibExt) } }
    val createChecksums = createChecksumsTask(os, arch, nativeLib)
    val nativeFiles = mutableListOf(
        nativeLib,
        createChecksums.map { it.outputs.files.singleFile }
    )
    // Only the core library loads ICU data; extension jars would duplicate it.
    if (os == OS.Windows && kind == SkikoModuleKind.CORE) {
        val target = targetId(os, arch)
        // Add ICU data files.
        nativeFiles.add(skiaBindingsDir.map { file(it.resolve("out/${buildType.id}-$target/icudtl.dat")) })
    }
    // macOS ARM64 builds also produce a separate x64 runtime for the all-target artifact.
    if (os == OS.MacOS && arch == Arch.Arm64) {
        val altArch = Arch.X64
        val skiaBindingsDir2 = registerOrGetSkiaDirProvider(os, altArch)
        val compileBindings2 = createCompileJvmBindingsTask(os, altArch, skiaBindingsDir2)
        val objcCompile2 = createObjcCompileTask(os, altArch, skiaBindingsDir2)
        val linkBindings2 =
            createLinkJvmBindings(os, altArch, skiaBindingsDir2, compileBindings2, objcCompile2, macosX64CoreLinkedLibraryDirs)
        configureJvmLinkedLibraryElements(os, altArch, linkBindings2)
        val maybeSign2 = maybeSignOrSealTask(os, altArch, linkBindings2)
        val nativeLib2 = maybeSign2.map { it.outputFiles.get().single { f -> f.name.endsWith(os.dynamicLibExt) } }
        val createChecksums2 = createChecksumsTask(os, altArch, nativeLib2)
        allJvmRuntimeJars[os to altArch] = skikoJvmRuntimeJarTask(
            os,
            altArch,
            commonJar,
            listOf(nativeLib2, createChecksums2.map { it.outputs.files.singleFile })
        )
    }
    val skikoJvmRuntimeJar = skikoJvmRuntimeJarTask(os, arch, commonJar, nativeFiles)
    allJvmRuntimeJars[os to arch] = skikoJvmRuntimeJar
    return skikoJvmRuntimeJar
}

fun KotlinMultiplatformAndroidLibraryTarget.configureAndroidDeviceTest() {
    withDeviceTest {
        instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

fun SkikoProjectContext.configureAndroidTestInputs(vararg nativeDependencies: String) = with(project) {
    val sharedTests = jvmTestSourceSet ?: kotlin.sourceSets.getByName("commonTest")
    kotlin.sourceSets.named("androidDeviceTest") {
        dependsOn(sharedTests)
    }

    val arch = skiko.targetArch
    val abi = when (arch) {
        Arch.X64 -> "x86_64"
        Arch.Arm64 -> "arm64-v8a"
        else -> error("Unsupported Android test architecture: $arch")
    }
    val nativeLibraries = jvmLinkedLibraryFor(OS.Android, arch, "androidTestNativeLibraries")
    (listOf(path) + nativeDependencies).forEach { module ->
        dependencies.add(nativeLibraries.name, dependencies.project(module))
    }
    val stageNativeLibraries = tasks.register<StageAndroidTestLibraries>("stageAndroidTestLibraries") {
        outputDirectory.set(layout.buildDirectory.dir("android-test/jniLibs"))
        into(outputDirectory)
        into(abi) {
            from(nativeLibraries)
        }
    }

    extensions.configure<KotlinMultiplatformAndroidComponentsExtension> {
        onVariants { variant ->
            variant.deviceTests.values.forEach { deviceTest ->
                checkNotNull(deviceTest.sources.jniLibs)
                    .addGeneratedSourceDirectory(stageNativeLibraries, StageAndroidTestLibraries::outputDirectory)
            }
        }
    }
}

abstract class StageAndroidTestLibraries : Sync() {
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty
}

fun SkikoProjectContext.skikoRuntimeDirForTestsTask(
    targetOs: OS,
    targetArch: Arch,
    skikoJvmJar: Provider<Jar>,
    skikoJvmRuntimeJar: Provider<Jar>,
    additionalRuntimeLibraries: List<AdditionalRuntimeLibrary>,
    additionalRuntimeJarFiles: Configuration? = null,
) = project.registerSkikoTask<Copy>("skikoRuntimeDirForTests", targetOs, targetArch) {
    dependsOn(skikoJvmJar, skikoJvmRuntimeJar)
    from(project.zipTree(skikoJvmJar.flatMap { it.archiveFile }))
    from(project.zipTree(skikoJvmRuntimeJar.flatMap { it.archiveFile }))
    if (additionalRuntimeJarFiles != null) {
        dependsOn(additionalRuntimeJarFiles)
        from({
            project.files(additionalRuntimeJarFiles).files.map { project.zipTree(it) }
        })
    }
    additionalRuntimeLibraries.forEach { lib ->
        from(project.zipTree(lib.jarTask.flatMap { it.archiveFile }))
    }

    duplicatesStrategy = DuplicatesStrategy.WARN
    destinationDir = project.layout.buildDirectory.dir("skiko-runtime-for-tests").get().asFile
}

fun SkikoProjectContext.skikoJarForTestsTask(
    runtimeDirForTestsTask: Provider<Copy>
) = project.registerSkikoTask<Jar>("skikoJvmJarForTests") {
    dependsOn(runtimeDirForTestsTask)
    from(runtimeDirForTestsTask.map { it.destinationDir })
    archiveFileName.set("skiko-runtime-for-tests.jar")
}

fun SkikoProjectContext.setupJvmTestTask(
    skikoAwtJarForTests: TaskProvider<Jar>,
    targetOs: OS,
    targetArch: Arch,
    coreLinkedLibraryDirs: FileCollection? = null,
    macosX64CoreLinkedLibraryDirs: FileCollection? = null,
    coreRuntimeJar: Configuration? = null,
) = with(project) {
    val skikoAwtRuntimeJarForTests = createSkikoJvmJarTask(
        targetOs,
        targetArch,
        skikoAwtJarForTests,
        coreLinkedLibraryDirs,
        macosX64CoreLinkedLibraryDirs
    )
    val coreRuntimeJarForTests = if (kind == SkikoModuleKind.EXTENSION && dependsOnCore) {
        coreRuntimeJar ?: error("Core JVM runtime jar must be configured for $targetOs $targetArch")
    } else {
        null
    }
    val skikoRuntimeDirForTests = skikoRuntimeDirForTestsTask(
        targetOs,
        targetArch,
        skikoAwtJarForTests,
        skikoAwtRuntimeJarForTests,
        additionalRuntimeLibraries,
        coreRuntimeJarForTests
    )
    val skikoJarForTests = skikoJarForTestsTask(skikoRuntimeDirForTests)

    tasks.withType<Test>().configureEach {
        dependsOn(skikoRuntimeDirForTests)
        dependsOn(skikoJarForTests)
        options {
            val dir = skikoRuntimeDirForTests.map { it.destinationDir }.get()
            systemProperty("skiko.library.path", dir)
            val jar = skikoJarForTests.get().outputs.files.files.single { it.name.endsWith(".jar") }
            systemProperty("skiko.jar.path", jar.absolutePath)

            systemProperty("skiko.test.screenshots.dir", File(project.projectDir, "src/jvmTest/screenshots").absolutePath)
            systemProperty("skiko.test.font.dir", File(project.projectDir, "src/commonTest/resources/fonts").absolutePath)

            val testingOnCI = System.getProperty("skiko.test.onci", "false").toBoolean()
            val canRunPerformanceTests = testingOnCI
            val canRunUiTests = testingOnCI || System.getProperty("os.name") != "Mac OS X"
            systemProperty(
                "skiko.test.performance.enabled",
                System.getProperty("skiko.test.performance.enabled", canRunPerformanceTests.toString())
            )
            systemProperty("skiko.test.ui.enabled", System.getProperty("skiko.test.ui.enabled", canRunUiTests.toString()))
            systemProperty("skiko.test.ui.renderApi", System.getProperty("skiko.test.ui.renderApi", "all"))
            systemProperty("skiko.test.ui.renderApi.ignoreAssertsFor", System.getProperty("skiko.test.ui.renderApi.ignoreAssertsFor", "OPENGL"))
            systemProperty("skiko.test.debug", buildType == SkiaBuildType.DEBUG)

            // Tests should be deterministic, so disable scaling.
            // On MacOs we need the actual scale, otherwise we will have aliased screenshots because of scaling.
            if (System.getProperty("os.name") != "Mac OS X") {
                systemProperty("sun.java2d.dpiaware", "false")
                systemProperty("sun.java2d.uiScale", "1")
            }
        }

        classpath += files(skikoAwtRuntimeJarForTests)
        jvmArgs = listOf("--add-opens", "java.desktop/sun.font=ALL-UNNAMED")
    }
}

fun Project.androidHomePath(): Provider<String> {
    val androidHomeFromSdkHome: Provider<String> =
        project.providers.environmentVariable("ANDROID_HOME")

    // ANDROID_SDK_ROOT name is deprecated in favor of ANDROID_HOME
    val deprecatedAndroidHomeFromSdkRoot: Provider<String> =
        project.providers.environmentVariable("ANDROID_SDK_ROOT")

    val androidHomeFromUserHome: Provider<String> =
        project.providers.systemProperty("user.home")
            .map { userHome ->
                listOf("Library/Android/sdk", ".android/sdk", "Android/sdk")
                    .map { "$userHome/$it" }
                    .firstOrNull { File(it).exists() }
                    ?: error("Define Android SDK via ANDROID_SDK_ROOT")
            }
    return androidHomeFromSdkHome
        .orElse(deprecatedAndroidHomeFromSdkRoot)
        .orElse(androidHomeFromUserHome)
}
