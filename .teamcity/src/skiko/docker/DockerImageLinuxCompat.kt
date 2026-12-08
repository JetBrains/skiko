package skiko.docker

import jetbrains.buildServer.configs.kotlin.buildSteps.DockerCommandStep.ImagePlatform.Linux
import skiko.SkikoDockerLinuxCompatRepository

object DockerImageLinuxCompat : DockerImage(
    "Docker Linux (compat)",
    sourceDirectory = "skiko/docker/linux-compat",
    repository = SkikoDockerLinuxCompatRepository,
    version = "%teamcity.build.branch%",
    imagePlatform = Linux,
    buildPlatform = "linux/amd64,linux/arm64",
    requirements = {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
    })
