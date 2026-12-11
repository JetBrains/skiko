package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.GradleBuildStep.ImagePlatform.Linux
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import skiko.*

object Web : BuildType({
    name = "Web (JS + WASM)"

    params {
        param(
            "skiko.docker.build.image.linux.web.amd64",
            defaultDockerImage(SkikoDockerLinuxWebRepository)
        )
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishJsPublicationToComposeRepoRepository " +
                    "publishWasmJsPublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        resolveDockerImage(SkikoDockerLinuxWebRepository, "skiko.docker.build.image.linux.web.amd64")
        gradle {
            name = "Build & Publish to Space"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Pskiko.wasm.enabled=true
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.web.amd64%"
            dockerImagePlatform = Linux
            dockerPull = true
            dockerRunParameters = "--env JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF"
        }
        gradle {
            name = "Build & Publish to Space (--profiling)"
            id = "gradle_runner"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Pskiko.wasm.enabled=true
                -Pskiko.wasm.withProfiling=true
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.web.amd64%"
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
