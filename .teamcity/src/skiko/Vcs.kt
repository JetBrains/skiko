package skiko

import jetbrains.buildServer.configs.kotlin.vcs.GitVcsRoot

object Vcs {
    object Skiko : GitVcsRoot({
        name = "https://github.com/JetBrains/skiko.git#refs/heads/master"
        url = "https://github.com/JetBrains/skiko.git"
        branch = "refs/heads/master"
        branchSpec = "refs/heads/*"
    })
}
