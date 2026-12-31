package skiko.build

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.FailureAction
import jetbrains.buildServer.configs.kotlin.buildSteps.gradle
import skiko.Vcs

object JvmRuntimeAll : BuildType({
    name = "JVM Runtime (All)"

    params {
        param("env.JAVA_HOME", "%env.JDK_21_0%")
        param(
            name = "skiko.gradle.publishing.tasks",
            value = "publishAwtRuntimeAllPublicationToComposeRepoRepository"
        )
    }

    vcs {
        root(Vcs.Skiko)

        cleanCheckout = true
    }

    steps {
        gradle {
            name = "Build & Publish Fat JVM Runtime Jar to Space"
            tasks = "%skiko.gradle.publishing.tasks%"
            jdkHome = "%env.JDK_21_0%"
            gradleParams = """
                -p skiko
                %skiko.gradle.parameters%
                %skiko.gradle.publishing.parameters%
            """.trimIndent()
            gradleWrapperPath = "skiko"
        }
    }

    dependencies {
        dependency(JvmLinuxArm) {
            snapshot {
                onDependencyFailure = FailureAction.FAIL_TO_START
            }
            artifacts {
                cleanDestination = false
                artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"
            }
        }
        dependency(JvmLinuxX64) {
            snapshot {
                onDependencyFailure = FailureAction.FAIL_TO_START
            }
            artifacts {
                cleanDestination = false
                artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"
            }
        }
        dependency(JvmMacArm) {
            snapshot {
                onDependencyFailure = FailureAction.FAIL_TO_START
            }
            artifacts {
                cleanDestination = false
                artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"
            }
        }
        dependency(JvmMacX64) {
            snapshot {
                onDependencyFailure = FailureAction.FAIL_TO_START
            }
            artifacts {
                cleanDestination = false
                artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"
            }
        }
        dependency(JvmWindowsArm64) {
            snapshot {
                onDependencyFailure = FailureAction.FAIL_TO_START
            }
            artifacts {
                cleanDestination = false
                artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"
            }
        }
        dependency(JvmWindowsX64) {
            snapshot {
                onDependencyFailure = FailureAction.FAIL_TO_START
            }
            artifacts {
                cleanDestination = false
                artifactRules = "skiko/dependencies/awtRuntimeAllInputs => skiko/dependencies/awtRuntimeAllInputs"
            }
        }
    }

    requirements {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
        exists("env.JDK_21_0")
    }
})
