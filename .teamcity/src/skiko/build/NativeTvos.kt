package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.DslContext
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import jetbrains.buildServer.configs.kotlin.buildSteps.script
import skiko.CheckReleaseVersion
import skiko.Vcs

object NativeTvos : BuildType({
    name = "tvOS (arm64 + x64 + Simulator)"

    params {
        param("env.JAVA_HOME", "%env.JDK_21_0%")
        param("env.PATH", "${DslContext.getParameter("skiko.macos.llvm.bin")}:%env.PATH%")
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishTvosArm64PublicationToComposeRepoRepository " +
                    "publishTvosSimulatorArm64PublicationToComposeRepoRepository " +
                    "publishTvosX64PublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        script {
            name = "Install LLVM"
            scriptContent = """
                brew install llvm@21
            """.trimIndent()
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
                -Pskiko.native.enabled=true
                -Pskiko.ci.xcodehome=%tools.xcode.home%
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
