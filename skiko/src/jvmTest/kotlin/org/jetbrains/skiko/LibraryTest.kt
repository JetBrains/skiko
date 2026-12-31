package org.jetbrains.skiko

import org.jetbrains.skia.Bitmap
import org.junit.Test
import kotlin.test.assertTrue

internal class LibraryTest {
    @Test
    fun loadLibrary() {
        Library.load()
    }

    @Test
    fun makeBitmap() {
        val bitmap = Bitmap()
        assertTrue(bitmap.isNull)
    }
}