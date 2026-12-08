package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.layout.BackgroundLayout
import kr.toxicity.hud.layout.HudLayout
import kr.toxicity.hud.text.BackgroundKey
import kr.toxicity.hud.text.BackgroundOnlyIdentifier
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import kotlin.test.*

class SharedBackgroundKeyTest {
    @Test
    fun backgroundRetainsItsFontAndMetricsWhileTextUsesSharedFont() {
        val backgroundFont = Key.key("hud", "background")
        val textFont = Key.key("hud", "shared")
        val glyph = WidthComponent(Component.text().content("B"), 5)
        val background = BackgroundLayout(3, glyph, glyph, glyph)
        val legacy = BackgroundKey(backgroundFont, background)
        val offset = SharedTextOffset()
        val shared = BackgroundKey(textFont, null).apply { sharedOffset = offset }
        val combined = legacy.withSharedText(shared)
        assertSame(background, combined.background)
        assertEquals(backgroundFont, combined.key)
        assertEquals(textFont, combined.textKey)
        assertSame(offset, combined.sharedOffset)
        assertEquals(backgroundFont, legacy.textKey)
        assertNull(legacy.sharedOffset)
    }

    @Test
    fun backgroundOnlyAndFullFontCacheKeysAreDistinct() {
        val legacy = object : HudLayout.Identifier { override val name = "text" }
        val separated = BackgroundOnlyIdentifier(legacy)
        assertNotEquals<HudLayout.Identifier>(legacy, separated)
        assertEquals(separated, BackgroundOnlyIdentifier(legacy))
        assertEquals(2, hashSetOf<HudLayout.Identifier>(legacy, separated).size)
    }
}
