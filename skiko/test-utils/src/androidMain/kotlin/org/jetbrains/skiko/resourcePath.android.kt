package org.jetbrains.skiko

import java.io.File

private object FixtureLoader

private val extractedResources = mutableMapOf<String, File>()

actual fun resourcePath(resourceId: String): String = synchronized(extractedResources) {
    val resourcePath = resourceId.removePrefix("./")
    extractedResources.getOrPut(resourcePath) {
        val resource = requireNotNull(FixtureLoader::class.java.getResourceAsStream("/$resourcePath")) {
            "Missing Android test fixture: $resourcePath"
        }
        resource.use { input ->
            File.createTempFile("skiko-fixture-", "-${File(resourcePath).name}").also { file ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }.absolutePath
}
