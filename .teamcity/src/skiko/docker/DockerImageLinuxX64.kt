package skiko.docker

import jetbrains.buildServer.configs.kotlin.buildSteps.DockerCommandStep.ImagePlatform.Linux
import skiko.SkikoDockerLinuxAmd64Repository

object DockerImageLinuxX64 : DockerImage(
    "Docker Linux (x64)",
    sourceDirectory = "skiko/docker/linux-amd64",
    repository = SkikoDockerLinuxAmd64Repository,
    version = "%teamcity.build.branch%",
    imagePlatform = Linux,
    requirements = {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
    })
