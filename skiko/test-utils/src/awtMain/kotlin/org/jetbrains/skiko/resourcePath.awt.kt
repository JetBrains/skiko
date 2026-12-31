package org.jetbrains.skiko

import java.nio.file.Paths

actual fun resourcePath(resourceId: String): String {
    val path = sourceResourcePath(".", resourceId) { Paths.get(it).toFile().isFile }
    return Paths.get(path).normalize().toAbsolutePath().toString()
}
