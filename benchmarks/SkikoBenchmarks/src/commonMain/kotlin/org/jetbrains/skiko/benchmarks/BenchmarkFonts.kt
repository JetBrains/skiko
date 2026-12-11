package org.jetbrains.skiko.benchmarks

import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.TextBlob
import org.jetbrains.skia.Typeface
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.paragraph.FontCollection
import org.jetbrains.skia.paragraph.ParagraphStyle
import org.jetbrains.skia.paragraph.TextStyle
import org.jetbrains.skia.paragraph.TypefaceFontProvider

/**
 * Real typeface for text benchmarks: JetBrains Mono Regular bundled with the benchmarks module
 * (see `fonts/`) and embedded into the binary at build time, so it is available synchronously
 * and identically on every target.
 */
internal object BenchmarkFonts {
    const val FAMILY = "JetBrains Mono"

    /** Process-lifetime typeface; never closed. */
    val typeface: Typeface by lazy {
        Data.makeFromBytes(BenchmarkFontData.bytes()).use { data ->
            requireNotNull(FontMgr.default.makeFromData(data)) { "Failed to load bundled benchmark font" }
        }
    }

    /** Creates a font with the bundled typeface. The caller closes it. */
    fun font(size: Float): Font = Font(typeface, size)

    /**
     * Shapes [text] into glyphs of [font] and positions them on a single line starting at ([x], [y]).
     * Glyphs are advanced by [advance] when set, otherwise by their real widths. The caller closes the blob.
     */
    fun textBlob(text: String, font: Font, x: Float, y: Float, advance: Float? = null): TextBlob {
        val glyphs = font.getStringGlyphs(text)
        val widths = if (advance == null) font.getWidths(glyphs) else null
        val xpos = FloatArray(glyphs.size)
        var cursor = x
        for (i in glyphs.indices) {
            xpos[i] = cursor
            cursor += advance ?: widths!![i]
        }
        return requireNotNull(TextBlob.makeFromPosH(glyphs, xpos, y, font)) { "Failed to create text blob for \"$text\"" }
    }

    /**
     * Font collection that resolves [FAMILY] to the bundled typeface and falls back to [FontMgr.default]
     * for scripts it does not cover (CJK, Arabic, emoji). The caller closes it.
     */
    fun paragraphFontCollection(): FontCollection {
        val collection = FontCollection()
        TypefaceFontProvider().use { provider ->
            provider.registerTypeface(typeface, FAMILY)
            collection.setAssetFontManager(provider)
        }
        collection.setDefaultFontManager(FontMgr.default)
        return collection
    }

    /** Paragraph style using [FAMILY] in black at [fontSize]. The caller closes it. */
    fun paragraphStyle(fontSize: Float): ParagraphStyle {
        val style = ParagraphStyle()
        TextStyle().use { textStyle ->
            textStyle
                .setFontSize(fontSize)
                .setFontFamilies(arrayOf(FAMILY))
                .setColor(0xFF000000.toInt())
            style.textStyle = textStyle
        }
        return style
    }
}
