package org.jetbrains.skia

import org.jetbrains.skia.impl.use
import org.jetbrains.skia.shaper.RunHandler
import org.jetbrains.skia.shaper.RunInfo
import org.jetbrains.skia.shaper.Shaper
import org.jetbrains.skia.shaper.ShapingOptions
import org.jetbrains.skia.tests.assertCloseEnough
import org.jetbrains.skia.tests.assertContentCloseEnough
import org.jetbrains.skia.tests.makeFromResource
import org.jetbrains.skiko.KotlinBackend
import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs
import org.jetbrains.skiko.kotlinBackend
import org.jetbrains.skiko.tests.runTest
import kotlin.math.abs
import kotlin.test.*

private fun isMac() = (hostOs == OS.MacOS)
private fun isIos() = (hostOs == OS.Ios)
private fun isLinux() = (hostOs == OS.Linux)
private fun isAndroid() = (hostOs == OS.Android)
private fun isWindows() = (hostOs == OS.Windows)
private fun isTvos() = (hostOs == OS.Tvos)
private fun isJs() = (kotlinBackend == KotlinBackend.JS)
private val COARSE_EPSILON = 2.4f
internal const val jbMonoPath = "./fonts/JetBrainsMono-Regular.ttf"

class FontTests {
    @Test
    fun defaultFontSizeAndTransformsRoundTrip() {
        Font().use { font ->
            assertEquals(12f, font.size)
            assertEquals(1f, font.scaleX)
            assertEquals(0f, font.skewX)

            font.size = 24f
            font.scaleX = 1.5f
            font.skewX = -0.25f

            assertEquals(24f, font.size)
            assertEquals(1.5f, font.scaleX)
            assertEquals(-0.25f, font.skewX)
        }
    }

    @Test
    fun fontRasterizationFlagsRoundTrip() {
        Font().use { font ->
            for (enabled in listOf(true, false)) {
                font.isAutoHintingForced = enabled
                font.setBitmapsEmbedded(enabled)
                font.isSubpixel = enabled
                font.isEmboldened = enabled
                font.isBaselineSnapped = enabled

                assertEquals(enabled, font.isAutoHintingForced)
                assertEquals(enabled, font.areBitmapsEmbedded())
                assertEquals(enabled, font.isSubpixel)
                assertEquals(enabled, font.isEmboldened)
                assertEquals(enabled, font.isBaselineSnapped)
            }

            for (edging in FontEdging.entries) {
                font.edging = edging
                assertEquals(edging, font.edging)
            }
            for (hinting in FontHinting.entries) {
                font.hinting = hinting
                assertEquals(hinting, font.hinting)
            }
        }
    }

    @Test
    fun fontConstructionEqualityAndTypefaceReplacement() = runTest {
        Typeface.makeFromResource(jbMonoPath).use { typeface ->
            Font(typeface, 20f, 1.5f, -0.25f).use { font ->
                Font(typeface, 20f, 1.5f, -0.25f).use { same ->
                    assertEquals(font, same)
                    same.size = 21f
                    assertNotEquals(font, same)
                }
                assertEquals(20f, font.size)
                assertEquals(1.5f, font.scaleX)
                assertEquals(-0.25f, font.skewX)
                font.typeface!!.use { assertEquals(typeface, it) }

                assertSame(font, font.setTypeface(null))
                assertNotNull(font.typeface).use { empty ->
                    assertEquals(0, empty.glyphsCount)
                }
                font.setTypeface(typeface)
                font.typeface!!.use { assertEquals(typeface, it) }
            }
        }
    }

    @Test
    fun measuredTextHasInkBounds() = runTest {
        Typeface.makeFromResource(jbMonoPath).use { typeface ->
            Font(typeface, 24f).use { font ->
                val bounds = font.measureText("ABC")
                assertTrue(bounds.width > 0f)
                assertTrue(bounds.height > 0f)
                assertTrue(bounds.top < 0f)
                assertEquals(Rect(0f, 0f, 0f, 0f), font.measureText(""))
            }
        }
    }

    // SKIKO-995: on Native and web, text arrives as UTF-8 and was read as UTF-16.
    // A monospaced font hides the error, so use a proportional one.
    @Test
    fun measureTextMatchesGlyphAdvancesForProportionalFont() = runTest {
        Typeface.makeFromResource("./fonts/Inter-V.ttf").use { typeface ->
            Font(typeface, 24f).use { font ->
                for (text in listOf("Hello, World!", "iiiiWWWW", "Größenänderung é ñ ß", "a😀b", "")) {
                    val glyphs = font.getStringGlyphs(text)
                    val expectedWidth = font.getWidths(glyphs).sum()

                    assertEquals(glyphs.size, font.getStringGlyphsCount(text), "glyph count of \"$text\"")

                    val width = font.measureTextWidth(text)
                    assertTrue(abs(expectedWidth - width) < 0.01f, "width of \"$text\": expected $expectedWidth, got $width")

                    // Ink bounds differ from the advance by the side bearings, so only check they are in range.
                    val bounds = font.measureText(text)
                    assertTrue(
                        abs(expectedWidth - bounds.width) <= 0.1f * expectedWidth + 4f,
                        "bounds of \"$text\": expected about $expectedWidth, got ${bounds.width}"
                    )
                }
            }
        }
    }

    @Test
    fun runInfoFontIsAnIndependentClone() = runTest {
        Typeface.makeFromResource(jbMonoPath).use { typeface ->
            Font(typeface, 24f).use { font ->
                val clones = mutableListOf<Font>()
                try {
                    Shaper.makePrimitive().use { shaper ->
                        shaper.shape("ABC", font, ShapingOptions.DEFAULT, 1000f, object : RunHandler {
                            override fun beginLine() {}
                            override fun runInfo(info: RunInfo?) {
                                info?.let { clones.add(it.font) }
                            }
                            override fun commitRunInfo() {}
                            override fun runOffset(info: RunInfo?): Point = Point.ZERO
                            override fun commitRun(
                                info: RunInfo?, glyphs: ShortArray?, positions: Array<Point?>?, clusters: IntArray?
                            ) {}
                            override fun commitLine() {}
                        })
                    }
                    assertTrue(clones.isNotEmpty())
                    for (clone in clones) {
                        assertEquals(font, clone)
                        clone.size = 36f
                        assertEquals(36f, clone.size)
                        assertNotEquals(font, clone)
                    }
                    assertEquals(24f, font.size)
                } finally {
                    clones.forEach { it.close() }
                }
            }
        }
    }

    @Test
    fun fontTest() = runTest {
        val jbMono = Typeface.makeFromResource(jbMonoPath)
        Font(jbMono).use { font ->
            assertEquals(12f, font.size)
            // TODO: we have to use bigger epsilon because of MacOS and definitely need to investigate what would be a better solution
            assertCloseEnough(14.880001f, font.spacing, 10e-5f)

            val glyphs = font.getStringGlyphs("ABCDE")
            assertContentEquals(shortArrayOf(17, 18, 19, 20, 21), glyphs)

            assertEquals(6, font.getStringGlyphsCount("EЙ를üẞ無"))
            assertCloseEnough(50.4f, font.measureTextWidth("EЙ를üẞՇ無"), COARSE_EPSILON)

            assertContentCloseEnough(floatArrayOf(7.2f, 7.2f, 7.2f, 7.2f, 7.2f), font.getWidths(glyphs), COARSE_EPSILON)

            assertContentCloseEnough(floatArrayOf(0f, 7.2f, 14.4f, 21.6f, 28.8f), font.getXPositions(glyphs), COARSE_EPSILON)
            assertContentCloseEnough(floatArrayOf(3f, 10.2f, 17.4f, 24.6f, 31.8f), font.getXPositions(glyphs, 3f), COARSE_EPSILON)

            val firstGlyphPath = font.getPath(glyphs[0])!!
            assertContentCloseEnough(
                listOf(
                    Point(2.8798828f, -8.639648f),
                    Point(4.3916016f, -8.639648f),
                    Point(6.6708984f, 0.0f),
                    Point(5.5195312f, 0.0f),
                    Point(4.9189453f, -2.4345703f)
                ),
                // TODO: investigate why we have nullable points at all
                (firstGlyphPath.points.toList() as List<Point>).subList(0, 5),
                10e-3f
            )

            assertContentEquals(font.getPath(glyphs[0])!!.points,  font.getPaths(glyphs)[0].points)

            assertContentCloseEnough(
                arrayOf(
                    Point(0f, 0f),
                    Point(7.2f, 0f),
                    Point(14.4f, 0f),
                    Point(21.6f, 0f),
                    Point(28.8f, 0f),
                ), font.getPositions(glyphs),
                COARSE_EPSILON
            )

            assertContentCloseEnough(
                arrayOf(
                    Point(3f, 2f),
                    Point(10.2f, 2f),
                    Point(17.4f, 2f),
                    Point(24.6f, 2f),
                    Point(31.8f, 2f),
                ), font.getPositions(glyphs, Point(3f, 2f)),
                COARSE_EPSILON
            )

            val expectedGlyphBounds = arrayOf(
                Rect(-1f, -10.0f, 8.0f, 1.0f),
                Rect(0f, -10.0f, 8.0f, 1.0f),
                Rect(0f, -10.0f, 8.0f, 2.0f),
                Rect(0f, -10.0f, 8.0f, 1.0f),
                Rect(0f, -10.0f, 8.0f, 1.0f),
            )

            expectedGlyphBounds.zip(font.getBounds(glyphs)).forEach { (expected, actual) ->
                assertCloseEnough(expected, actual, COARSE_EPSILON)
            }

            assertEquals(if (isLinux() || isAndroid() || isJs()) 26 else 24, firstGlyphPath.pointsCount)

            //FontMetrics(_top=-11.64, _ascent=-11.64, _descent=3.24, _bottom=3.24, _leading=0.0, _avgCharWidth=29.46, _maxCharWidth=29.46, _xMin=-20.88, _xMax=8.58, _xHeight=6.6, _capHeight=8.64, _underlineThickness=0.54, _underlinePosition=1.44, _strikeoutThickness=0.54, _strikeoutPosition=-3.9), eps=0.01
            //FontMetrics(_top=-11.64, _ascent=-11.64, _descent=3.2400002, _bottom=3.2400002, _leading=0.0, _avgCharWidth=7.2, _maxCharWidth=29.460001, _xMin=-20.880001, _xMax=8.58, _xHeight=6.6000004, _capHeight=8.64, _underlineThickness=0.54, _underlinePosition=1.4399999, _strikeoutThickness=0.54, _strikeoutPosition=-3.8999999)
            assertCloseEnough(FontMetrics(
                top = -11.64f,
                ascent = -11.64f,
                descent = 3.2400002f,
                bottom = 3.2400002f,
                leading = 0f,
                avgCharWidth = when {
                    isJs() -> 7.2f
                    isIos() || isMac() || isTvos() -> 29.460001f
                    isWindows() -> 0f
                    else -> 7.2f
                },
                maxCharWidth = 29.460001f,
                xMin = -20.880001f,
                xMax = 8.58f,
                xHeight = 6.6000004f,
                capHeight = 8.64f,
                underlineThickness = 0.54f,
                underlinePosition = 1.4399999f,
                strikeoutThickness = 0.54f,
                strikeoutPosition = -3.8999999f
            ), font.metrics, 10e-3f)

//            assertEquals(Rect(1f, -12f, 21f, 0f), font.measureText("ЕЁЫ"))

        }
    }

    @Test
    fun fontLinearMetricsTest() = runTest {
        val jbMono = Typeface.makeFromResource(jbMonoPath)
        Font(jbMono).use { font ->
            assertFalse(font.isLinearMetrics)
            font.isLinearMetrics = true
            assertTrue(font.isLinearMetrics)
        }
    }

    @Test
    fun emptyFontMetricsAreZero() {
        // The behaviour was changed in m122.
        // https://github.com/google/skia/blob/main/RELEASE_NOTES.md#milestone-122
        // There is no default font anymore.
        Font(Typeface.makeEmpty()).use { font ->
            val metrics = font.metrics
            assertTrue(
                metrics.top == 0f &&
                        metrics.bottom == 0f &&
                        metrics.ascent == 0f &&
                        metrics.descent == 0f
            )
        }

        Font(null).use { font ->
            val metrics = font.metrics
            assertTrue(
                metrics.top == 0f &&
                        metrics.bottom == 0f &&
                        metrics.ascent == 0f &&
                        metrics.descent == 0f
            )
        }
    }

    @Test
    fun nonEmptyFontMetrics() = runTest {
        val jbMono = Typeface.makeFromResource(jbMonoPath)

        Font(jbMono).use { font ->
            val metrics = font.metrics
            assertFalse(
                metrics.top == 0f &&
                        metrics.bottom == 0f &&
                        metrics.ascent == 0f &&
                        metrics.descent == 0f
            )
        }
    }
}
