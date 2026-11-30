@file:OptIn(ExperimentalKotlinGradlePluginApi::class)

import org.jetbrains.compose.internal.publishing.MavenCentralProperties
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.skiko.build.configuration.configureKotlinCompilerOptions
import org.jetbrains.skiko.build.configuration.configureSignAndPublishDependencies
import org.jetbrains.skiko.build.context.SkikoModuleKind
import org.jetbrains.skiko.build.context.SkikoProjectContext
import org.jetbrains.skiko.build.context.skikoSourceSetHierarchyTemplate
import org.jetbrains.skiko.build.context.supportNativeIosArm64
import org.jetbrains.skiko.build.context.supportNativeIosSimulatorArm64
import org.jetbrains.skiko.build.context.supportNativeIosX64
import org.jetbrains.skiko.build.context.supportNativeMac
import org.jetbrains.skiko.build.context.supportNativeTvosArm64
import org.jetbrains.skiko.build.context.supportNativeTvosSimulatorArm64
import org.jetbrains.skiko.build.context.supportNativeTvosX64
import org.jetbrains.skiko.build.cpp.findWindowsSdkPaths
import org.jetbrains.skiko.build.publishing.declarePublications
import org.jetbrains.skiko.build.utils.SkikoArtifacts
import org.jetbrains.skiko.build.utils.SkikoProperties

plugins {
    kotlin("multiplatform")
    org.jetbrains.dokka
    `maven-publish`
    signing
    org.gradle.crypto.checksum
}

val skiko = SkikoProperties(rootProject)
val providerArtifacts = SkikoArtifacts(
    artifactIdPrefix = "skiko-graphite-gpu-provider",
    displayName = "Skiko Graphite GPU Provider",
    pomDescription = "Graphite implementation of the Skiko GPU provider API",
)
val providerProjectContext = SkikoProjectContext(
    project = project,
    skiko = skiko,
    kotlin = kotlin,
    kind = SkikoModuleKind.EXTENSION,
    artifacts = providerArtifacts,
    windowsSdkPathProvider = {
        findWindowsSdkPaths(gradle, skiko.targetArch)
    },
    additionalRuntimeLibraries = emptyList(),
    configureDependencies = {},
)

repositories {
    mavenCentral {
        url = uri("https://cache-redirector.jetbrains.com/maven-central")
    }
}

kotlin {
    applyHierarchyTemplate(skikoSourceSetHierarchyTemplate)

    if (supportNativeMac) {
        macosArm64()
        macosX64()
    }
    if (supportNativeIosArm64) {
        iosArm64()
    }
    if (supportNativeIosSimulatorArm64) {
        iosSimulatorArm64()
    }
    if (supportNativeIosX64) {
        iosX64()
    }
    if (supportNativeTvosArm64) {
        tvosArm64()
    }
    if (supportNativeTvosSimulatorArm64) {
        tvosSimulatorArm64()
    }
    if (supportNativeTvosX64) {
        tvosX64()
    }

    sourceSets.commonMain.dependencies {
        implementation(kotlin("stdlib"))
        api(project(":"))
        api(project(":skiko-gpu"))
        implementation(project(":skiko-graphite"))
    }
}

providerProjectContext.declarePublications()

val mavenCentral = MavenCentralProperties(project)
if (skiko.isTeamcityCIBuild || mavenCentral.signArtifacts) {
    signing {
        sign(publishing.publications)
        useInMemoryPgpKeys(mavenCentral.signArtifactsKey.get(), mavenCentral.signArtifactsPassword.get())
    }
    configureSignAndPublishDependencies()
}

configureKotlinCompilerOptions()

kotlin.targets.withType<KotlinNativeTarget>().configureEach {
    if (konanTarget.family.isAppleFamily) {
        compilations.getByName("main").compileTaskProvider.configure {
            compilerOptions.moduleName.set("${project.group}:skiko-gpu-provider")
        }
    }
}
