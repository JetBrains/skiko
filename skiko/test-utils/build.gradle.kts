@file:OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalWasmDsl::class)

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.skiko.build.context.skikoSourceSetHierarchyTemplate
import org.jetbrains.skiko.build.context.supportAndroid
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
import org.jetbrains.skiko.build.utils.skikoKotlinApiVersion
import org.jetbrains.skiko.build.utils.skikoKotlinLanguageVersion

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library") apply false
}

if (supportAndroid) {
    apply(plugin = "com.android.kotlin.multiplatform.library")
}

repositories {
    mavenCentral()
    google()
}

kotlin {
    compilerOptions {
        languageVersion.set(skikoKotlinLanguageVersion)
        apiVersion.set(skikoKotlinApiVersion)
    }

    applyHierarchyTemplate(skikoSourceSetHierarchyTemplate)

    if (supportAwt) {
        jvm("awt") {
            compilations.all {
                compileTaskProvider.configure {
                    compilerOptions.jvmTarget.set(JvmTarget.JVM_11)
                }
            }
        }
    }

    if (supportAndroid) {
        targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
            namespace = "org.jetbrains.skiko.testutils"
            compileSdk = 35
            minSdk = 24

            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_11)
            }
        }
    }

    if (supportWeb) {
        js {
            browser()
        }
        wasmJs {
            browser()
        }
    }

    if (supportNativeMac) {
        macosX64()
        macosArm64()
    }
    if (supportNativeLinux) {
        linuxX64()
        linuxArm64()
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
        implementation(kotlin("test"))
        implementation(kotlin("test-annotations-common"))
        implementation(libs.coroutines.core)
    }

    if (supportAwt || supportAndroid) {
        sourceSets.jvmMain.dependencies {
            implementation(kotlin("test-junit"))
        }
    }

    if (supportAndroid) {
        sourceSets.named("androidMain") {
            if (supportAwt) {
                dependsOn(sourceSets.getByName("jvmMain"))
            }
            dependencies {
                api(libs.androidx.test.runner)
            }
        }
    }
}

tasks.withType<KotlinNativeCompile>().configureEach {
    compilerOptions.freeCompilerArgs.add("-opt-in=kotlinx.cinterop.ExperimentalForeignApi")
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    compilerOptions.freeCompilerArgs.add("-Xexpect-actual-classes")
}
