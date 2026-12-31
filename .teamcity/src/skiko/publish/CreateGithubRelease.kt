package skiko.publish

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.PublishMode
import jetbrains.buildServer.configs.kotlin.buildSteps.GradleBuildStep.ImagePlatform.Linux
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import jetbrains.buildServer.configs.kotlin.triggers.vcs
import skiko.SkikoDockerLinuxCompatRepository
import skiko.Vcs
import skiko.build.*
import skiko.defaultDockerImage
import skiko.resolveDockerImage
import skiko.skikoDockerConnection

object CreateGithubRelease : BuildType({
    name = "Create Github Release"

    enablePersonalBuilds = false
    buildNumberPattern = "%skiko.release.version%"
    maxRunningBuilds = 1
    publishArtifacts = PublishMode.SUCCESSFUL

    params {
        param(
            "skiko.docker.build.image.linux.amd64",
            defaultDockerImage(SkikoDockerLinuxCompatRepository)
        )
    }

    vcs {
        root(Vcs.Skiko)
    }

    steps {
        resolveDockerImage(SkikoDockerLinuxCompatRepository, "skiko.docker.build.image.linux.amd64")
        gradle {
            name = "Create Github Release"

            conditions {
                equals("skiko.gradle.publishing.is.release", "true")
                equals("skiko.release.github.enable", "true")
            }
            tasks = ":ci:createGithubRelease"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Prelease.github.version=%skiko.release.version%
                -Prelease.github.commit=%env.BUILD_VCS_NUMBER%
                -Prelease.github.prerelease=%skiko.release.github.prerelease%
                --no-watch-fs
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.amd64%"
            dockerImagePlatform = Linux
            dockerPull = true
            dockerRunParameters = "--env JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF"
        }
    }

    triggers {
        vcs {
            enabled = false
        }
    }

    features {
        skikoDockerConnection()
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
        snapshot(JvmRuntimeAll) {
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

    requirements {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
    }
})
