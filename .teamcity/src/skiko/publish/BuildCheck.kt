package skiko.publish

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import skiko.Vcs
import skiko.build.Android
import skiko.build.JvmLinuxArm
import skiko.build.JvmLinuxX64
import skiko.build.JvmMacArm
import skiko.build.JvmMacX64
import skiko.build.JvmWindowsArm64
import skiko.build.JvmWindowsX64
import skiko.build.Multiplatform
import skiko.build.NativeIos
import skiko.build.NativeLinux
import skiko.build.NativeMac
import skiko.build.NativeTvos
import skiko.build.Web

object BuildCheck : BuildType({
    name = "Build Check (Manual Trigger)"

    type = Type.COMPOSITE

    params {
        param("reverse.dep.*.skiko.gradle.publishing.is.release", "false")
        param("skiko.gradle.publishing.tasks", "")
        param("reverse.dep.*.skiko.gradle.publishing.tasks", "clean publishToMavenLocal")
    }

    vcs {
        root(Vcs.Skiko)

        showDependenciesChanges = true
    }

    dependencies {
        snapshot(Android) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(JvmLinuxArm) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(JvmLinuxX64) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(JvmMacArm) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(JvmMacX64) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(JvmWindowsArm64) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(JvmWindowsX64) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(Multiplatform) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(NativeIos) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(NativeLinux) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(NativeMac) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(NativeTvos) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(Web) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
    }
})