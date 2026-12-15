package kr.toxicity.hud.renderer

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent

/** Shares one uncolored result per renderer. Concurrent misses may independently render the same text. */
internal class LastRenderedText(private val build: (String) -> PixelComponent) {
    private class Entry(val text: String, val component: TextComponent, val width: Int, val pixel: Int)

    @Volatile private var last: Entry? = null

    fun render(text: String): PixelComponent {
        val cached = last
        if (cached != null && cached.text == text) {
            val source = cached.component
            val builder = Component.text().content(source.content()).style(source.style()).append(source.children())
            return PixelComponent(WidthComponent(builder, cached.width), cached.pixel)
        }
        val value = build(text)
        last = Entry(text, value.component.component.build(), value.component.width, value.pixel)
        return value
    }
}
