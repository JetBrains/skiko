package org.jetbrains.skiko

expect fun resourcePath(resourceId: String): String

internal fun sourceResourcePath(moduleDir: String, resourceId: String, exists: (String) -> Boolean): String {
    val local = "$moduleDir/src/commonTest/resources/$resourceId"
    if (exists(local)) return local

    val shared = "test-utils/src/commonMain/resources/$resourceId"
    return listOf("$moduleDir/$shared", "$moduleDir/../$shared").firstOrNull(exists) ?: local
}

suspend inline fun loadResourceAsBytes(resourcePath: String): ByteArray
    = loadBytesFromPath(resourcePath(resourcePath))