package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.GradleBuildStep.ImagePlatform.Windows
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import skiko.*

object JvmWindowsArm64 : BuildType({
    name = "JVM Windows (arm64)"

    artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"

    params {
        param(
            "skiko.docker.build.image.windows.arm64",
            defaultDockerImage(SkikoDockerWindowsRepository)
        )
        param("env.PATH", """%env.PATH%;%env.USERPROFILE%\buildTools\LLVM\bin""")
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishSkikoJvmRuntimeWindowsArm64PublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        resolveDockerImage(SkikoDockerWindowsRepository, "skiko.docker.build.image.windows.arm64")
        gradle {
            name = "Build & Publish to Space (Debug)"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Dkotlin.compiler.execution.strategy="in-process"
                -Pskiko.debug=true
                -Pskiko.arch=arm64
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.windows.arm64%"
            dockerImagePlatform = Windows
            dockerPull = true
            dockerRunParameters = ""
        }
        gradle {
            name = "Build & Publish to Space"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Dkotlin.compiler.execution.strategy="in-process"
                -Pskiko.arch=arm64
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.windows.arm64%"
            dockerImagePlatform = Windows
            dockerPull = true
            dockerRunParameters = ""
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
        contains("teamcity.agent.jvm.os.name", "Windows")
    }
})
