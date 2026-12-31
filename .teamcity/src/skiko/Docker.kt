@file:Suppress("KotlinConstantConditions")

package skiko

import jetbrains.buildServer.configs.kotlin.BuildFeatures
import jetbrains.buildServer.configs.kotlin.BuildSteps
import jetbrains.buildServer.configs.kotlin.DslContext
import jetbrains.buildServer.configs.kotlin.buildFeatures.dockerRegistryConnections
import jetbrains.buildServer.configs.kotlin.buildSteps.kotlinScript

/**
 * Use docker images from GitHub Container Registry (published by GitHub Actions).
 */
private const val PUBLIC_DOCKER = true

const val SkikoGitHubDockerRegistry = "ghcr.io/jetbrains/skiko"
val SkikoSpaceDockerRegistry = DslContext.getParameter("skiko.space.docker.registry")
const val SkikoSpaceDockerConnectionId = "PROJECT_EXT_4505"
val SkikoDockerRegistry = if (PUBLIC_DOCKER) {
    SkikoGitHubDockerRegistry
} else {
    SkikoSpaceDockerRegistry
}

const val SkikoDockerFallbackTagParam = "skiko.docker.fallback.tag"

const val SkikoDockerLinuxCompatRepository = "linux-compat"
const val SkikoDockerLinuxAmd64Repository = "linux-amd64"
const val SkikoDockerLinuxWebRepository = "linux-emscripten-amd64"
const val SkikoDockerWindowsRepository = "windows-amd64"

fun BuildFeatures.skikoDockerConnection() = if (PUBLIC_DOCKER) {
    // no-op
} else {
    dockerRegistryConnections {
        loginToRegistry = on {
            dockerRegistryId = SkikoSpaceDockerConnectionId
        }
    }
}

fun defaultDockerImage(repository: String): String =
    "$SkikoDockerRegistry/$repository:%$SkikoDockerFallbackTagParam%"

/**
 * Adds a build step that resolves a Docker image by trying candidate tags in order.
 * Tries: normalized branch name first, then fallback tag.
 * The resolved full image URL is set as a TeamCity parameter [paramName].
 * The successful `docker pull` also pre-caches the image on the agent.
 *
 * @param imageRepository Docker image repository name (e.g. "linux-compat")
 * @param paramName TeamCity parameter to set with the resolved image URL
 */
fun BuildSteps.resolveDockerImage(imageRepository: String, paramName: String) {
    kotlinScript {
        name = "Resolve Docker image: $imageRepository"
        content = """
            val registry = "$SkikoDockerRegistry"
            val imageRepository = "$imageRepository"
            val branch = "%teamcity.build.branch%"
            val fallbackTag = "%$SkikoDockerFallbackTagParam%"

            val normalizedBranch = branch.replace("/", "-")
            val candidates = listOf(normalizedBranch, fallbackTag).distinct()

            println("Resolving Docker image: ${'$'}registry/${'$'}imageRepository")
            println("Candidate tags: ${'$'}candidates")

            var resolved: String? = null
            for (tag in candidates) {
                val fullImage = "${'$'}registry/${'$'}imageRepository:${'$'}tag"
                println("Trying: ${'$'}fullImage")

                val process = ProcessBuilder("docker", "pull", fullImage)
                    .redirectErrorStream(true)
                    .start()
                val output = process.inputStream.bufferedReader().readText()
                val exitCode = process.waitFor()

                if (exitCode == 0) {
                    resolved = fullImage
                    break
                }
                println("Not found (exit code ${'$'}exitCode): ${'$'}fullImage")
                println(output)
            }

            if (resolved != null) {
                println("Resolved: ${'$'}resolved")
                println("##teamcity[setParameter name='$paramName' value='${'$'}resolved']")
            } else {
                error("No Docker image found for ${'$'}imageRepository with candidate tags: ${'$'}{candidates.joinToString()}")
            }
        """.trimIndent()
    }
}

/**
 * Adds a build step that normalizes the branch name into a Docker tag.
 * Used only by deprecated [skiko.docker.DockerImage] build configs.
 * Does NOT perform docker pull or fallback, just tag normalization.
 */
fun BuildSteps.setNormalizedDockerTag(paramName: String) {
    kotlinScript {
        name = "Normalize Docker tag"
        content = """
            val branch = "%teamcity.build.branch%"
            val normalizedTag = branch.replace("/", "-")
            println("Normalized Docker tag: ${'$'}normalizedTag")
            println("##teamcity[setParameter name='$paramName' value='${'$'}normalizedTag']")
        """.trimIndent()
    }
}
