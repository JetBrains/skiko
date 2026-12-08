package skiko.publish

import jetbrains.buildServer.configs.kotlin.Project

object Project : Project({
    id("SkikoPublish")
    name = "Publish"

    buildType(BuildCheck)
    buildType(CreateGithubRelease)
    buildType(PublishRelease)
    buildType(PublishSnapshot)
    buildType(PublishToMavenCentral)
    buildType(PublishToMavenCentralManual)
})
