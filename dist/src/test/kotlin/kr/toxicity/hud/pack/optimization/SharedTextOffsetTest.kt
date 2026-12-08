package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.api.component.WidthComponent
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import kotlin.test.*

class SharedTextOffsetTest {
    private val own = Key.key("hud", "shared")
    private val external = Key.key("other", "icons")
    private val offsets = Key.key("hud", "offsets")
    private fun texts(component: Component): List<TextComponent> = buildList {
        if (component is TextComponent && component.content().isNotEmpty()) add(component)
        component.children().forEach { addAll(texts(it)) }
    }

    @Test
    fun onlyOwnedGlyphRunsAreAddressedAndLogicalWidthStaysUnchanged() {
        val source = Component.text().font(own).append(Component.text("A😀", NamedTextColor.GOLD))
            .append(Component.text("ICON").font(external)).append(Component.text("B"))
        val offset = SharedTextOffset().apply { publish(3, offsets) }
        val result = offset.wrap(WidthComponent(source, 39), own)
        val parts = texts(result.component.build())
        assertEquals(39, result.width)
        assertEquals(listOf("\uE006", "A😀", "\uE007", "ICON", "\uE006", "B", "\uE007"), parts.map { it.content() })
        assertEquals(4, parts.count { it.font() == offsets })
        assertEquals(0, parts.count { it.content() == "ICON" && it.font() == offsets })
    }

    @Test
    fun addressMarkersCannotInheritAdvanceChangingOrVisibleDecorations() {
        val source = Component.text().font(own).decorate(TextDecoration.BOLD, TextDecoration.ITALIC, TextDecoration.UNDERLINED).content("text")
        val offset = SharedTextOffset().apply { publish(1, offsets) }
        val markers = texts(offset.wrap(WidthComponent(source, 20), own).component.build()).filter { it.font() == offsets }
        assertEquals(2, markers.size)
        markers.forEach { marker -> TextDecoration.entries.forEach { assertEquals(TextDecoration.State.FALSE, marker.decoration(it)) } }
    }
}
