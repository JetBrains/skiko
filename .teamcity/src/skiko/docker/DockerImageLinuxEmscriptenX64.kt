package skiko.docker

import jetbrains.buildServer.configs.kotlin.buildSteps.DockerCommandStep.ImagePlatform.Linux
import skiko.SkikoDockerLinuxWebRepository

object DockerImageLinuxEmscriptenX64 : DockerImage(
    "Docker Linux with Emscripten (x64)",
    sourceDirectory = "skiko/docker/linux-emscripten-amd64",
    repository = SkikoDockerLinuxWebRepository,
    version = "%teamcity.build.branch%",
    imagePlatform = Linux,
    requirements = {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
    })
