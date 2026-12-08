package skiko

import jetbrains.buildServer.configs.kotlin.BuildType
import jetbrains.buildServer.configs.kotlin.buildSteps.script

object CheckReleaseVersion : BuildType({
    name = "Validate Release Version"

    vcs {
        root(Vcs.Skiko)
    }

    steps {
        script {
            name = "Check release version"

            conditions {
                equals("skiko.gradle.publishing.is.release", "true")
                equals("skiko.release.github.enable", "true")
            }
            scriptContent = """
                #!/usr/bin/env bash
                set -euo pipefail
                
                VERSION=v${'$'}(echo "%skiko.gradle.publishing.parameters%"|grep -oE '\-Pdeploy\.version=[0-9A-Za-z\.\-]+'|sed 's/\-Pdeploy\.version=//g')
                if [ ${'$'}(git tag -l "${'$'}VERSION") ]; then
                  echo "'${'$'}{VERSION}' release tag already exists!" >&2
                  exit 1
                fi
            """.trimIndent()
        }
    }

    requirements {
        equals("teamcity.agent.jvm.os.name", "Linux")
        equals("teamcity.agent.jvm.os.arch", "amd64")
    }
})
