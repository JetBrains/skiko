package org.jetbrains.skiko

import org.junit.Assert.assertEquals
import org.junit.Test

internal class OsArchTest {
    @Test
    fun `recognizes 32-bit x86 JVM architectures`() {
        listOf("x86", "i386", "i486", "i586", "i686").forEach { osArch ->
            assertEquals(Arch.X86, archForJvm(osArch))
        }
    }
}
