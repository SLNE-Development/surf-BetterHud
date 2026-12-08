package kr.toxicity.hud.pack.optimization

import java.util.BitSet
import kotlin.test.*

class GlyphSubsetRulesTest {
    private fun chars(value: String) = BitSet().apply { value.codePoints().forEach { set(it) } }
    private val rules = GlyphSubsetRules(listOf(
        GlyphSubsetRules.wildcard("number:*") to chars("0123456789.-"),
        GlyphSubsetRules.wildcard("number:progress") to chars("%")
    ))

    @Test
    fun literalUnicodeAndExplicitAlphabetsAreCombined() {
        val needed = assertNotNull(rules.characters("<#55ff55>Fortschritt 😀: [number:progress]%"))
        for (codepoint in "Fortschritt 😀: 0123456789.-%".codePoints().toArray()) assertTrue(needed[codepoint])
        assertFalse(needed['中'.code])
    }

    @Test
    fun unknownDynamicContentAndUncertainFormattingStayUnrestricted() {
        assertNull(rules.characters("[string:player]"))
        assertNull(rules.characters("<lang:some.key>"))
        assertNull(rules.characters("<obfuscated>AB"))
        assertNull(rules.characters("<color:[number:progress]>x"))
        assertNull(rules.characters("[number:progress"))
        assertNull(rules.characters("number:progress]"))
        val unsafe = GlyphSubsetRules(listOf(Regex("unsafe") to chars("<>abc")))
        assertNull(unsafe.characters("[unsafe]"))
    }

    @Test
    fun escapeSyntaxDoesNotInventPlaceholders() {
        val needed = assertNotNull(rules.characters("/[hello/] //"))
        for (codepoint in "[hello] /".codePoints().toArray()) assertTrue(needed[codepoint])
    }

    @Test
    fun allConsumersContributeAndUnknownConsumerWins() {
        val usage = FontGlyphUsage()
        usage.include(chars("A中"))
        usage.include(chars("B😀"))
        assertEquals(chars("AB中😀"), usage.allowed())
        usage.include(null)
        usage.include(chars("other"))
        assertNull(usage.allowed())
    }
}
