package kr.toxicity.hud.util

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import kotlin.test.Test
import kotlin.test.assertEquals

class GlyphWidthLookupTest {
    @Test
    fun supplementaryCodepointsAreProcessedOnceAndUnknownGlyphsAreSkipped() {
        val seen = mutableListOf<Int>()
        val lines = Component.text("A\uD83D\uDE00? B").splitWithWidthLookup(
            SplitOption(Int.MAX_VALUE, 0, false),
            GlyphWidthLookup { _, codepoint ->
                seen += codepoint
                if (codepoint == '?'.code) MISSING_GLYPH_WIDTH else 5
            }
        )
        assertEquals(listOf('A'.code, 0x1F600, '?'.code, 'B'.code), seen)
        assertEquals(19, lines.single().width)
    }

    @Test
    fun boxedAndPrimitiveLookupProduceTheSameStyledLines() {
        val component = Component.text("A B\nC").decorate(TextDecoration.BOLD)
        val option = SplitOption(10, 0, false)
        val old = component.split(option) { 5 }
        val new = component.splitWithWidthLookup(option, GlyphWidthLookup { _, _ -> 5 })
        assertEquals(old.map { it.width }, new.map { it.width })
        assertEquals(old.map { it.component.build() }, new.map { it.component.build() })
    }
}
