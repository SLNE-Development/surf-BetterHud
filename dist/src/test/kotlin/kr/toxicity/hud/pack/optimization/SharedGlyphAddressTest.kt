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
        val index = result.indexOf("case 2: id = 7; pos.x -= 16384.0; pos.y += -13.0; break;")
        assertTrue(index > result.indexOf(template[1]))
        assertTrue(index < result.indexOf(template[2]))
        assertTrue("if (id == 0) {" in result)
        assertTrue("default: vertexColor.a = 0.0; break;" in result)
    }

    @Test
    fun unknownShaderAndOutOfRangeAddressesFailRatherThanSilentlyChangingRendering() {
        assertFailsWith<IllegalArgumentException> {
            SharedGlyphAddress.patchVertex(listOf("custom"), listOf(SharedGlyphAddress.Placement(1, 7, 0)))
        }
        assertFailsWith<IllegalArgumentException> { SharedGlyphAddress.advance(0) }
        assertFailsWith<IllegalArgumentException> { SharedGlyphAddress.advance(SharedGlyphAddress.LIMIT + 1) }
        assertEquals(1 shl 20, SharedGlyphAddress.advance(SharedGlyphAddress.LIMIT))
    }
}
