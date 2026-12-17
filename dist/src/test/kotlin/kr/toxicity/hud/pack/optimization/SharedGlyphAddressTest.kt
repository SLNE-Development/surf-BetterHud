package kr.toxicity.hud.pack.optimization

import kotlin.test.*

class SharedGlyphAddressTest {
    private val template = listOf(
        "if (((bit >> MAX_BIT) & 1) == 1) {",
        "    int id = bit - (1 << MAX_BIT);",
        "    pos.x -= 0.5 * ui.x;",
        "    pos.y -= (bit << HEIGHT_BIT) + ADD_OFFSET + DEFAULT_OFFSET;"
    )

    @Test
    fun disabledProtocolDoesNotModifyShaders() {
        assertSame(template, SharedGlyphAddress.patchVertex(template, emptyList()))
        assertSame(emptyList<String>(), SharedGlyphAddress.patchVertex(emptyList(), emptyList()))
    }

    @Test
    fun sharedDecoderIsInsertedBeforeOriginalCoordinatesAreRestored() {
        val result = SharedGlyphAddress.patchVertex(template, listOf(SharedGlyphAddress.Placement(2, 7, -13)))
        val index = result.indexOf("const int surfGlyphs[2] = int[](0,-13305);")
        assertTrue("pos.y += float(surfGlyph >> MAX_BIT);" in result)
        assertTrue(index > result.indexOf(template[1]))
        assertTrue(index < result.indexOf(template[2]))
        assertTrue("if (id == 0) {" in result)
        assertTrue("if (id == 0) vertexColor.a = 0.0;" in result)
        assertTrue("if (surfSharedOffset >= 1 && surfSharedOffset <= 2) {" in result)
    }

    @Test
    fun expandedAddressesKeepTheirBandAndDistinctPairedMarkers() {
        val markers = HashSet<Int>()
        for (index in 1..SharedGlyphAddress.MAX_LIMIT) {
            assertTrue(markers.add(SharedGlyphAddress.marker(index, false)))
            assertTrue(markers.add(SharedGlyphAddress.marker(index, true)))
            val advance = SharedGlyphAddress.advance(index).toFloat()
            for (position in listOf(-4095f, -1024.5f, -0.5f, 0f, 0.5f, 1024.5f, 4095f)) {
                val encoded = advance + position
                val decoded = kotlin.math.floor((encoded + 4096f) / SharedGlyphAddress.STRIDE).toInt()
                assertEquals(index, decoded)
                assertEquals(position, encoded - advance)
            }
        }
        val placements = (1..SharedGlyphAddress.MAX_LIMIT).map { SharedGlyphAddress.Placement(it, 7, 0) }
        val patched = SharedGlyphAddress.patchVertex(template, placements)
        assertEquals(1, patched.count { it == "pos.x -= float(surfSharedOffset) * 8192.0;" })
        assertContains(patched, "const int surfGlyphs[512] = int[](${List(512) { 7 }.joinToString(",")});")
        assertTrue(patched.none { it.startsWith("case ") })
        assertEquals(patched, SharedGlyphAddress.patchVertex(template, placements.reversed()))
    }

    @Test
    fun unknownShaderAndOutOfRangeAddressesFailRatherThanSilentlyChangingRendering() {
        assertFailsWith<IllegalArgumentException> {
            SharedGlyphAddress.patchVertex(listOf("custom"), listOf(SharedGlyphAddress.Placement(1, 7, 0)))
        }
        assertFailsWith<IllegalArgumentException> { SharedGlyphAddress.advance(0) }
        assertFailsWith<IllegalArgumentException> { SharedGlyphAddress.advance(SharedGlyphAddress.MAX_LIMIT + 1) }
        assertEquals(1 shl 20, SharedGlyphAddress.advance(SharedGlyphAddress.DEFAULT_LIMIT))
        assertEquals(1 shl 22, SharedGlyphAddress.advance(SharedGlyphAddress.MAX_LIMIT))
    }
}
