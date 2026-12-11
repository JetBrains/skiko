package org.jetbrains.skiko.benchmarks.cases.text

import org.jetbrains.skia.gpu.ganesh.flushAndSubmit
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.paragraph.FontCollection
import org.jetbrains.skia.paragraph.Paragraph
import org.jetbrains.skia.paragraph.ParagraphBuilder
import org.jetbrains.skia.paragraph.ParagraphStyle
import org.jetbrains.skiko.benchmarks.BenchmarkFixture
import org.jetbrains.skiko.benchmarks.BenchmarkFonts
import org.jetbrains.skiko.benchmarks.BenchmarkSurfaceProvider
import kotlin.math.roundToLong

internal class LaidOutParagraph(
    private val fontCollection: FontCollection,
    private val style: ParagraphStyle,
    val paragraph: Paragraph,
) {
    fun close() {
        paragraph.close()
        style.close()
        fontCollection.close()
    }
}

/**
 * Builds and lays out [text] once with the bundled font (falling back to [org.jetbrains.skia.FontMgr.default]
 * for glyphs it does not cover), so that benchmark iterations only measure painting.
 */
internal fun laidOutParagraphFixture(width: Float, text: () -> String) = BenchmarkFixture(
    create = {
        val fontCollection = BenchmarkFonts.paragraphFontCollection()
        val style = BenchmarkFonts.paragraphStyle(14f)
        val paragraph = ParagraphBuilder(style, fontCollection).use { builder ->
            builder.addText(text())
            builder.build()
        }
        paragraph.layout(width)
        LaidOutParagraph(fontCollection, style, paragraph)
    },
    release = LaidOutParagraph::close,
)

internal fun paintParagraphFrames(
    surfaceProvider: BenchmarkSurfaceProvider,
    paragraph: Paragraph,
    frames: Int,
): Long = surfaceProvider.withSurface(1024, 1024) { surface ->
    val canvas = surface.canvas
    var checksum = 0L

    repeat(frames) { frame ->
        canvas.clear(0xFFFFFFFF.toInt())
        paragraph.paint(canvas, 0f, 0f)
        checksum += paragraph.height.roundToLong() + frame
    }
    surface.flushAndSubmit()
    checksum
}
