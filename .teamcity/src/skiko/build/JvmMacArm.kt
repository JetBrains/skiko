package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import skiko.CheckReleaseVersion
import skiko.Vcs

object JvmMacArm : BuildType({
    name = "JVM macOS (arm)"

    artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"

    params {
        param("env.JAVA_HOME", "%env.JDK_21_0%")
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishSkikoJvmRuntimeMacosArm64PublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        gradle {
            name = "Build & Publish to Space (Debug)"
            tasks = "%skiko.gradle.publishing.tasks%"
            jdkHome = "%env.JDK_21_0%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Psign_host=%jb.sign.host%
                -Psign_host_user=%jb.sign.user%
                -Psign_host_token=%jb.sign.token%
                -Pskiko.debug=true
            """.trimIndent()
            gradleWrapperPath = "skiko"
        }
        gradle {
            name = "Build & Publish to Space"
            tasks = "%skiko.gradle.publishing.tasks%"
            jdkHome = "%env.JDK_21_0%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
                -Psign_host=%jb.sign.host%
                -Psign_host_user=%jb.sign.user%
                -Psign_host_token=%jb.sign.token%
            """.trimIndent()
            gradleWrapperPath = "skiko"
        }
    }

    dependencies {
        snapshot(CheckReleaseVersion) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
    }

    requirements {
        equals("teamcity.agent.jvm.os.name", "Mac OS X")
        equals("teamcity.agent.jvm.os.arch", "aarch64")
        exists("env.JDK_21_0")
    }
})
