package org.jetbrains.skiko

import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL

private val KEXE_DIR: String = NSBundle.mainBundle.bundlePath

actual fun resourcePath(resourceId: String) = run {
    val filePath = sourceResourcePath("$KEXE_DIR/../../../..", resourceId) {
        NSFileManager.defaultManager.fileExistsAtPath(it)
    }
    // Remove all '..' and '.'
    val standardized = NSURL.URLWithString(filePath)?.standardizedURL?.absoluteString
    standardized ?: filePath
}
