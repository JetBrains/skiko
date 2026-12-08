package skiko.docker

import jetbrains.buildServer.configs.kotlin.buildSteps.DockerCommandStep.ImagePlatform.Windows
import skiko.SkikoDockerWindowsRepository

object DockerImageWindows : DockerImage(
    "Docker Windows",
    sourceDirectory = "skiko/docker/windows",
    repository = SkikoDockerWindowsRepository,
    version = "%teamcity.build.branch%",
    imagePlatform = Windows,
    extraCommandArgs = "-m 2G",
    requirements = {
        contains("teamcity.agent.jvm.os.name", "Windows")
    })
