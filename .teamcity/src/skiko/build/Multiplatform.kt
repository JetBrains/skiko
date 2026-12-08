package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.GradleBuildStep.ImagePlatform.Linux
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import skiko.*

object Multiplatform : BuildType({
    name = "Multiplatform and AWT"

    params {
        param(
            "skiko.docker.build.image.linux.amd64",
            defaultDockerImage(SkikoDockerLinuxCompatRepository)
        )
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishKotlinMultiplatformPublicationToComposeRepoRepository " +
                    "publishAwtPublicationToComposeRepoRepository " +
                    "publishAwtRuntimeElementsPublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        resolveDockerImage(SkikoDockerLinuxCompatRepository, "skiko.docker.build.image.linux.amd64")
        gradle {
            name = "Build & Publish to Space"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Pskiko.native.enabled=true
                -Pskiko.wasm.enabled=true
                -Pskiko.android.enabled=true
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.amd64%"
            dockerImagePlatform = Linux
            dockerPull = true
            dockerRunParameters = "--env JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF"
        }
    }

    features {
        skikoDockerConnection()
    }

    dependencies {
        snapshot(CheckReleaseVersion) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
    }

    requirements {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
    }
})
