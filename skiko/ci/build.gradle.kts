import org.jetbrains.compose.internal.publishing.*

import org.jetbrains.skiko.build.utils.Arch
import org.jetbrains.skiko.build.utils.OS
import org.jetbrains.skiko.build.utils.SkikoArtifacts
import org.jetbrains.skiko.build.utils.SkikoProperties
import org.kohsuke.github.*

val skiko = SkikoProperties(project)
val mavenCentral = MavenCentralProperties(project)
val GITHUB_REPO = "JetBrains/skiko"
val skikoArtifacts = SkikoArtifacts()
val skikoSkottieArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-skottie",
    displayName = "Skiko Skottie",
    pomDescription = "Kotlin Skia Skottie bindings",
)
val skikoGraphiteArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-graphite",
    displayName = "Skiko Graphite",
    pomDescription = "Kotlin Skia Graphite bindings",
)
val skikoPlatformArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-platform",
    displayName = "Skiko Platform",
    pomDescription = "Kotlin Skia platform layer",
)
val skikoGaneshArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-ganesh",
    displayName = "Skiko Ganesh",
    pomDescription = "Kotlin Skia Ganesh bindings",
)
val skikoGpuArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-gpu",
    displayName = "Skiko GPU",
    pomDescription = "Backend-neutral Skiko GPU API",
)
val skikoGaneshGpuProviderArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-ganesh-gpu-provider",
    displayName = "Skiko Ganesh GPU Provider",
    pomDescription = "Ganesh implementation of the Skiko GPU provider API",
)
val skikoGraphiteGpuProviderArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-graphite-gpu-provider",
    displayName = "Skiko Graphite GPU Provider",
    pomDescription = "Graphite implementation of the Skiko GPU provider API",
)

val skikoArtifactIds: List<String> =
    listOf(
        skikoArtifacts.commonArtifactId,
        skikoArtifacts.jvmArtifactId,
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X64),
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.Arm64),
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X86),
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X64),
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X86),
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoArtifacts.jsArtifactId,
        skikoArtifacts.wasmArtifactId,
        skikoArtifacts.nativeArtifactIdFor(OS.Linux, Arch.X64),
        skikoArtifacts.nativeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),
        skikoArtifacts.jvmRuntimeAllArtifactId,

        skikoSkottieArtifacts.commonArtifactId,
        skikoSkottieArtifacts.jvmArtifactId,
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X64),
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.Arm64),
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X86),
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X64),
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X86),
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoSkottieArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoSkottieArtifacts.jsArtifactId,
        skikoSkottieArtifacts.wasmArtifactId,
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.Linux, Arch.X64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoSkottieArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),
        skikoSkottieArtifacts.jvmRuntimeAllArtifactId,

        skikoGraphiteArtifacts.commonArtifactId,
        skikoGraphiteArtifacts.jvmArtifactId,
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X64),
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.Arm64),
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X86),
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X64),
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X86),
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoGraphiteArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoGraphiteArtifacts.jvmRuntimeAllArtifactId,
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoGraphiteArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),

        skikoPlatformArtifacts.commonArtifactId,
        skikoPlatformArtifacts.jvmArtifactId,
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X64),
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.Arm64),
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X86),
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X64),
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X86),
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoPlatformArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoPlatformArtifacts.jvmAdditionalRuntimeArtifactIdFor("angle", OS.Windows, Arch.X64),
        skikoPlatformArtifacts.jvmAdditionalRuntimeArtifactIdFor("angle", OS.Windows, Arch.Arm64),
        skikoPlatformArtifacts.jsArtifactId,
        skikoPlatformArtifacts.wasmArtifactId,
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.Linux, Arch.X64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoPlatformArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),
        skikoPlatformArtifacts.jvmRuntimeAllArtifactId,

        skikoGaneshArtifacts.commonArtifactId,
        skikoGaneshArtifacts.jvmArtifactId,
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X64),
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.Arm64),
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.Windows, Arch.X86),
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X64),
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.Linux, Arch.X86),
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoGaneshArtifacts.jvmRuntimeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoGaneshArtifacts.jsArtifactId,
        skikoGaneshArtifacts.wasmArtifactId,
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.Linux, Arch.X64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.Linux, Arch.Arm64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoGaneshArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),
        skikoGaneshArtifacts.jvmRuntimeAllArtifactId,

        skikoGpuArtifacts.commonArtifactId,
        skikoGpuArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoGpuArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoGpuArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoGpuArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoGpuArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoGpuArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoGpuArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoGpuArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),

        skikoGaneshGpuProviderArtifacts.commonArtifactId,
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoGaneshGpuProviderArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),

        skikoGraphiteGpuProviderArtifacts.commonArtifactId,
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.Arm64),
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.MacOS, Arch.X64),
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.IOS, Arch.X64),
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64),
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.IOS, Arch.Arm64, isUikitSim = true),
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.X64),
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64),
        skikoGraphiteGpuProviderArtifacts.nativeArtifactIdFor(OS.TVOS, Arch.Arm64, isUikitSim = true),
)

val downloadSkikoArtifactsFromComposeDev by tasks.registering(DownloadFromSpaceMavenRepoTask::class) {
    modulesToDownload.set(skikoMavenModules(skiko.deployVersion))
    spaceRepoUrl.set("https://packages.jetbrains.team/maven/p/cmp/dev")
}

val createGithubRelease by tasks.registering {
    dependsOn(downloadSkikoArtifactsFromComposeDev)

    doLast {
        check(skiko.isRelease) { "This task should only be called for releases!" }
        val gh = connectToGitHub()
        val githubVersion = skiko.releaseGithubVersion
        val githubCommit = skiko.releaseGithubCommit
        val githubPrerelease = skiko.releaseGithubPrerelease
        val repo = gh.getRepository(GITHUB_REPO)
        val release = repo.createRelease("v$githubVersion")
            .name("Version $githubVersion")
            .generateReleaseNotes(true)
            .prerelease(githubPrerelease)
            .commitish(githubCommit)
            .create()

        val artifactsToUpload = skikoMavenModules(skiko.deployVersion).get().map { module ->
            val baseName = "${module.artifactId}-${module.version}"
            val pom = module.localDir.resolve("$baseName.pom")
            val regex = "<packaging>([a-zA-Z0-9]+)</packaging>".toRegex()
            val ext = regex.find(pom.readText())?.groupValues?.getOrNull(1) ?: "jar"
            module.localDir.resolve("$baseName.$ext").also {
                check(it.exists()) {
                    "'$it' does not exist"
                }
            }
        }
        for (artifact in artifactsToUpload) {
            logger.info("Uploading '$artifact'")
            release.uploadAsset(artifact, "application/zip")
        }
    }
}

val deleteGithubRelease by tasks.registering {
    doLast {
        val gh = connectToGitHub()
        val repo = gh.getRepository(GITHUB_REPO)
        repo.listReleases().firstOrNull { it.tagName == "v${skiko.releaseGithubVersion}" }?.delete()
    }
}

val uploadSkikoArtifactsToMavenCentral by tasks.registering(UploadToSonatypeTask::class) {
    dependsOn(downloadSkikoArtifactsFromComposeDev)

    deployName.set("Skiko ${skiko.deployVersion}")
    modulesToUpload.set(skikoMavenModules(skiko.deployVersion))

    user.set(mavenCentral.user)
    password.set(mavenCentral.password)
    publishAfterUploading.set(mavenCentral.publishAfterUploading)
}

fun Project.skikoMavenModules(version: String): Provider<List<ModuleToUpload>> =
    provider {
        val artifactsDir = layout.buildDirectory.dir("skiko-artifacts").get().asFile

        skikoArtifactIds.map { artifactId ->
            val skikoGroupId = SkikoArtifacts.DEFAULT_GROUP_ID
            ModuleToUpload(
                groupId = skikoGroupId,
                artifactId = artifactId,
                version = version,
                localDir = artifactsDir.resolve("$version/$skikoGroupId/$artifactId")
            )
        }
    }

fun connectToGitHub() =
    GitHubBuilder()
        .withOAuthToken(System.getenv("SKIKO_GH_RELEASE_TOKEN"))
        .build()

