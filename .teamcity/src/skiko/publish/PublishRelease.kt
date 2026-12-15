package skiko.publish

import jetbrains.buildServer.configs.kotlin.*
import jetbrains.buildServer.configs.kotlin.buildFeatures.vcsLabeling
import jetbrains.buildServer.configs.kotlin.triggers.vcs
import skiko.CheckReleaseVersion
import skiko.Vcs

object PublishRelease : BuildType({
    name = "Publish Release"

    enablePersonalBuilds = false
    type = Type.COMPOSITE
    maxRunningBuilds = 1
    publishArtifacts = PublishMode.SUCCESSFUL
    buildNumberPattern = "${CheckReleaseVersion.depParamRefs["skiko.release.version"]}"

    params {
        text(
            name = "reverse.dep.*.skiko.release.version",
            value = "",
            label = "Skiko Release Version",
            description = "in \"0.<skiaRelease>.<patch>[-suffix]\" format",
            display = ParameterDisplay.PROMPT,
            allowEmpty = false
        )
        checkbox("reverse.dep.*.skiko.release.github.enable", "true", label = "Create GitHub Release",
                  checked = "true", unchecked = "false")
        checkbox("reverse.dep.*.skiko.release.github.prerelease", "false", label = "GitHub Pre-release",
                  display = ParameterDisplay.PROMPT, checked = "true", unchecked = "false")
        checkbox("reverse.dep.*.skiko.gradle.publishing.is.release", "true", label = "Release")
        checkbox("reverse.dep.*.skiko.release.central.enable", "true", label = "Create Maven Central Release",
                  checked = "true", unchecked = "false")
    }

    vcs {
        root(Vcs.Skiko)
        root(DslContext.settingsRoot)
    }

    triggers {
        vcs {
            enabled = false
        }
    }

    features {
        vcsLabeling {
            vcsRootId = "${DslContext.settingsRoot}"
            labelingPattern = "${CheckReleaseVersion.depParamRefs["skiko.release.version"]}"
            successfulOnly = true
        }
    }

    dependencies {
        snapshot(CreateGithubRelease) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
        snapshot(PublishToMavenCentral) {
            onDependencyFailure = FailureAction.FAIL_TO_START
        }
    }
})
