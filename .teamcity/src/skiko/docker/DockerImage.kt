package skiko.docker

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.ParameterDisplay
import jetbrains.buildServer.configs.kotlin.Requirements
import jetbrains.buildServer.configs.kotlin.buildSteps.DockerCommandStep
import jetbrains.buildServer.configs.kotlin.buildSteps.dockerCommand
import jetbrains.buildServer.configs.kotlin.buildSteps.script
import jetbrains.buildServer.configs.kotlin.triggers.vcs
import skiko.setNormalizedDockerTag
import skiko.skikoDockerConnection
import skiko.SkikoDockerRegistry
import skiko.Vcs

abstract class DockerImage(
    buildTypeName: String,
    sourceDirectory: String,
    repository: String,
    version: String,
    imagePlatform: DockerCommandStep.ImagePlatform,
    buildPlatform: String? = null,
    extraCommandArgs: String = "",
    requirements: Requirements.() -> Unit
): BuildType({
    name = buildTypeName
    description = """
        ⚠️ DEPRECATED! Kept only for compatibility.
        Use GitHub Actions job and ghcr.io instead.
    """.trimIndent()
    type = Type.DEPLOYMENT
    maxRunningBuilds = 1

    params {
        param("skiko-docker.repository", repository)
        text(
            name = "skiko-docker.tag",
            value = version,
            display = ParameterDisplay.PROMPT,
            allowEmpty = false
        )
    }

    vcs {
        root(Vcs.Skiko)
    }

    steps {
        setNormalizedDockerTag("skiko-docker.tag")
        if (buildPlatform == null) {
            dockerCommand {
                name = "Build image"
                commandType = build {
                    source = file {
                        path = "$sourceDirectory/Dockerfile"
                    }
                    platform = imagePlatform
                    namesAndTags = "$SkikoDockerRegistry/%skiko-docker.repository%:%skiko-docker.tag%"
                    commandArgs = "--pull $extraCommandArgs"
                }
            }
            dockerCommand {
                name = "Publish image"
                commandType = push {
                    namesAndTags = "$SkikoDockerRegistry/$repository:%skiko-docker.tag%"
                }
            }
        } else {
            script {
                name = "Build image (Docker)"
                workingDir = sourceDirectory
                scriptContent = """
                #!/bin/bash
                set -euo pipefail

                # Creating a custom builder that uses a driver with multi-platform support
                docker buildx create \
                  --name container-builder \
                  --driver docker-container \
                  --bootstrap --use

                # Build multi-platform image
                docker buildx build \
                    --platform $buildPlatform \
                    -t $SkikoDockerRegistry/%skiko-docker.repository%:%skiko-docker.tag% \
                    --push \
                    .
            """.trimIndent()
            }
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

    requirements(requirements)
})
