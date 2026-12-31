package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.GradleBuildStep.ImagePlatform.Linux
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import skiko.*

object JvmLinuxArm : BuildType({
    name = "JVM Linux (arm)"

    artifactRules = """
        **/output.txt
        skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs
    """.trimIndent()

    params {
        param(
            "skiko.docker.build.image.linux.jvm.arm64",
            defaultDockerImage(SkikoDockerLinuxCompatRepository)
        )
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishSkikoJvmRuntimeLinuxArm64PublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        resolveDockerImage(SkikoDockerLinuxCompatRepository, "skiko.docker.build.image.linux.jvm.arm64")
        gradle {
            name = "Build & Publish to Space (Debug)"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Pskiko.debug=true
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.jvm.arm64%"
            dockerImagePlatform = Linux
            dockerPull = true
            dockerRunParameters = "--env JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF"
        }
        gradle {
            name = "Build & Publish to Space"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.jvm.arm64%"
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
        equals("teamcity.agent.jvm.os.arch", "aarch64")
    }
})

object JvmLinuxArmOnX86 : BuildType({
    name = "Cross-compile JVM Linux (arm) on x64"

    artifactRules = """
        **/output.txt
        skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs
    """.trimIndent()

    params {
        param(
            "skiko.docker.build.image.linux.jvm.amd64",
            defaultDockerImage(SkikoDockerLinuxCompatRepository)
        )
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishSkikoJvmRuntimeLinuxArm64PublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        resolveDockerImage(SkikoDockerLinuxCompatRepository, "skiko.docker.build.image.linux.jvm.amd64")
        gradle {
            name = "Build & Publish to Space (Debug)"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Pskiko.debug=true
                -Pskiko.arch=arm64
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.jvm.amd64%"
            dockerImagePlatform = Linux
            dockerPull = true
            dockerRunParameters = "--env JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF"
        }
        gradle {
            name = "Build & Publish to Space"
            tasks = "%skiko.gradle.publishing.tasks%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Pskiko.arch=arm64
            """.trimIndent()
            gradleWrapperPath = "skiko"
            dockerImage = "%skiko.docker.build.image.linux.jvm.amd64%"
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
