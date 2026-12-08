package skiko.docker

import jetbrains.buildServer.configs.kotlin.DslContext
import jetbrains.buildServer.configs.kotlin.Project

object Project : Project({
    id("SkikoDocker")
    name = "Docker"

    buildType(DockerImageLinuxEmscriptenX64)
    buildType(DockerImageLinuxCompat)
    buildType(DockerImageLinuxX64)
    buildType(DockerImageWindows)
})
