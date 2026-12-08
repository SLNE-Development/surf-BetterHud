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
    fun aWholeStyledLineUsesOneMarkerPairAndKeepsChildStyles() {
        val first = Component.text("A😀", NamedTextColor.GOLD)
        val second = Component.text("B").decorate(TextDecoration.BOLD)
        val nested = Component.text().append(first).append(second)
        val source = Component.text().font(own).color(NamedTextColor.GREEN)
            .content("start").append(nested)
        val offset = SharedTextOffset().apply { publish(3, offsets) }
        val result = offset.wrap(WidthComponent(source, 39), own)
        val root = result.component.build()
        assertEquals(39, result.width)
        assertEquals(own, root.font())
        assertEquals(NamedTextColor.GREEN, root.color())
        assertEquals(listOf("\uE006", "start", "A😀", "B", "\uE007"), texts(root).map { it.content() })
        assertEquals(2, texts(root).count { it.font() == offsets })
        assertEquals(NamedTextColor.GOLD, texts(root).single { it.content() == "A😀" }.color())
        assertEquals(TextDecoration.State.TRUE, texts(root).single { it.content() == "B" }.decoration(TextDecoration.BOLD))
        result.component.color(NamedTextColor.RED)
        assertEquals(NamedTextColor.RED, result.component.build().color())
        assertEquals(NamedTextColor.GOLD, texts(result.component.build()).single { it.content() == "A😀" }.color())
    }

    @Test
    fun emptyLinesAndUnaddressedLeavesDoNotNeedExtraMarkers() {
        val offset = SharedTextOffset().apply { publish(1, offsets) }
        val empty = WidthComponent(Component.text().font(own), 0)
        assertSame(empty, offset.wrap(empty, own))
        val icon = Component.text("ICON").font(external)
        val result = offset.wrap(WidthComponent(Component.text().font(own).append(icon), 12), own)
        assertEquals(12, result.width)
        assertEquals(listOf(icon), texts(result.component.build()))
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
