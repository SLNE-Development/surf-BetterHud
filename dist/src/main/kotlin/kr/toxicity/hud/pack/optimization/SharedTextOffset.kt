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
        fun visit(component: Component, inherited: Key?): TextComponent {
            val effective = component.font() ?: inherited
            val root = Component.text().style(component.style())
            val own = component.children(emptyList()).style(Style.empty())
            if (own !is TextComponent || own.content().isNotEmpty()) {
                if (effective == ownedFont) root.append(address.start).append(own).append(address.end)
                else root.append(own)
            }
            component.children().forEach { root.append(visit(it, effective)) }
            return root.build()
        }
        return WidthComponent(visit(value.component.build(), null).toBuilder(), value.width)
    }
}
