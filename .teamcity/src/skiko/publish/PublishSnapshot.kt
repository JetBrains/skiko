package skiko.publish

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.ParameterDisplay
import jetbrains.buildServer.configs.kotlin.triggers.vcs
import skiko.Vcs
import skiko.build.*

object PublishSnapshot : BuildType({
    name = "Publish Snapshot"

    enablePersonalBuilds = false
    type = Type.COMPOSITE
    maxRunningBuilds = 1

    params {
        text(
            name = "reverse.dep.*.skiko.release.version",
            value = "0.0.1",
            label = "Skiko Release Version",
            description = "\"-SNAPSHOT\" will be added to it",
            display = ParameterDisplay.PROMPT,
            allowEmpty = false
        )
        checkbox("reverse.dep.*.skiko.gradle.publishing.is.release", "false", label = "Release")
    }

    vcs {
        root(Vcs.Skiko)
    }

    triggers {
        vcs {
            branchFilter = """
                +:<default>
            """.trimIndent()
            perCheckinTriggering = true
            groupCheckinsByCommitter = true
        }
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
        snapshot(JvmRuntimeAll) {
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
