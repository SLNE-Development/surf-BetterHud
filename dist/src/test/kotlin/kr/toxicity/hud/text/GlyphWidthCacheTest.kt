package kr.toxicity.hud.text

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import kr.toxicity.hud.location.PixelLocation
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class GlyphWidthCacheTest {
    private fun glyphs() = Int2ObjectOpenHashMap<TextScale>().apply {
        put(65, TextScale(7.0, 9.0))
        put(66, TextScale(8.0, 11.0))
    }

    private fun image(width: Double) = ImageTextScale("icon", "icon.png", PixelLocation.zero, 0, width, 9.0)

    @Test
    fun sharesOnlyEquivalentTablesAndPreservesUpstreamRounding() {
        val glyphs = glyphs()
        val cache = GlyphWidthCache(glyphs)
        val images = mapOf(65 to image(13.0), 67 to image(4.0))
        val first = cache.widths(1.25, images)
        assertSame(first, cache.widths(1.25, images.toMap()))
        assertEquals(images.getValue(65).normalizedWidth, first.get(65))
        assertEquals((glyphs.get(66) * 1.25).normalizedWidth, first.get(66))
        assertEquals(images.getValue(67).normalizedWidth, first.get(67))
        assertNotSame(first, cache.widths(1.5, images))
        assertNotSame(first, cache.widths(1.25, mapOf(65 to image(12.0))))
        assertFailsWith<UnsupportedOperationException> { first.put(66, 999) }
    }

    @Test
    fun parallelLayoutsShareOneTableAndReloadsDoNotReuseOldFonts() {
        val cache = GlyphWidthCache(glyphs())
        Executors.newFixedThreadPool(4).use { pool ->
            val tables = List(32) { pool.submit<Any> { cache.widths(1.0, emptyMap()) } }
                .map { it.get(5, TimeUnit.SECONDS) }
            tables.forEach { assertSame(tables.first(), it) }
        }
        val fresh = GlyphWidthCache(glyphs().apply { put(65, TextScale(20.0, 9.0)) })
        assertNotEquals(cache.widths(1.0, emptyMap()).get(65), fresh.widths(1.0, emptyMap()).get(65))
    }
}
