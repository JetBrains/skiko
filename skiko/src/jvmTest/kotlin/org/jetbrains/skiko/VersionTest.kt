package org.jetbrains.skiko

import org.junit.Test
import kotlin.test.assertTrue

internal class VersionTest {
    @Test
    fun skikoVersion() {
        assertTrue(Version.skiko.isNotBlank())
    }

    @Test
    fun skiaVersion() {
        assertTrue(Version.skia.isNotBlank())
    }
}