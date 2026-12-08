package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.util.parseChar
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.Style
import net.kyori.adventure.text.format.TextDecoration

/** Immutable marker components are published once, before the layout becomes active. */
internal class SharedTextOffset {
    internal var shaderId = 0
    private data class Markers(val start: Component, val end: Component)
    @Volatile private var markers: Markers? = null

    fun publish(index: Int, key: Key) {
        fun component(end: Boolean): Component {
            var result: Component = Component.text(SharedGlyphAddress.marker(index, end).parseChar()).font(key)
            // In particular, bold advances and underline/strikethrough must not leak into address spaces.
            for (decoration in TextDecoration.entries) result = result.decoration(decoration, false)
            return result
        }
        markers = Markers(component(false), component(true))
    }

    fun wrap(value: WidthComponent, ownedFont: Key): WidthComponent {
        val address = checkNotNull(markers) { "Shared Unicode offsets have not been compiled." }
        val source = value.component.build()
        if (source.content().isEmpty() && source.children().isEmpty()) return value

        // The usual case is a line made entirely of the shared text font, possibly
        // with several colors/styles. One pair suffices for the whole line: glyph
        // positions remain identical and the original subtree need not be rebuilt.
        if (onlyOwnedText(source, null, ownedFont)) {
            return WidthComponent(
                Component.text().style(source.style())
                    .append(address.start)
                    .append(source.style(Style.empty()))
                    .append(address.end),
                value.width
            )
        }

        // Mixed-font lines (e.g. explicit shifts, combining marks, external icons)
        // retain the original per-run addressing protocol.
        fun visit(component: Component, inherited: Key?): Component {
            val effective = component.font() ?: inherited
            // No offset or new wrapper is needed for an unaddressed leaf.
            if (effective != ownedFont && component.children().isEmpty()) return component
            val root = Component.text().style(component.style())
            val own = component.children(emptyList()).style(Style.empty())
            if (own !is TextComponent || own.content().isNotEmpty()) {
                if (effective == ownedFont) root.append(address.start).append(own).append(address.end)
                else root.append(own)
            }
            component.children().forEach { root.append(visit(it, effective)) }
            return root.build()
        }
        return WidthComponent((visit(source, null) as TextComponent).toBuilder(), value.width)
    }

    private fun onlyOwnedText(component: Component, inherited: Key?, ownedFont: Key): Boolean {
        if (component !is TextComponent) return false
        val effective = component.font() ?: inherited
        if (component.content().isNotEmpty() && effective != ownedFont) return false
        for (child in component.children()) {
            if (!onlyOwnedText(child, effective, ownedFont)) return false
        }
        return true
    }
}
