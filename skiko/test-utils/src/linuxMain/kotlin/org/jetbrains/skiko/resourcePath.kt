package org.jetbrains.skiko

import platform.posix.realpath
import platform.posix.access
import platform.posix.F_OK
import platform.posix.PATH_MAX
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned

actual fun resourcePath(resourceId: String) = run {
    val filePath = sourceResourcePath(".", resourceId) { access(it, F_OK) == 0 }
    // Remove all '..' and '.'
    var buffer = ByteArray(PATH_MAX)
    val standardized = buffer.usePinned {
        realpath(filePath, it.addressOf(0))?.toKString()
    }
    standardized ?: filePath
}
