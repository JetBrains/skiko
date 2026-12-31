package skiko.publish

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.ParameterDisplay
import jetbrains.buildServer.configs.kotlin.PublishMode
import jetbrains.buildServer.configs.kotlin.buildSteps.GradleBuildStep.ImagePlatform.Linux
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import jetbrains.buildServer.configs.kotlin.triggers.vcs
import skiko.SkikoDockerLinuxCompatRepository
import skiko.Vcs
import skiko.defaultDockerImage
import skiko.resolveDockerImage
import skiko.skikoDockerConnection

object PublishToMavenCentralManual : BuildType({
    name = "Publish to Maven Central Manual"
    description = "Use this task, in case you need to reupload Skiko from Space repo to Maven"

    enablePersonalBuilds = false
    buildNumberPattern = "%skiko.release.version%"
    maxRunningBuilds = 1
    publishArtifacts = PublishMode.SUCCESSFUL

    params {
        param(
            "skiko.docker.build.image.linux.amd64",
            defaultDockerImage(SkikoDockerLinuxCompatRepository)
        )
        param("skiko.gradle.publishing.is.release", "true")
        param("skiko.release.central.enable", "true")
        text("skiko.release.version.overriden", "", label = "Version", display = ParameterDisplay.PROMPT, allowEmpty = false)
        param("skiko.release.version", "%skiko.release.version.overriden%")
    }

    vcs {
        root(Vcs.Skiko)
    }

    steps {
        resolveDockerImage(SkikoDockerLinuxCompatRepository, "skiko.docker.build.image.linux.amd64")
        gradle {
            name = "Create Maven Central Release"

            conditions {
                equals("skiko.release.central.enable", "true")
            }
            tasks = ":ci:uploadSkikoArtifactsToMavenCentral"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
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

    requirements {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
    }
})
