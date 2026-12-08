package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.GradleBuildStep.ImagePlatform.Windows
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import skiko.*

object JvmWindowsX64 : BuildType({
    name = "JVM Windows (x64)"

    artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"

    params {
        param(
            "skiko.docker.build.image.windows.amd64",
            defaultDockerImage(SkikoDockerWindowsRepository)
        )
        param("env.PATH", """%env.PATH%;%env.USERPROFILE%\buildTools\LLVM\bin""")
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishSkikoJvmRuntimeWindowsX64PublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        resolveDockerImage(SkikoDockerWindowsRepository, "skiko.docker.build.image.windows.amd64")
        gradle {
            name = "Build & Publish to Space (Debug)"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Dkotlin.compiler.execution.strategy="in-process"
                -Pskiko.debug=true
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.windows.amd64%"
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
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.windows.amd64%"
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
